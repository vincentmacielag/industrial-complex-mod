/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;

/** What a place needs to count as a port. Looks only at chunks that are already loaded. */
final class PortRules {
    private PortRules() {}

    static final int WATER_RADIUS = 48, WATER_STEP = 4, WATER_DEPTH = 4, WATER_SPOTS = 16;
    static final int ROAD_LONG = 8, ROAD_HALF = 1;

    static String landAccount(ServerLevel lv, BlockPos pos) {
        Claim c = PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        if (c != null && c.owner != null) return c.company() ? "biz:" + c.biz : c.owner.toString();
        var docks = DockData.get(lv).docks;
        for (DockDef d : DockDef.list()) {
            var st = docks.get(d.id);
            if (st == null || st.owner.isEmpty()) continue;
            int[] b = d.bounds();
            if (pos.getX() >= b[0] && pos.getX() <= b[2] && pos.getZ() >= b[1] && pos.getZ() <= b[3]) return st.owner;
        }
        return "";
    }

    record Water(int spots, BlockPos nearest) {
        boolean enough() { return spots >= WATER_SPOTS; }
    }

    /** Deep water at sea level next to the office, sampled every few blocks. */
    static Water water(ServerLevel lv, BlockPos pos) {
        int spots = 0, sea = lv.getSeaLevel();
        BlockPos best = null;
        for (int dx = -WATER_RADIUS; dx <= WATER_RADIUS; dx += WATER_STEP) for (int dz = -WATER_RADIUS; dz <= WATER_RADIUS; dz += WATER_STEP) {
            int x = pos.getX() + dx, z = pos.getZ() + dz;
            if (!lv.hasChunk(x >> 4, z >> 4)) continue;
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), floor = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            if (top - floor < WATER_DEPTH || Math.abs(top - 1 - sea) > 2) continue;
            BlockPos at = new BlockPos(x, top - 1, z);
            if (!lv.getFluidState(at).is(FluidTags.WATER)) continue;
            spots++;
            if (best == null || at.distSqr(pos) < best.distSqr(pos)) best = at;
        }
        return new Water(spots, best);
    }

    /** A flat strip 3 wide and 8 long in front of one side, level with the office, with room for a truck above it. */
    static boolean truckAccess(ServerLevel lv, BlockPos office) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Direction side = d.getClockWise();
            boolean clear = true;
            for (int i = 1; i <= ROAD_LONG && clear; i++) for (int w = -ROAD_HALF; w <= ROAD_HALF && clear; w++) {
                BlockPos at = office.relative(d, i).relative(side, w);
                if (!lv.isLoaded(at) || lv.getBlockState(at.below()).getCollisionShape(lv, at.below()).isEmpty()) clear = false;
                for (int h = 0; h < 3 && clear; h++) if (!lv.getBlockState(at.above(h)).getCollisionShape(lv, at.above(h)).isEmpty()) clear = false;
            }
            if (clear) return true;
        }
        return false;
    }
}
