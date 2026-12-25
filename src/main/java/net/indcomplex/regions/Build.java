/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Live (command-time) placement of a regional place. */
public final class Build {
    private Build() {}

    static void forceLoad(ServerLevel level, int x1, int z1, int x2, int z2) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) level.getChunk(cx, cz);
    }

    /** baseY = ground block level (local y=0). Returns centre. */
    public static BlockPos placeLive(ServerLevel level, Places.Place s, int cx, int cz, Rotation rot, long seed, Integer forcedBaseY) {
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int ww = sw ? s.sz() : s.sx(), wd = sw ? s.sx() : s.sz();
        int x0 = cx - ww / 2, z0 = cz - wd / 2;
        forceLoad(level, x0 - 2 - net.indcomplex.core.Ground.MARGIN, z0 - 2 - net.indcomplex.core.Ground.MARGIN, x0 + ww + 2 + net.indcomplex.core.Ground.MARGIN, z0 + wd + 2 + net.indcomplex.core.Ground.MARGIN);
        int baseY;
        if (forcedBaseY != null) baseY = forcedBaseY;
        else {
            int[] h = new int[25]; int i = 0;
            for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++)
                h[i++] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + (ww - 1) * a / 4, z0 + (wd - 1) * b / 4);
            java.util.Arrays.sort(h);
            baseY = h[12] - 1;
        }
        BoundingBox clip = new BoundingBox(x0 - 1 - net.indcomplex.core.Ground.MARGIN, level.getMinBuildHeight(), z0 - 1 - net.indcomplex.core.Ground.MARGIN, x0 + ww + net.indcomplex.core.Ground.MARGIN, level.getMaxBuildHeight() - 1, z0 + wd + net.indcomplex.core.Ground.MARGIN);
        Canvas c = new Canvas(level, clip, x0, baseY, z0, s.sx(), s.sz(), rot, seed);
        if (!c.isEmpty()) {
            s.build().accept(c);
            c.finish();
            for (Canvas.NpcSpawn n : c.npcs) Regions.spawnNpc(level, n);
        }
        return new BlockPos(cx, baseY, cz);
    }
}
