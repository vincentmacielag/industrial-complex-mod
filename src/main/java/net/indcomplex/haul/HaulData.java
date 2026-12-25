/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved hauling: the job boards and everybody's load. The cargo is only a record here, never an item. */
public final class HaulData extends SavedData {

    /** OFFER on a board; TAKEN = waiting at the pickup yard; LOADED = on the vehicle */
    public static final int OFFER = 0, TAKEN = 1, LOADED = 2;

    public static final class Job {
        public int id, tonnes, cls, land, state;
        public String firm = "", toFirm = "", goods = "", fromName = "", toName = "", bizId = "";
        public int fromX, fromZ, toX, toZ;
        public UUID owner, vehicle;
        /** on the board: the list pay. After accepting: the agreed pay (with the shipping bonus). */
        public long pay, deposit, ticks, deadline;
        public double damage;
        /** lost = the vehicle was lost once; airlifted = carried by helicopter; started = the clock is running */
        public boolean lost, airlifted, started, shipping;
        /** where the loaded vehicle was last seen */
        public int lastX, lastZ;

        public int distance() { return (int) Math.hypot(toX - fromX, toZ - fromZ); }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("id", id); t.putInt("t", tonnes); t.putInt("cls", cls); t.putInt("land", land); t.putInt("state", state);
            t.putString("firm", firm); t.putString("to", toFirm); t.putString("goods", goods); t.putString("fromName", fromName); t.putString("toName", toName); t.putString("biz", bizId);
            t.putInt("fx", fromX); t.putInt("fz", fromZ); t.putInt("tx", toX); t.putInt("tz", toZ);
            if (owner != null) t.putUUID("owner", owner);
            if (vehicle != null) t.putUUID("vehicle", vehicle);
            t.putLong("pay", pay); t.putLong("dep", deposit); t.putLong("ticks", ticks); t.putLong("limit", deadline); t.putDouble("damage", damage);
            t.putBoolean("lost", lost); t.putBoolean("air", airlifted); t.putBoolean("started", started); t.putBoolean("ship", shipping);
            t.putInt("lx", lastX); t.putInt("lz", lastZ);
            return t;
        }
        static Job load(CompoundTag t) {
            Job j = new Job();
            j.id = t.getInt("id"); j.tonnes = t.getInt("t"); j.cls = t.getInt("cls"); j.land = t.getInt("land"); j.state = t.getInt("state");
            j.firm = t.getString("firm"); j.toFirm = t.getString("to"); j.goods = t.getString("goods"); j.fromName = t.getString("fromName"); j.toName = t.getString("toName"); j.bizId = t.getString("biz");
            j.fromX = t.getInt("fx"); j.fromZ = t.getInt("fz"); j.toX = t.getInt("tx"); j.toZ = t.getInt("tz");
            if (t.hasUUID("owner")) j.owner = t.getUUID("owner");
            if (t.hasUUID("vehicle")) j.vehicle = t.getUUID("vehicle");
            j.pay = t.getLong("pay"); j.deposit = t.getLong("dep"); j.ticks = t.getLong("ticks"); j.deadline = t.getLong("limit"); j.damage = t.getDouble("damage");
            j.lost = t.getBoolean("lost"); j.airlifted = t.getBoolean("air"); j.started = t.getBoolean("started"); j.shipping = t.getBoolean("ship");
            j.lastX = t.getInt("lx"); j.lastZ = t.getInt("lz");
            return j;
        }
    }

    public int nextId = 1;
    /** boards already filled up to the bigger size of a shipping company */
    public final Set<String> widened = new HashSet<>();
    /** player -> the one load they are doing */
    public final Map<UUID, Job> active = new HashMap<>();
    /** "player|landmass" -> offers */
    public final Map<String, List<Job>> boards = new HashMap<>();
    /** player -> online ticks collected toward the next new offer */
    public final Map<UUID, Integer> credit = new HashMap<>();
    /** player -> one sentence on how their last load ended */
    public final Map<UUID, String> last = new HashMap<>();

    public static HaulData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(HaulData::new, HaulData::load, null), "indc_haul");
    }

    public static HaulData load(CompoundTag tag, HolderLookup.Provider r) {
        HaulData d = new HaulData();
        d.nextId = Math.max(1, tag.getInt("next"));
        for (Tag x : tag.getList("active", Tag.TAG_COMPOUND)) { Job j = Job.load((CompoundTag) x); if (j.owner != null) d.active.put(j.owner, j); }
        CompoundTag b = tag.getCompound("boards");
        for (String k : b.getAllKeys()) {
            List<Job> l = new ArrayList<>();
            for (Tag x : b.getList(k, Tag.TAG_COMPOUND)) l.add(Job.load((CompoundTag) x));
            d.boards.put(k, l);
        }
        for (String k : tag.getCompound("wide").getAllKeys()) d.widened.add(k);
        CompoundTag c = tag.getCompound("credit");
        for (String k : c.getAllKeys()) d.credit.put(UUID.fromString(k), c.getInt(k));
        CompoundTag h = tag.getCompound("last");
        for (String k : h.getAllKeys()) d.last.put(UUID.fromString(k), h.getString(k));
        return d;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider r) {
        tag.putInt("next", nextId);
        ListTag a = new ListTag();
        for (Job j : active.values()) a.add(j.save());
        tag.put("active", a);
        CompoundTag b = new CompoundTag();
        boards.forEach((k, l) -> { ListTag t = new ListTag(); for (Job j : l) t.add(j.save()); b.put(k, t); });
        tag.put("boards", b);
        CompoundTag w = new CompoundTag();
        for (String k : widened) w.putBoolean(k, true);
        tag.put("wide", w);
        CompoundTag c = new CompoundTag();
        credit.forEach((k, v) -> c.putInt(k.toString(), v));
        tag.put("credit", c);
        CompoundTag h = new CompoundTag();
        last.forEach((k, v) -> h.putString(k.toString(), v));
        tag.put("last", h);
        return tag;
    }
}
