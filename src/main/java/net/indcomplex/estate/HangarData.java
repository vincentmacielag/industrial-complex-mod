/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.indcomplex.cargo.CargoData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class HangarData extends SavedData {
    public static final class Hangar {
        public int id;
        public String account = "", airport = "";
        public Hangars.Kind kind = Hangars.Kind.SMALL;
        public boolean rented;
        public long paid, day;          // paid = what was paid to buy; day = last game day rent was counted
        public int owed;                // unpaid rent days

        public long owedMoney() { return owed * kind.rentPerDay; }
    }

    /** A place aircraft can stand: one of the hangars, or an owned airport hangar lot. */
    public record Slot(long key, String airport, int spaces) {}

    /** null = paid, else why not. */
    public interface Payer { String pay(String account, long amount, String why); }

    private static final long LOT = 1L << 40;

    public final Map<Integer, Hangar> hangars = new LinkedHashMap<>();
    public final Map<Integer, Long> parked = new LinkedHashMap<>();   // vehicle id -> slot key
    private int nextId = 1;

    public static HangarData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(HangarData::new, HangarData::load), "indc_hangar");
    }

    public static Slot lot(int claimId, String airport) { return new Slot(LOT + claimId, airport, Hangars.LOT_SPACES); }

    public List<Slot> slots(String account, List<Slot> lots) {
        List<Slot> l = new ArrayList<>();
        for (Hangar h : hangars.values()) if (h.account.equals(account)) l.add(new Slot(h.id, h.airport, h.kind.spaces));
        l.addAll(lots);
        return l;
    }

    public int used(Slot slot, String account, Map<Integer, CargoData.Vehicle> fleet) {
        int n = 0;
        for (var e : parked.entrySet()) {
            CargoData.Vehicle v = fleet.get(e.getKey());
            if (e.getValue() == slot.key() && v != null && v.account.equals(account)) n += Hangars.spaces(v.type);
        }
        return n;
    }

    /** A slot with room for this many spaces, at the preferred airport if there is one. null = none. */
    public Slot free(String account, int need, List<Slot> lots, Map<Integer, CargoData.Vehicle> fleet, String preferred) {
        Slot best = null;
        for (Slot s : slots(account, lots)) {
            if (s.spaces() - used(s, account, fleet) < need) continue;
            if (s.airport().equals(preferred)) return s;
            if (best == null) best = s;
        }
        return best;
    }

    public void park(int vehicle, Slot s) { parked.put(vehicle, s.key()); setDirty(); }

    public boolean has(String account, long key, List<Slot> lots) {
        for (Slot s : slots(account, lots)) if (s.key() == key) return true;
        return false;
    }

    /** null = fine. Aircraft that never had a hangar (owned before) are never grounded. */
    public String grounded(CargoData.Vehicle v, List<Slot> lots) {
        Long key = parked.get(v.id);
        if (key == null || Hangars.spaces(v.type) == 0) return null;
        if (!has(v.account, key, lots)) return "Its hangar is gone: rent or buy a hangar to fly it again.";
        Hangar h = key < LOT ? hangars.get(key.intValue()) : null;
        return h != null && h.owed > 0 ? "Hangar rent unpaid (" + net.indcomplex.economy.Money.fmt(h.owedMoney()) + "): pay it to fly." : null;
    }

    /** Aircraft whose hangar is gone move into a free space. Aircraft that left the fleet free theirs. */
    public void tidy(Map<Integer, CargoData.Vehicle> fleet, Map<String, UUID> closed, java.util.function.Function<String, List<Slot>> lots) {
        for (Hangar h : hangars.values()) {
            UUID heir = closed.get(h.account);
            if (heir != null) { h.account = heir.toString(); setDirty(); }
        }
        if (parked.keySet().removeIf(id -> !fleet.containsKey(id))) setDirty();
        for (var e : parked.entrySet()) {
            CargoData.Vehicle v = fleet.get(e.getKey());
            List<Slot> mine = lots.apply(v.account);
            if (has(v.account, e.getValue(), mine)) continue;
            Slot s = free(v.account, Hangars.spaces(v.type), mine, fleet, "");
            if (s != null) { e.setValue(s.key()); setDirty(); }
        }
    }

    /** Spaces this account (or everybody, account null) holds in hangars at the airport. */
    public int held(String account, String airport) {
        int n = 0;
        for (Hangar h : hangars.values()) if (h.airport.equals(airport) && (account == null || h.account.equals(account))) n += h.kind.spaces;
        return n;
    }

    public String takeRefusal(String account, String airport, Hangars.Kind kind) {
        if (held(null, airport) + kind.spaces > Hangars.PER_AIRPORT) return "That airport has no " + kind.spaces + " free spaces left.";
        if (held(account, airport) + kind.spaces > Hangars.PER_ACCOUNT) return "One account may hold " + Hangars.PER_ACCOUNT + " spaces per airport.";
        return null;
    }

    public Hangar add(String account, String airport, Hangars.Kind kind, boolean rented, long paid, long day) {
        Hangar h = new Hangar();
        h.id = nextId++; h.account = account; h.airport = airport; h.kind = kind; h.rented = rented; h.paid = paid; h.day = day;
        hangars.put(h.id, h);
        setDirty();
        return h;
    }

    /** Count the game days passed and take the rent if it is there. Unpaid days are counted up to MAX_OWED_DAYS. */
    public void charge(long today, Payer payer) {
        for (Hangar h : hangars.values()) {
            if (!h.rented || today <= h.day) continue;
            h.owed = (int) Math.min(Hangars.MAX_OWED_DAYS, h.owed + (today - h.day));
            h.day = today;
            if (payer.pay(h.account, h.owedMoney(), "Hangar rent") == null) h.owed = 0;
            setDirty();
        }
    }

    public void skip(long today) {
        for (Hangar h : hangars.values()) if (h.day < today) { h.day = today; setDirty(); }
    }

    public boolean empty(int hangarId, Map<Integer, CargoData.Vehicle> fleet) {
        for (var e : parked.entrySet()) if (e.getValue() == hangarId && fleet.containsKey(e.getKey())) return false;
        return true;
    }

    public void remove(int hangarId) { hangars.remove(hangarId); setDirty(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("next", nextId);
        ListTag l = new ListTag();
        for (Hangar h : hangars.values()) {
            CompoundTag o = new CompoundTag();
            o.putInt("id", h.id); o.putString("acc", h.account); o.putString("airport", h.airport); o.putString("kind", h.kind.name());
            o.putBoolean("rented", h.rented); o.putLong("paid", h.paid); o.putLong("day", h.day); o.putInt("owed", h.owed);
            l.add(o);
        }
        t.put("hangars", l);
        ListTag p = new ListTag();
        parked.forEach((v, key) -> { CompoundTag o = new CompoundTag(); o.putInt("v", v); o.putLong("s", key); p.add(o); });
        t.put("parked", p);
        return t;
    }

    static HangarData load(CompoundTag t, HolderLookup.Provider reg) {
        HangarData d = new HangarData();
        d.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("hangars", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) x;
            Hangar h = new Hangar();
            h.id = o.getInt("id"); h.account = o.getString("acc"); h.airport = o.getString("airport");
            for (Hangars.Kind k : Hangars.Kind.values()) if (k.name().equals(o.getString("kind"))) h.kind = k;
            h.rented = o.getBoolean("rented"); h.paid = o.getLong("paid"); h.day = o.getLong("day"); h.owed = o.getInt("owed");
            d.hangars.put(h.id, h);
        }
        for (Tag x : t.getList("parked", Tag.TAG_COMPOUND)) d.parked.put(((CompoundTag) x).getInt("v"), ((CompoundTag) x).getLong("s"));
        return d;
    }
}
