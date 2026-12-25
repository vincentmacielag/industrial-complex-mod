/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;

/** Shared building helpers for the outposts / industry sites. */
final class Gen {
    private Gen() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Palette for a themed building. */
    record Pal(Block wall, Block log, Block floor, Block stair, Block slab, Block roofFill, Block door, Block trapdoor, Block fence, Block planks) {}
    static final Pal SPRUCE = new Pal(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_TRAPDOOR, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PLANKS);
    static final Pal OAK = new Pal(Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.SPRUCE_PLANKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.OAK_DOOR, Blocks.OAK_TRAPDOOR, Blocks.OAK_FENCE, Blocks.OAK_PLANKS);
    static final Pal JUNGLE = new Pal(Blocks.JUNGLE_PLANKS, Blocks.STRIPPED_JUNGLE_LOG, Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_STAIRS, Blocks.BAMBOO_SLAB, Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_DOOR, Blocks.BAMBOO_TRAPDOOR, Blocks.BAMBOO_FENCE, Blocks.BAMBOO_PLANKS);
    static final Pal WEST = new Pal(Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_PLANKS);
    static final Pal BARN = new Pal(Blocks.RED_TERRACOTTA, Blocks.STRIPPED_SPRUCE_LOG, Blocks.OAK_PLANKS, Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE_SLAB, Blocks.COBBLESTONE, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_TRAPDOOR, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PLANKS);

    /** Furnished hut with corner posts, windows, door and gable roof. doorDir is the side the door is on. */
    static void hut(Canvas c, int x1, int z1, int x2, int z2, int h, Pal p, Direction doorDir, boolean ridgeAlongX, int seed) {
        c.room(x1, 0, z1, x2, h, z2, p.wall());
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, p.floor());
        for (int y = 1; y <= h; y++) for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.log(k[0], y, k[1], p.log(), 'y');
        // base course + beam
        c.logLine(x1, h, z1, x2, h, z1, p.log(), 'x'); c.logLine(x1, h, z2, x2, h, z2, p.log(), 'x');
        c.logLine(x1, h, z1, x1, h, z2, p.log(), 'z'); c.logLine(x2, h, z1, x2, h, z2, p.log(), 'z');
        // windows
        for (Direction d : new Direction[]{N, S, E, W}) {
            boolean alongX = d.getAxis() == Direction.Axis.Z;
            int a1 = alongX ? x1 : z1, a2 = alongX ? x2 : z2;
            for (int a = a1 + 2; a <= a2 - 2; a += 3) {
                int px = alongX ? a : (d == W ? x1 : x2), pz = alongX ? (d == N ? z1 : z2) : a;
                boolean isDoor = d == doorDir && Math.abs(a - (a1 + a2) / 2) <= 1;
                if (isDoor) continue;
                c.set(px, 2, pz, Blocks.GLASS_PANE);
                int ox = alongX ? 1 : 0, oz = alongX ? 0 : 1;
                for (int s = -1; s <= 1; s += 2) c.trapdoor(px + d.getStepX() + ox * s, 2, pz + d.getStepZ() + oz * s, p.trapdoor(), d, false, true);
            }
        }
        // door
        boolean alongX = doorDir.getAxis() == Direction.Axis.Z;
        int dx = alongX ? (x1 + x2) / 2 : (doorDir == E ? x2 : x1), dz = alongX ? (doorDir == S ? z2 : z1) : (z1 + z2) / 2;
        c.set(dx, 1, dz, Blocks.AIR); c.set(dx, 2, dz, Blocks.AIR);
        Kit.door(c, dx, 1, dz, p.door(), doorDir);
        c.set(dx + doorDir.getStepX(), 0, dz + doorDir.getStepZ(), Blocks.COBBLESTONE);
        c.set(dx + (alongX ? 1 : 0) + doorDir.getStepX(), 3, dz + (alongX ? 0 : 1) + doorDir.getStepZ(), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        // roof
        Kit.gable(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, h + 1, ridgeAlongX, p.stair(), p.slab(), p.roofFill());
        // gable ends (fill the triangle with planks)
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        // interior
        int ix = (x1 + x2) / 2, iz = (z1 + z2) / 2;
        Kit.hangingLantern(c, ix, h - 1, iz, 0);
        if ((seed & 1) == 0) { Kit.bed(c, x1 + 1, 1, z1 + 1, E, Blocks.RED_BED); Kit.chest(c, x2 - 1, 1, z1 + 1, W); }
        else { Kit.table(c, ix, 1, iz, p.fence(), Blocks.SPRUCE_PRESSURE_PLATE); Kit.chair(c, ix - 1, 1, iz, Blocks.SPRUCE_STAIRS, E); Kit.barrel(c, x1 + 1, 1, z2 - 1); }
        c.set(x2 - 1, 1, z2 - 1, Blocks.BOOKSHELF); c.set(x1 + 1, 1, z2 - 1, Blocks.CRAFTING_TABLE);
        c.fill(x1 + 1, 1, z1 + 1, x1 + 1, 1, z1 + 1, Blocks.AIR.defaultBlockState().getBlock() == null ? Blocks.AIR : Blocks.AIR);
    }

