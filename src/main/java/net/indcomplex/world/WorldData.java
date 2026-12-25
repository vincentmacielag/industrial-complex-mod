/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Persistent world state: has the town been built, where, and which industrial structures exist (for the recon map). */
public final class WorldData extends SavedData {
    public record Entry(String id, String name, int x, int z) {}
    public boolean townBuilt;
    public int layout;
    public boolean roadsBuilt, northBuilt;
    public int marketState;
    public BlockPos townCenter = BlockPos.ZERO;
    public final List<Entry> structures = new ArrayList<>();

    public static WorldData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(WorldData::new, WorldData::load, null), "indcomplex_world");
    }
    static WorldData load(CompoundTag t, HolderLookup.Provider r) {
        WorldData d = new WorldData();
        d.townBuilt = t.getBoolean("townBuilt"); d.layout = t.getInt("layout"); d.roadsBuilt = t.getBoolean("roads"); d.northBuilt = t.getBoolean("north"); d.marketState = t.contains("marketState") ? t.getInt("marketState") : t.getBoolean("marketV2") ? 2 : 0;
        d.townCenter = BlockPos.of(t.getLong("townCenter"));
        ListTag l = t.getList("structures", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); d.structures.add(new Entry(c.getString("id"), c.getString("name"), c.getInt("x"), c.getInt("z"))); }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putBoolean("townBuilt", townBuilt); t.putInt("layout", layout); t.putBoolean("roads", roadsBuilt); t.putBoolean("north", northBuilt); t.putInt("marketState", marketState);
        t.putLong("townCenter", townCenter.asLong());
        ListTag l = new ListTag();
        for (Entry e : structures) { CompoundTag c = new CompoundTag(); c.putString("id", e.id); c.putString("name", e.name); c.putInt("x", e.x); c.putInt("z", e.z); l.add(c); }
        t.put("structures", l);
        return t;
    }
    public void add(Entry e) {
        for (Entry o : structures) if (o.id.equals(e.id) && Math.abs(o.x - e.x) < 8 && Math.abs(o.z - e.z) < 8) return;
        structures.add(e); setDirty();
    }
}
