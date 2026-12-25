/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.cargo.SeaLanes;
import net.indcomplex.map.NationMap;
import net.indcomplex.naval.NavalData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

final class Sea {
    private Sea() {}

    static final int MIN_DEPTH = 8, MAX_DEPTH = 28;
    static final int LAND_GAP = 64, PORT_GAP = 300, LANE_GAP = 96;

    /** water depth over the terrain as the world generator makes it; 0 on dry land */
    static int depth(ServerLevel lv, int x, int z) {
        int sea = lv.getChunkSource().getGenerator().getSeaLevel();
        if (NationMap.active(lv)) return Math.max(0, sea - 1 - (int) Math.round(NationMap.get().heightAt(x, z)));
        var gen = lv.getChunkSource().getGenerator();
        var rs = lv.getChunkSource().randomState();
        int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lv, rs);
        int top = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lv, rs);
        return Math.max(0, top - floor);
    }

    static double toBox(int x, int z, int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(Math.min(x0, x1) - x, x - Math.max(x0, x1)));
        double dz = Math.max(0, Math.max(Math.min(z0, z1) - z, z - Math.max(z0, z1)));
        return Math.hypot(dx, dz);
    }

    /** null = fine, else what is too close */
    static String blocked(ServerLevel lv, int x, int z) {
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        List<Claim> all = new ArrayList<>(d.lots.values());
        all.addAll(d.deeds);
        all.addAll(d.exts);
        for (Claim c : all) if (c.owner != null && toBox(x, z, c.x0, c.z0, c.x1, c.z1) < LAND_GAP) return "owned land";
        for (NavalData.Port p : NavalData.get(lv.getServer().overworld()).ports.values()) {
            var at = p.origin != null ? p.origin : p.pos;
            if (Math.hypot(at.getX() - x, at.getZ() - z) < PORT_GAP) return "port";
        }
        if (NationMap.active(lv)) for (NationMap.Site s : NationMap.get().sites) {
            int[] h = s.harbour();
            if (h != null && Math.hypot(h[0] - x, h[1] - z) < PORT_GAP) return "harbour";
        }
        if (SeaLanes.distance(x, z) < LANE_GAP) return "ship lane";
        return null;
    }
}
