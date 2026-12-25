/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.metals;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 040 parity2: where the smelting furnaces of the overworld stand, so a business page knows them from far away. A furnace writes itself down. */
public final class Furnaces extends SavedData {
    private final Map<Long, Integer> at = new LinkedHashMap<>();

    public static Furnaces get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Furnaces::new, Furnaces::load), "indc_furnaces");
    }

    /** From the furnace's own tick, every 10 s; the furnaces of town companies are not a player's business. */
    public static void note(ServerLevel sl, BlockPos pos, SmelterBlockEntity f) {
        if (sl != sl.getServer().overworld() || f.handler() == null) return;
        Furnaces d = get(sl.getServer());
        Integer was = d.at.put(pos.asLong(), f.kind().ordinal());
        if (was == null || was != f.kind().ordinal()) d.setDirty();
    }

    /** The furnaces in the box that stand on somebody's land, as machines of that land. Loads nothing. */
    public static List<ShopRegistry.Rec> in(MinecraftServer s, int x0, int z0, int x1, int z1) {
        List<ShopRegistry.Rec> out = new ArrayList<>();
        if (x1 <= x0) return out;
        Furnaces d = get(s);
        ServerLevel ow = s.overworld();
        for (var it = d.at.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            BlockPos p = BlockPos.of(e.getKey());
            if (p.getX() < x0 || p.getX() > x1 || p.getZ() < z0 || p.getZ() > z1) continue;
            if (ow.isLoaded(p) && !(ow.getBlockEntity(p) instanceof SmelterBlockEntity)) { it.remove(); d.setDirty(); continue; }
            Claim c = PropertyData.get(ow).claimAt(p.getX(), p.getZ());
            if (c == null || c.owner == null) continue;
            Smelters.Kind k = Smelters.Kind.values()[Math.floorMod(e.getValue(), Smelters.Kind.values().length)];
            ShopRegistry.Rec r = new ShopRegistry.Rec();
            r.pos = p;
            r.owner = c.owner;
            r.snap.putString("type", k.display);
            r.snap.putInt("tier", 1);
            out.add(r);
        }
        return out;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        at.forEach((p, k) -> all.putInt(Long.toString(p), k));
        t.put("at", all);
        return t;
    }

    static Furnaces load(CompoundTag t, HolderLookup.Provider reg) {
        Furnaces d = new Furnaces();
        CompoundTag all = t.getCompound("at");
        for (String k : all.getAllKeys()) d.at.put(Long.parseLong(k), all.getInt(k));
        return d;
    }
}
