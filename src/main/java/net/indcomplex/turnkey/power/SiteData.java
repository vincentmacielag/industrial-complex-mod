/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.turnkey.power;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class SiteData extends SavedData {
    public static final class Gen {
        public int tier, fuel, water;
        public boolean running, enabled = true;
        public long last;
    }
    public final Map<Long, Gen> gens = new LinkedHashMap<>();
    /** claim key -> chunk -> kW, as last seen with the chunk loaded. */
    public final Map<String, Map<Long, Integer>> loads = new HashMap<>();

    public static SiteData get(ServerLevel ow) {
        return ow.getDataStorage().computeIfAbsent(new Factory<>(SiteData::new, SiteData::load), "indcomplex_sitepower");
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag list = new ListTag();
        gens.forEach((pos, g) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", pos); c.putInt("tier", g.tier); c.putInt("fuel", g.fuel); c.putInt("water", g.water);
            c.putBoolean("running", g.running); c.putBoolean("enabled", g.enabled); c.putLong("last", g.last);
            list.add(c);
        });
        t.put("gens", list);
        CompoundTag all = new CompoundTag();
        loads.forEach((claim, chunks) -> {
            long[] a = new long[chunks.size() * 2];
            int i = 0;
            for (var e : chunks.entrySet()) { a[i++] = e.getKey(); a[i++] = e.getValue(); }
            all.putLongArray(claim, a);
        });
        t.put("loads", all);
        return t;
    }

    public static SiteData load(CompoundTag t, HolderLookup.Provider reg) {
        SiteData d = new SiteData();
        for (Tag x : t.getList("gens", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Gen g = new Gen();
            g.tier = c.getInt("tier"); g.fuel = c.getInt("fuel"); g.water = c.getInt("water");
            g.running = c.getBoolean("running"); g.enabled = c.getBoolean("enabled"); g.last = c.getLong("last");
            d.gens.put(c.getLong("pos"), g);
        }
        CompoundTag all = t.getCompound("loads");
        for (String claim : all.getAllKeys()) {
            long[] a = all.getLongArray(claim);
            Map<Long, Integer> chunks = new HashMap<>();
            for (int i = 0; i + 1 < a.length; i += 2) chunks.put(a[i], (int) a[i + 1]);
            d.loads.put(claim, chunks);
        }
        return d;
    }
}
