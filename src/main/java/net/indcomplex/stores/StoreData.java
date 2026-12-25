/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.stores;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved state: every store built (door to lock at night, till), and gun licences per player. */
public final class StoreData extends SavedData {
    public static final class Store {
        public String kind = "";
        public long door;                       // lower door half, world position
        public CompoundTag lower, upper;        // the day-time door states
        public long till = Long.MIN_VALUE;      // register block (Long.MIN_VALUE = none)
        public long robbedAt = -999999;         // game time of the last robbery
        public boolean closed;
    }
    public final List<Store> stores = new ArrayList<>();
    public final Map<UUID, Set<String>> licences = new HashMap<>();

    public static StoreData get(ServerLevel lv) {
        return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(StoreData::new, StoreData::load, null), "indc_stores");
    }
    public Store at(long door) { for (Store s : stores) if (s.door == door) return s; return null; }
    public Store tillAt(BlockPos p) { long l = p.asLong(); for (Store s : stores) if (s.till == l) return s; return null; }
    public boolean hasLicence(UUID u, String nation) { Set<String> s = licences.get(u); return s != null && s.contains(nation); }
    public void addLicence(UUID u, String nation) { licences.computeIfAbsent(u, k -> new HashSet<>()).add(nation); setDirty(); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Store s : stores) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", s.kind); c.putLong("door", s.door); c.putLong("till", s.till); c.putLong("robbedAt", s.robbedAt); c.putBoolean("closed", s.closed);
            if (s.lower != null) c.put("lower", s.lower);
            if (s.upper != null) c.put("upper", s.upper);
            l.add(c);
        }
        tag.put("stores", l);
        CompoundTag lic = new CompoundTag();
        for (var e : licences.entrySet()) { ListTag n = new ListTag(); for (String s : e.getValue()) n.add(StringTag.valueOf(s)); lic.put(e.getKey().toString(), n); }
        tag.put("licences", lic);
        return tag;
    }
    public static StoreData load(CompoundTag tag, HolderLookup.Provider reg) {
        StoreData d = new StoreData();
        for (Tag t : tag.getList("stores", 10)) {
            CompoundTag c = (CompoundTag) t;
            Store s = new Store();
            s.kind = c.getString("kind"); s.door = c.getLong("door"); s.till = c.getLong("till"); s.robbedAt = c.getLong("robbedAt"); s.closed = c.getBoolean("closed");
            if (c.contains("lower")) s.lower = c.getCompound("lower");
            if (c.contains("upper")) s.upper = c.getCompound("upper");
            d.stores.add(s);
        }
        CompoundTag lic = tag.getCompound("licences");
        for (String k : lic.getAllKeys()) {
            try { Set<String> set = new HashSet<>(); for (Tag t : lic.getList(k, 8)) set.add(t.getAsString()); d.licences.put(UUID.fromString(k), set); } catch (Exception ignored) { }
        }
        return d;
    }
}
