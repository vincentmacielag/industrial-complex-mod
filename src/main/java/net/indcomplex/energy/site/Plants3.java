/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;

/** Geothermal, oil and biomass plants. */
final class Plants3 {
    private Plants3() {}
    private static final Object[][] SEG = {{8, 2.5, Blocks.LIGHT_GRAY_CONCRETE}, {10, 3.0, Blocks.CYAN_TERRACOTTA}, {4, 2.0, Blocks.GRAY_CONCRETE}};

    static void geothermal(Gx g, String name) {
        Gx.Pal pal = g.pal;
        Kit.thermalFront(g, name, 6, 62, SEG, true);
        g.fill(4, 0, 4, g.S - 5, 0, 44, Blocks.BLACKSTONE);
        for (int k = 0; k < 4; k++) {
            int wx = 14 + k * 16, wz = 12 + (k % 2) * 14;
            g.fill(wx - 2, 0, wz - 2, wx + 2, 0, wz + 2, Blocks.POLISHED_BLACKSTONE_BRICKS);
            g.fill(wx, 1, wz, wx, 12, wz, Blocks.IRON_BLOCK);
            for (int y = 3; y <= 11; y += 4) g.fill(wx - 1, y, wz, wx + 1, y, wz, Blocks.IRON_BLOCK);
            g.set(wx, 13, wz, Blocks.LIGHTNING_ROD); g.flood(wx, 4, wz + 3, Direction.SOUTH);
            g.steam.add(new int[]{wx + 1, 14, wz, 2});
            Plants1.pipeZ(g, wx, wz + 1, 44, 2.5, 1.0, Blocks.WHITE_CONCRETE);
        }
        Plants1.pipeX(g, 14, 62, 44, 2.5, 1.0, Blocks.WHITE_CONCRETE);
        g.coolingTower(78, 24, 1, 30, 8, 5.5, 6.5, pal.wall(), pal.wall2());
        g.sign(8, 2, 44, Direction.SOUTH, "WELL FIELD", "hot steam", "keep out");
    }

    static void oil(Gx g, String name) {
        Gx.Pal pal = g.pal;
        Kit.thermalFront(g, name, 6, 62, SEG, false);
        g.fill(6, 0, 4, 66, 0, 24, Blocks.GRAVEL); g.walls(6, 0, 4, 66, 1, 24, pal.base());
        for (int k = 0; k < 4; k++) Kit.tank(g, 14 + k * 14, 14, 5.5, 9, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        g.chimney(10, 30, 1, 40, 2.4, 1.6, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE); g.steam.add(new int[]{10, 42, 30, 1});
        g.fill(4, 1, 30, 4, 34, 30, Blocks.IRON_BLOCK); g.set(4, 35, 30, Blocks.ORANGE_CONCRETE);
        g.sign(8, 2, 24, Direction.SOUTH, "TANK FARM", "no flame", "no entry");
        for (int x = 12; x <= 60; x += 12) g.flood(x, 8, 25, Direction.SOUTH);
    }

    static void biomass(Gx g, String name) {
        Gx.Pal pal = g.pal;
        Kit.thermalFront(g, name, 6, 62, SEG, false);
        g.fill(6, 0, 4, 40, 0, 26, Blocks.COARSE_DIRT);
        Kit.pile(g, 16, 14, 8, 6, 7, Blocks.HAY_BLOCK, Blocks.BROWN_WOOL);
        Kit.pile(g, 32, 16, 6, 5, 6, Blocks.OAK_LOG, Blocks.HAY_BLOCK);
        for (int k = 0; k < 2; k++) { double sx = 52 + k * 9; g.ring(sx, 14, 3.5, 1, 18, Blocks.WHITE_CONCRETE); g.cyl(sx, 14, 3.5, 19, 19, Blocks.LIGHT_GRAY_CONCRETE); g.cyl(sx, 14, 3.5, 0, 0, pal.base()); }
        g.chimney(48, 30, 1, 36, 2.2, 1.5, Blocks.BRICKS, Blocks.RED_CONCRETE); g.steam.add(new int[]{48, 38, 30, 0});
        g.sign(8, 2, 28, Direction.SOUTH, "FUEL YARD", "keep clear", "");
        for (int x = 12; x <= 56; x += 12) g.flood(x, 8, 28, Direction.SOUTH);
    }
}
