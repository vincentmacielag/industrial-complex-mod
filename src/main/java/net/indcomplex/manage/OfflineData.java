/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** "indc_offline": what AwayCap has counted, and the TempManager stand-ins. */
final class OfflineData extends SavedData {
    static final class Temp {
        /** the account never goes below this for wages or staff spending; owed = wages waiting for earnings above it */
        long floor, owed;
    }

    /** "u:person" or "a:account" -> real hour -> net earned in it while away */
    final Map<String, TreeMap<Long, Long>> earned = new HashMap<>();
    /** persons whose work stopped at the limit and who were not told yet */
    final Set<UUID> hit = new HashSet<>();
    final Map<String, Temp> temps = new LinkedHashMap<>();
    /** the stand-ins were handed out: once ever */
    boolean granted;
    /** AwayClock: server time and day of its last step; MIN_VALUE = never ran */
    long clockAt = Long.MIN_VALUE, dayAt;
    final Set<UUID> known = new HashSet<>();
    final Map<UUID, Long> paused = new HashMap<>();
    /** jobs whose clock stood still since the owner's last login, and jobs that had their ten minutes */
    final Map<UUID, Set<String>> waited = new HashMap<>();
    final Set<String> floored = new HashSet<>();

    static OfflineData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OfflineData::new, OfflineData::load, null), "indc_offline");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag e = new CompoundTag(), t = new CompoundTag(), h = new CompoundTag();
        earned.forEach((key, m) -> {
            CompoundTag c = new CompoundTag();
            m.forEach((hour, v) -> c.putLong(String.valueOf(hour), v));
            e.put(key, c);
        });
        temps.forEach((key, x) -> t.putLongArray(key, new long[]{x.floor, x.owed}));
        for (UUID u : hit) h.putBoolean(u.toString(), true);
        CompoundTag k = new CompoundTag(), w = new CompoundTag(), f = new CompoundTag();
        for (UUID u : known) k.putLong(u.toString(), paused.getOrDefault(u, 0L));
        waited.forEach((u, set) -> { CompoundTag c = new CompoundTag(); set.forEach(j -> c.putBoolean(j, true)); w.put(u.toString(), c); });
        floored.forEach(j -> f.putBoolean(j, true));
        tag.put("known", k);
        tag.put("waited", w);
        tag.put("floored", f);
        tag.putLong("clockAt", clockAt);
        tag.putLong("dayAt", dayAt);
        tag.put("earned", e);
        tag.put("temps", t);
        tag.put("hit", h);
        tag.putBoolean("granted", granted);
        return tag;
    }

    static OfflineData load(CompoundTag tag, HolderLookup.Provider reg) {
        OfflineData d = new OfflineData();
        CompoundTag e = tag.getCompound("earned"), t = tag.getCompound("temps");
        for (String key : e.getAllKeys()) {
            TreeMap<Long, Long> m = new TreeMap<>();
            CompoundTag c = e.getCompound(key);
            for (String hour : c.getAllKeys()) m.put(Long.parseLong(hour), c.getLong(hour));
            d.earned.put(key, m);
        }
        for (String key : t.getAllKeys()) {
            long[] v = t.getLongArray(key);
            Temp x = new Temp();
            x.floor = v[0]; x.owed = v[1];
            d.temps.put(key, x);
        }
        for (String u : tag.getCompound("hit").getAllKeys()) d.hit.add(UUID.fromString(u));
        d.granted = tag.getBoolean("granted");
        CompoundTag k = tag.getCompound("known"), w = tag.getCompound("waited");
        for (String u : k.getAllKeys()) { d.known.add(UUID.fromString(u)); d.paused.put(UUID.fromString(u), k.getLong(u)); }
        for (String u : w.getAllKeys()) d.waited.put(UUID.fromString(u), new HashSet<>(w.getCompound(u).getAllKeys()));
        d.floored.addAll(tag.getCompound("floored").getAllKeys());
        if (tag.contains("clockAt")) { d.clockAt = tag.getLong("clockAt"); d.dayAt = tag.getLong("dayAt"); }
        return d;
    }
}
