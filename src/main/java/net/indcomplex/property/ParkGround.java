/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Ground pass of the Industrial Park: flatten, roads, sidewalks, yards, lot markings, street lamps. One chunk at a time. */
public final class ParkGround {
    private ParkGround() {}
    private static final int F = 2 | 16;

    private static final BlockState ROAD = Blocks.GRAY_CONCRETE.defaultBlockState();
    private static final BlockState LINE = Blocks.YELLOW_CONCRETE.defaultBlockState();
    private static final BlockState WALK = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState YARD = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();

    /** Surface block for a park-relative column. */
    public static BlockState surface(int rx, int rz) {
        if (ParkLayout.isRoad(rx, rz)) return ParkLayout.isRoadLine(rx, rz) ? LINE : ROAD;
        ParkLayout.LotSpec l = ParkLayout.lotAt(rx, rz);
        if (l != null) { if (ParkLayout.onPlotRim(l, rx, rz) && Math.floorMod(rx + rz, 4) < 3) return LINE;
            int h = (rx * 73856093) ^ (rz * 19349663); h = (h ^ (h >>> 11)) & 0x3F;
            return h < 5 ? STONE : h < 8 ? GRAVEL : YARD; }
        if (ParkLayout.inOffice(rx, rz)) return YARD;
        if (ParkLayout.isSidewalk(rx, rz)) return WALK;
        return GRASS;
    }

    /** Street lamps and plot corner bollards for a column (above the surface at gy). */
    public static void decor(ServerLevel lv, PropertyData d, int rx, int rz, int gy) {
        int x = d.ox + rx, z = d.oz + rz;
        BlockState wall = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState();
        if (ParkLayout.lampArmDir(rx, rz) != 0) {
            for (int y = 1; y <= 5; y++) lv.setBlock(new BlockPos(x, gy + y, z), wall, F);
            lv.setBlock(new BlockPos(x, gy + 6, z), Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState(), F);
        } else if (ParkLayout.lampArmDir(rx, rz - 1) == 1 || ParkLayout.lampArmDir(rx, rz + 1) == -1) {
            lv.setBlock(new BlockPos(x, gy + 6, z), Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState(), F);
            lv.setBlock(new BlockPos(x, gy + 5, z), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true), F);
        } else if (ParkLayout.isPlotCorner(rx, rz)) {
            lv.setBlock(new BlockPos(x, gy + 1, z), Blocks.STONE_BRICK_WALL.defaultBlockState(), F);
            lv.setBlock(new BlockPos(x, gy + 2, z), Blocks.STONE_BRICK_WALL.defaultBlockState(), F);
            lv.setBlock(new BlockPos(x, gy + 3, z), Blocks.LANTERN.defaultBlockState(), F);
        } else if (lv.getBlockState(new BlockPos(x, gy, z)).is(Blocks.GRASS_BLOCK)) {
            int h = (rx * 73856093) ^ (rz * 19349663);
            h = (h ^ (h >>> 13)) & 0xFF;
            if (h < 14) lv.setBlock(new BlockPos(x, gy + 1, z), Blocks.SHORT_GRASS.defaultBlockState(), F);
            else if (h < 17) lv.setBlock(new BlockPos(x, gy + 1, z), (h == 14 ? Blocks.DANDELION : h == 15 ? Blocks.POPPY : Blocks.CORNFLOWER).defaultBlockState(), F);
        }
    }

    private static boolean ground(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS);
    }

    /** Sold or granted land: every deed and ext, and a park lot that has an owner. Never written by the ground work. */
    static boolean claimed(PropertyData d, int x, int z) {
        Claim c = d.claimAt(x, z);
        return c != null && (c.kind != Claim.Kind.LOT || c.owner != null);
    }

    /** One chunk of park ground from step `from` on, until the deadline (nanoTime). Returns the next step, -1 = finished.
     *  Steps: 256 park columns, then the blend columns and its terraces. At least one step a call, each step once.
     *  The caller makes sure the chunk and the ones around it are loaded. */
    static int buildChunk(ServerLevel lv, PropertyData d, int cx, int cz, int from, long deadline) {
        int gy = d.groundY;
        int minY = lv.getMinBuildHeight(), maxY = lv.getMaxBuildHeight() - 1;
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int i = from; i < 256; i++) {
            if (i > from && System.nanoTime() > deadline) return i;
            int x = cx * 16 + i / 16, z = cz * 16 + i % 16;
            int rx = x - d.ox, rz = z - d.oz;
            if (!ParkLayout.inBounds(rx, rz) || claimed(d, x, z)) continue;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
            for (int y = gy + 1; y <= Math.min(gy + 40, maxY); y++) { p.setY(y); if (!lv.getBlockState(p).isAir()) lv.setBlock(p, air, F); }
            for (int y = gy - 1, depth = 0; y > minY && depth < 40; y--, depth++) {
                p.setY(y);
                if (ground(lv.getBlockState(p))) break;
                lv.setBlock(p, (depth < 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), F);
            }
            p.setY(gy);
            lv.setBlock(p, surface(rx, rz), F);
            decor(lv, d, rx, rz, gy);
        }
        BoundingBox clip = new BoundingBox(cx * 16, minY, cz * 16, cx * 16 + 15, maxY, cz * 16 + 15);
        int next = new net.indcomplex.core.Ground.Blend(lv, clip, gy).keepOff((x, z) -> claimed(d, x, z)).ring(d.ox + ParkLayout.X_MIN, d.oz + ParkLayout.Z_MIN,
                d.ox + ParkLayout.X_MAX, d.oz + ParkLayout.Z_MAX, Math.max(0, from - 256), deadline);
        return next < 0 ? -1 : 256 + next;
    }
}
