/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AirDefData extends SavedData {
    /** holder = "p:uuid" or "c:company" of the land it stands on (command/Site.holding). */
    public static final class Rec {
        public long pos, radar, checked;
        public AirTypes.Unit unit = AirTypes.Unit.DISH;
        public String holder = "";
        public AirTypes.Mode mode = AirTypes.Mode.HOLD;
        public AirTypes.State state = AirTypes.State.ASLEEP;
        public int rounds;
        public float facing;
        public boolean off;
        public int half;
        /** Paid but not loaded yet, with the account that paid (campus Account save): queue is emptied one round per RELOAD_TICKS, the rest is refunded. */
        public int queued;
        /** How many of the waiting rounds were used before (own ones only): they go in first and come back out marked. */
        public int worn;
        public CompoundTag payer = new CompoundTag();
        public long paidEach;
        /** Automatic only: the main console of the control center where it was chosen; its crew has to be at work. 0 = none. */
        public long center;
    }
    public final Map<Long, Rec> units = new LinkedHashMap<>();
    /** holder -> players it also treats as friends, by hand */
    public final Map<String, Set<UUID>> friends = new LinkedHashMap<>();
    /** holders whose alarm is switched off */
    public final Set<String> quiet = new LinkedHashSet<>();
    /** claim id -> centers of its numbered ground spots (index 0 = spot 1); a number never moves once shown. Read and written by AirSpots. */
    public final Map<Integer, long[]> spots = new LinkedHashMap<>();

    public static AirDefData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(AirDefData::new, AirDefData::load, DataFixTypes.LEVEL), "indcomplex_airdef");
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag us = new ListTag();
        for (Rec u : units.values()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", u.pos); c.putLong("l", u.radar); c.putLong("c", u.checked); c.putString("u", u.unit.name()); c.putString("h", u.holder);
            c.putString("m", u.mode.name()); c.putString("s", u.state.name()); c.putInt("r", u.rounds); c.putFloat("f", u.facing); c.putBoolean("off", u.off);
            c.putInt("q", u.queued); if (u.worn > 0) c.putInt("w", u.worn); c.put("payer", u.payer); c.putLong("each", u.paidEach); if (u.center != 0) c.putLong("ctr", u.center); if (u.half > 0) c.putInt("hs", u.half);
            us.add(c);
        }
        t.put("units", us);
        ListTag fs = new ListTag();
        friends.forEach((h, who) -> {
            CompoundTag c = new CompoundTag(); c.putString("h", h);
            ListTag l = new ListTag(); for (UUID x : who) l.add(net.minecraft.nbt.NbtUtils.createUUID(x));
            c.put("w", l); fs.add(c);
        });
        t.put("friends", fs);
        ListTag q = new ListTag(); for (String h : quiet) q.add(net.minecraft.nbt.StringTag.valueOf(h));
        t.put("quiet", q);
        CompoundTag sp = new CompoundTag(); spots.forEach((id, at) -> sp.putLongArray(String.valueOf(id), at));
        t.put("spots", sp);
        return t;
    }

    static AirDefData load(CompoundTag t, HolderLookup.Provider r) {
        AirDefData d = new AirDefData();
        for (Tag x : t.getList("units", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; Rec u = new Rec();
            u.pos = c.getLong("p"); u.radar = c.getLong("l"); u.checked = c.getLong("c"); u.holder = c.getString("h");
            u.unit = named(AirTypes.Unit.values(), c.getString("u")); u.mode = named(AirTypes.Mode.values(), c.getString("m"));
            u.state = named(AirTypes.State.values(), c.getString("s")); u.rounds = c.getInt("r"); u.facing = c.getFloat("f"); u.off = c.getBoolean("off");
            u.queued = c.getInt("q"); u.worn = c.getInt("w"); u.payer = c.getCompound("payer"); u.paidEach = c.getLong("each"); u.center = c.getLong("ctr"); u.half = c.getInt("hs");
            d.units.put(u.pos, u);
        }
        for (Tag x : t.getList("friends", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; Set<UUID> who = new LinkedHashSet<>();
            for (Tag w : c.getList("w", Tag.TAG_INT_ARRAY)) who.add(net.minecraft.nbt.NbtUtils.loadUUID(w));
            d.friends.put(c.getString("h"), who);
        }
        for (Tag x : t.getList("quiet", Tag.TAG_STRING)) d.quiet.add(x.getAsString());
        CompoundTag sp = t.getCompound("spots");
        for (String k : sp.getAllKeys()) d.spots.put(Integer.parseInt(k), sp.getLongArray(k));
        return d;
    }
    private static <T extends Enum<T>> T named(T[] all, String n) { for (T x : all) if (x.name().equals(n)) return x; return all[0]; }
}
