/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class OilPlantData extends SavedData {
    /** no floor found yet */
    public static final int NONE = Integer.MIN_VALUE;

    public static final class Plant {
        public int floor = NONE;
        public final Set<String> off = new HashSet<>();
        /** per Product ordinal: most barrels to hold in the tanks, -1 = as much as fits, 0 = stop making */
        public final int[] limit = {-1, -1, -1, -1, -1};
        /** bits by Product ordinal: the filler barrels it (crude is off to begin with) */
        public int barrel = 0b11110;
        /** last state per spot id (OilUnits.State ordinal) */
        public final Map<String, Integer> state = new HashMap<>();

        /** millibarrels of refined oil held back for the filler (not saved: at most a few barrels) */
        public long reserve;

        public boolean barrels(Product p) { return (barrel & 1 << p.ordinal()) != 0; }
    }

    private final Map<String, Plant> plants = new LinkedHashMap<>();

    public static OilPlantData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OilPlantData::new, OilPlantData::load, null), "indc_oil_plant");
    }

    public Plant plant(String plot) { return plants.computeIfAbsent(plot, k -> new Plant()); }

    public void forget(String plot) { if (plants.remove(plot) != null) setDirty(); }

    public static CompoundTag write(Plant p) {
        CompoundTag t = new CompoundTag();
        t.putInt("floor", p.floor);
        t.putInt("barrel", p.barrel);
        t.putIntArray("limit", p.limit.clone());
        ListTag off = new ListTag();
        p.off.forEach(s -> off.add(StringTag.valueOf(s)));
        t.put("off", off);
        CompoundTag st = new CompoundTag();
        p.state.forEach(st::putInt);
        t.put("state", st);
        return t;
    }

    public static Plant read(CompoundTag t) {
        Plant p = new Plant();
        p.floor = t.contains("floor") ? t.getInt("floor") : NONE;
        if (t.contains("barrel")) p.barrel = t.getInt("barrel");
        int[] l = t.getIntArray("limit");
        System.arraycopy(l, 0, p.limit, 0, Math.min(l.length, p.limit.length));
        for (Tag x : t.getList("off", Tag.TAG_STRING)) p.off.add(x.getAsString());
        CompoundTag st = t.getCompound("state");
        for (String k : st.getAllKeys()) p.state.put(k, st.getInt(k));
        return p;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        plants.forEach((k, p) -> all.put(k, write(p)));
        t.put("plants", all);
        return t;
    }

    public static OilPlantData load(CompoundTag t, HolderLookup.Provider reg) {
        OilPlantData d = new OilPlantData();
        CompoundTag all = t.getCompound("plants");
        for (String k : all.getAllKeys()) d.plants.put(k, read(all.getCompound(k)));
        return d;
    }
}
