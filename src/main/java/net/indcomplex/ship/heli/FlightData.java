/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class FlightData extends SavedData {
    public static final String STORED = "STORED", OUT = "OUT", FLYING = "FLYING", WRECKED = "WRECKED";

    /** one owned helicopter; never an item. gen rises whenever it is spawned or put away, so an old entity is thrown out when it loads */
    public static final class Heli {
        public int id, gen;
        public UUID owner, entity;
        public String biz = "", state = STORED;
        public long home;                 // landing spot it belongs to
        public float health, fuel;
        public int damage;
        public boolean built;
    }
    /** a pad or terminal bought here; goes away when the land changes hands. owner and biz are the land's, not the payer's */
    public record Site(long pos, String kind, int claim, UUID owner, String biz, boolean terminal) {}
    /** money paid for a flight that has not arrived yet. from = where the riders and helicopter go back to */
    public record Fare(int id, UUID payer, String biz, long amount, String label, int heli, long from, List<UUID> riders) {}

    /** a paid pad the crew is still laying. kind = the land's kind, or "air:..." for an air defense unit (AirSpots.kind). cursor = columns levelled, then deck rows laid */
    public record Build(long base, String kind, int claim, UUID owner, String biz, UUID payer, String payBiz, long amount, boolean level, int cursor, int[] was) {}

    public final Map<Long, Build> builds = new LinkedHashMap<>();
    public int nextHeli = 1, nextFare = 1;
    public final Map<Integer, Heli> helis = new LinkedHashMap<>();
    public final Map<Long, Site> sites = new LinkedHashMap<>();
    public final Set<String> pilots = new HashSet<>();      // account keys that hired one
    public final Map<Integer, Fare> fares = new LinkedHashMap<>();
    public final Map<UUID, String> notes = new HashMap<>(); // lines for players who were away
    public final Map<UUID, Long> ground = new HashMap<>();  // set down here at next login (was in the air)

    public static FlightData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(FlightData::new, FlightData::load, null), "indc_heli");
    }

    public void note(UUID who, String line) { notes.merge(who, line, (a, b) -> a + "\n" + b); setDirty(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextHeli", nextHeli); t.putInt("nextFare", nextFare);
        ListTag hl = new ListTag();
        for (Heli h : helis.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", h.id); c.putInt("gen", h.gen); c.putUUID("o", h.owner); if (h.entity != null) c.putUUID("e", h.entity);
            c.putString("b", h.biz); c.putString("s", h.state); c.putLong("home", h.home);
            c.putFloat("hp", h.health); c.putFloat("fuel", h.fuel); c.putInt("dmg", h.damage); c.putBoolean("built", h.built);
            hl.add(c);
        }
        t.put("helis", hl);
        ListTag sl = new ListTag();
        for (Site s : sites.values()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", s.pos()); c.putString("k", s.kind()); c.putInt("c", s.claim()); c.putUUID("o", s.owner()); c.putString("b", s.biz()); c.putBoolean("t", s.terminal());
            sl.add(c);
        }
        t.put("sites", sl);
        ListTag bl = new ListTag();
        for (Build b : builds.values()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", b.base()); c.putString("k", b.kind()); c.putInt("c", b.claim()); c.putUUID("o", b.owner()); c.putString("b", b.biz());
            c.putUUID("pay", b.payer()); c.putString("pb", b.payBiz()); c.putLong("a", b.amount()); c.putBoolean("l", b.level()); c.putInt("at", b.cursor()); c.putIntArray("was", b.was());
            bl.add(c);
        }
        t.put("builds", bl);
        CompoundTag p = new CompoundTag(); for (String s : pilots) p.putBoolean(s, true); t.put("pilots", p);
        ListTag fl = new ListTag();
        for (Fare f : fares.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", f.id()); c.putUUID("p", f.payer()); c.putString("b", f.biz()); c.putLong("a", f.amount()); c.putString("l", f.label()); c.putInt("h", f.heli()); c.putLong("from", f.from());
            ListTag r = new ListTag(); for (UUID u : f.riders()) r.add(net.minecraft.nbt.NbtUtils.createUUID(u)); c.put("r", r);
            fl.add(c);
        }
        t.put("fares", fl);
        CompoundTag n = new CompoundTag(); notes.forEach((k, v) -> n.putString(k.toString(), v)); t.put("notes", n);
        CompoundTag g = new CompoundTag(); ground.forEach((k, v) -> g.putLong(k.toString(), v)); t.put("ground", g);
        return t;
    }

    public static FlightData load(CompoundTag t, HolderLookup.Provider reg) {
        FlightData d = new FlightData();
        d.nextHeli = Math.max(1, t.getInt("nextHeli")); d.nextFare = Math.max(1, t.getInt("nextFare"));
        for (Tag x : t.getList("helis", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Heli h = new Heli();
            h.id = c.getInt("id"); h.gen = c.getInt("gen"); h.owner = c.getUUID("o"); h.entity = c.hasUUID("e") ? c.getUUID("e") : null;
            h.biz = c.getString("b"); h.state = c.getString("s"); h.home = c.getLong("home");
            h.health = c.getFloat("hp"); h.fuel = c.getFloat("fuel"); h.damage = c.getInt("dmg"); h.built = c.getBoolean("built");
            d.helis.put(h.id, h);
        }
        for (Tag x : t.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.sites.put(c.getLong("p"), new Site(c.getLong("p"), c.getString("k"), c.getInt("c"), c.getUUID("o"), c.getString("b"), c.getBoolean("t")));
        }
        for (Tag x : t.getList("builds", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.builds.put(c.getLong("p"), new Build(c.getLong("p"), c.getString("k"), c.getInt("c"), c.getUUID("o"), c.getString("b"), c.getUUID("pay"), c.getString("pb"), c.getLong("a"), c.getBoolean("l"), c.getInt("at"), c.getIntArray("was")));
        }
        d.pilots.addAll(t.getCompound("pilots").getAllKeys());
        for (Tag x : t.getList("fares", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            List<UUID> r = new ArrayList<>(); for (Tag u : c.getList("r", Tag.TAG_INT_ARRAY)) r.add(net.minecraft.nbt.NbtUtils.loadUUID(u));
            d.fares.put(c.getInt("id"), new Fare(c.getInt("id"), c.getUUID("p"), c.getString("b"), c.getLong("a"), c.getString("l"), c.getInt("h"), c.getLong("from"), r));
        }
        CompoundTag n = t.getCompound("notes"); for (String k : n.getAllKeys()) try { d.notes.put(UUID.fromString(k), n.getString(k)); } catch (IllegalArgumentException ignored) { }
        CompoundTag g = t.getCompound("ground"); for (String k : g.getAllKeys()) try { d.ground.put(UUID.fromString(k), g.getLong(k)); } catch (IllegalArgumentException ignored) { }
        return d;
    }
}
