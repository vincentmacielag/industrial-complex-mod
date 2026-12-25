/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mining;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class OreData extends SavedData {
    public static final String NAME = "indc_ore";
    public static final int RACK = 54;

    /** One bought or rented plot, keyed by its pad id (the claim key). */
    public static final class Plot {
        public String pad = "", site = "", account = "", status = "";
        public UUID payer;
        public boolean rented;
        /** 040 parity2: 0 = working, 1 = paused, 2 = pauses when no won contract needs its ore any more; saved */
        public int pause;
        /** Paused now; with the pause buttons switched off nothing stays paused for good. */
        public boolean still() { return pause == 1 && net.indcomplex.core.Lanes.on("parity2"); }
        /** rented only: the first game day (game time / 24000) that is not paid any more */
        public long rentUntil;
        /** the walking miners that are shown; their number is the number of hired miners */
        public final List<UUID> miners = new ArrayList<>();
        public int robots, robotDays, lastOut;
        /** game time up to which output has been worked out, -1 = not started */
        public long lastTime = -1;
        /** game ticks worked towards the next run of output: grows only while somebody of the account is online */
        public long progress;
        /** what was worked in those ticks, added up every step: miners, robots and the tool's factor. A day's output is paid from these. */
        public long minerTime, robotTime;
        /** of {@link #progress}, the ticks worked while the owner was away (paid twice) */
        public long awayTime;
        public double toolTime;
        /** tools and batteries of the claim desk */
        public final NonNullList<ItemStack> rack = NonNullList.withSize(RACK, ItemStack.EMPTY);
    }

    public final Map<String, Plot> plots = new LinkedHashMap<>();
    /** site to the warehouse look the first buyer picked (0..3); no entry: not picked yet */
    public final Map<String, Integer> looks = new LinkedHashMap<>();
    /** warehouse buildings: chunks built as "siteId|chunk", sites whose lot was refused as siteId, sites whose lot passed the test while new */
    public final Set<String> shedChunks = new LinkedHashSet<>(), shedRefused = new LinkedHashSet<>(), shedLots = new LinkedHashSet<>();
    private final Set<String> access = new LinkedHashSet<>();
    /** account to messages nobody was online to read */
    public final Map<String, List<String>> notes = new LinkedHashMap<>();
    /** person to (real hour = game time / 72000 to list value of ore already produced in it) */
    public final Map<UUID, Map<Long, Long>> ledger = new HashMap<>();
    /** rack items that no longer parse (a removed mod): kept, never dropped */
    private final ListTag unreadable = new ListTag();

    public static OreData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OreData::new, OreData::load, null), NAME);
    }

    public boolean hasAccess(String account, String siteId) { return access.contains(account + "|" + siteId); }

    /** The check's own clean-up: access of its test account. */
    public void revoke(String account, String siteId) { if (access.remove(account + "|" + siteId)) setDirty(); }

    public void grant(String account, String siteId) { if (access.add(account + "|" + siteId)) setDirty(); }

    public boolean hasAnyAccess(String siteId) {
        for (String a : access) if (a.endsWith("|" + siteId)) return true;
        return false;
    }

    public List<String> sitesOf(String account) {
        List<String> l = new ArrayList<>();
        for (String a : access) if (a.startsWith(account + "|")) l.add(a.substring(account.length() + 1));
        return l;
    }

    /** A business closed: its access and plots go to the owner (the goods are moved by the shipping company's own handOver). */
    public void handOver(String bizAccount, UUID owner) {
        for (String site : sitesOf(bizAccount)) {
            access.remove(bizAccount + "|" + site);
            grant(owner.toString(), site);
        }
        for (Plot p : plots.values()) if (p.account.equals(bizAccount)) { p.account = owner.toString(); p.payer = owner; }
        setDirty();
    }

    /** How much list value this person may still produce this real hour. */
    public long capLeft(UUID person, long gameTime) {
        return Math.max(0, OreApi.HOUR_CAP - ledger.getOrDefault(person, Map.of()).getOrDefault(gameTime / 72_000, 0L));
    }

    public void count(UUID person, long gameTime, long value) {
        long hour = gameTime / 72_000;
        Map<Long, Long> m = ledger.computeIfAbsent(person, k -> new HashMap<>());
        m.keySet().removeIf(h -> h < hour);
        m.merge(hour, value, Long::sum);
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag al = new ListTag();
        for (String a : access) al.add(StringTag.valueOf(a));
        tag.put("access", al);
        ListTag pl = new ListTag();
        for (Plot p : plots.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("pad", p.pad); c.putString("site", p.site); c.putString("acc", p.account); c.putString("status", p.status);
            if (p.payer != null) c.putUUID("payer", p.payer);
            c.putBoolean("rented", p.rented); if (p.pause != 0) c.putInt("pause", p.pause); c.putLong("prog", p.progress); c.putLong("mt", p.minerTime); c.putLong("rt", p.robotTime); c.putDouble("tt", p.toolTime); c.putLong("away", p.awayTime); c.putLong("until", p.rentUntil); c.putLong("time", p.lastTime);
            c.putInt("robots", p.robots); c.putInt("rdays", p.robotDays); c.putInt("out", p.lastOut);
            ListTag ml = new ListTag();
            for (UUID u : p.miners) ml.add(NbtUtils.createUUID(u));
            c.put("miners", ml);
            ListTag rl = new ListTag();
            for (int i = 0; i < RACK; i++) {
                if (p.rack.get(i).isEmpty()) continue;
                CompoundTag s = new CompoundTag();
                s.putInt("slot", i);
                s.put("item", p.rack.get(i).save(reg));
                rl.add(s);
            }
            c.put("rack", rl);
            pl.add(c);
        }
        tag.put("plots", pl);
        CompoundTag lk = new CompoundTag();
        for (var e : looks.entrySet()) lk.putInt(e.getKey(), e.getValue());
        tag.put("looks", lk);
        tag.put("shedChunks", strings(shedChunks));
        tag.put("shedRefused", strings(shedRefused));
        tag.put("shedLots", strings(shedLots));
        CompoundTag lg = new CompoundTag();
        for (var e : ledger.entrySet()) {
            CompoundTag c = new CompoundTag();
            for (var h : e.getValue().entrySet()) c.putLong(Long.toString(h.getKey()), h.getValue());
            lg.put(e.getKey().toString(), c);
        }
        tag.put("ledger", lg);
        CompoundTag nt = new CompoundTag();
        for (var e : notes.entrySet()) {
            ListTag l = new ListTag();
            for (String a : e.getValue()) l.add(StringTag.valueOf(a));
            nt.put(e.getKey(), l);
        }
        tag.put("notes", nt);
        tag.put("unreadable", unreadable.copy());
        return tag;
    }

    private static ListTag strings(Set<String> set) {
        ListTag l = new ListTag();
        for (String a : set) l.add(StringTag.valueOf(a));
        return l;
    }

    public static OreData load(CompoundTag tag, HolderLookup.Provider reg) {
        OreData d = new OreData();
        for (Tag t : tag.getList("unreadable", Tag.TAG_COMPOUND)) d.unreadable.add(t.copy());
        for (Tag t : tag.getList("access", Tag.TAG_STRING)) d.access.add(t.getAsString());
        for (Tag t : tag.getList("plots", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Plot p = new Plot();
            p.pad = c.getString("pad"); p.site = c.getString("site"); p.account = c.getString("acc"); p.status = c.getString("status");
            if (c.hasUUID("payer")) p.payer = c.getUUID("payer");
            p.rented = c.getBoolean("rented"); p.pause = c.getInt("pause"); p.progress = c.getLong("prog"); p.minerTime = c.getLong("mt"); p.robotTime = c.getLong("rt"); p.toolTime = c.getDouble("tt"); p.awayTime = c.getLong("away"); p.rentUntil = c.getLong("until"); p.lastTime = c.getLong("time");
            p.robots = c.getInt("robots"); p.robotDays = c.getInt("rdays"); p.lastOut = c.getInt("out");
            for (Tag m : c.getList("miners", Tag.TAG_INT_ARRAY)) p.miners.add(NbtUtils.loadUUID(m));
            for (Tag x : c.getList("rack", Tag.TAG_COMPOUND)) {
                CompoundTag s = (CompoundTag) x;
                int slot = s.getInt("slot");
                ItemStack st = ItemStack.parse(reg, s.getCompound("item")).orElse(ItemStack.EMPTY);
                if (st.isEmpty() || slot < 0 || slot >= RACK) d.unreadable.add(s.copy()); else p.rack.set(slot, st);
            }
            d.plots.put(p.pad, p);
        }
        CompoundTag lk = tag.getCompound("looks");
        for (String k : lk.getAllKeys()) d.looks.put(k, lk.getInt(k));
        for (Tag t : tag.getList("shedChunks", Tag.TAG_STRING)) d.shedChunks.add(t.getAsString());
        for (Tag t : tag.getList("shedRefused", Tag.TAG_STRING)) d.shedRefused.add(t.getAsString());
        for (Tag t : tag.getList("shedLots", Tag.TAG_STRING)) d.shedLots.add(t.getAsString());
        CompoundTag nt = tag.getCompound("notes");
        for (String k : nt.getAllKeys()) for (Tag t : nt.getList(k, Tag.TAG_STRING)) d.notes.computeIfAbsent(k, a -> new ArrayList<>()).add(t.getAsString());
        CompoundTag lg = tag.getCompound("ledger");
        for (String k : lg.getAllKeys()) {
            CompoundTag c = lg.getCompound(k);
            Map<Long, Long> m = new HashMap<>();
            for (String h : c.getAllKeys()) m.put(Long.parseLong(h), c.getLong(h));
            d.ledger.put(UUID.fromString(k), m);
        }
        return d;
    }
}