    /** Counter across a building interior (line at y=1 with chairs) returns NPC cell behind it. */
    static void counter(Canvas c, int x1, int z, int x2, Block top, Block under) {
        for (int x = x1; x <= x2; x++) { c.set(x, 1, z, under); c.slab(x, 2, z, top == null ? Blocks.SPRUCE_SLAB : Blocks.SPRUCE_SLAB, false); }
    }

    /** Vertical log pillar with cap. */
    static void post(Canvas c, int x, int y1, int y2, int z, Block log) { for (int y = y1; y <= y2; y++) c.log(x, y, z, log, 'y'); }

    /** Simple block pickup truck / lorry facing +z (cab at +z). Cargo bed in `bed` material. */
    static void truck(Canvas c, int x, int z, boolean alongZ, Block body, Block bed, boolean cargo) {
        // length 9 (along z), width 4 (x..x+3), wheels
        int x1 = x, x2 = x + 3, z1 = z, z2 = z + 9;
        c.fill(x1, 2, z1, x2, 2, z2, Blocks.GRAY_CONCRETE);                       // chassis
        for (int zz : new int[]{z1 + 1, z1 + 2, z2 - 2, z2 - 1}) { c.set(x1 - 1, 1, zz, Blocks.BLACK_CONCRETE); c.set(x2 + 1, 1, zz, Blocks.BLACK_CONCRETE); c.set(x1 - 1, 2, zz, Blocks.BLACK_CONCRETE); c.set(x2 + 1, 2, zz, Blocks.BLACK_CONCRETE); }
        c.fill(x1, 3, z2 - 3, x2, 5, z2, body);                                    // cab
        c.fill(x1 + 1, 4, z2 - 3, x2 - 1, 4, z2 - 3, Blocks.LIGHT_BLUE_STAINED_GLASS);
        c.fill(x1, 4, z2, x2, 4, z2, Blocks.LIGHT_BLUE_STAINED_GLASS);
        c.fill(x1 + 1, 3, z2, x2 - 1, 3, z2, Blocks.GRAY_CONCRETE);
        c.set(x1, 3, z2, Blocks.YELLOW_CONCRETE); c.set(x2, 3, z2, Blocks.YELLOW_CONCRETE);
        c.fill(x1, 3, z1, x2, 3, z2 - 4, bed);                                     // flatbed
        c.walls(x1, 4, z1, x2, 4, z2 - 4, bed);
        if (cargo) for (int xx = x1 + 1; xx <= x2 - 1; xx++) for (int zz = z1 + 1; zz <= z2 - 5; zz++) c.set(xx, 4, zz, (xx + zz) % 2 == 0 ? Blocks.BARREL : Blocks.OAK_LOG);
    }
}
