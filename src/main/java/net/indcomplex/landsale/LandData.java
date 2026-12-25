/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

public final class LandData extends SavedData {
    private final Map<Integer, Parcel> parcels = new LinkedHashMap<>();

    public static LandData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(LandData::new, LandData::load), "indc_land");
    }
    public Parcel parcel(int claimId) { return parcels.get(claimId); }
    public boolean isParcel(int claimId) { return parcels.containsKey(claimId); }
    public java.util.Collection<Parcel> all() { return parcels.values(); }
    public void put(Parcel p) { parcels.put(p.claimId(), p); setDirty(); }
    public void remove(int claimId) { if (parcels.remove(claimId) != null) setDirty(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Parcel p : parcels.values()) l.add(p.save());
        t.put("parcels", l);
        return t;
    }
    static LandData load(CompoundTag t, HolderLookup.Provider reg) {
        LandData d = new LandData();
        for (Tag x : t.getList("parcels", Tag.TAG_COMPOUND)) { Parcel p = Parcel.load((CompoundTag) x); d.parcels.put(p.claimId(), p); }
        return d;
    }
}
