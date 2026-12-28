/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.pharmalab;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The clean rule. A pharma lab machine (not the stability chamber or the QC lab) starts a cycle only with a roof above it and a
 * GMP Air Unit within {@link #RANGE} blocks. Only loaded chunks are looked at. The answer is kept for 5 seconds.
 */
public final class CleanZone {
    private CleanZone() {}
    public static final int RANGE = 12;
    private static final int KEEP = 100;

    private static final Map<ProductionMachineBlockEntity, long[]> SEEN = new WeakHashMap<>();

    static boolean needed(MachineType t) {
        return t.kind == MachineType.Kind.PHARMALAB && t != MachineType.PHARMA_STABILITY_CHAMBER && t != MachineType.PHARMA_QC_LAB
                || t == MachineType.EUV_SCANNER && PharmaLab.on();
    }

    /** Server thread only: true when this machine may not start a cycle now. */
    public static boolean blocked(ProductionMachineBlockEntity be) {
        MachineType t = be.machineType();
        if (!needed(t) || be.getLevel() == null) return false;
        long now = be.getLevel().getGameTime();
        long[] c = SEEN.get(be);
        if (c == null || now < c[0] - KEEP || now >= c[0]) {
            c = new long[]{now + KEEP, problem(be) == null ? 0 : 1};
            SEEN.put(be, c);
        }
        return c[1] != 0;
    }

    public static String scanner(ProductionMachineBlockEntity be) {
        if (be.machineType() != MachineType.EUV_SCANNER || !blocked(be)) return null;
        Level lv = be.getLevel();
        if (lv == null) return null;
        BlockPos c = be.getBlockPos();
        int minX = c.getX(), maxX = c.getX(), minZ = c.getZ(), maxZ = c.getZ();
        for (BlockPos p : Multiblock.cells(c, be.facing(), be.machineType())) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }
        for (int cx = (minX - RANGE) >> 4; cx <= (maxX + RANGE) >> 4; cx++)
            for (int cz = (minZ - RANGE) >> 4; cz <= (maxZ + RANGE) >> 4; cz++)
                if (!lv.hasChunk(cx, cz)) return null;
        String why = problem(be);
        return why == null ? null : "The " + be.machineType().display + " cannot start: " + why;
    }

    /** Forget the kept answer (checks, and after a player changes the room). */
    static void forget() { SEEN.clear(); }

    /** null = clean; else what is missing, in plain words. Checks roof and air units across the full multiblock footprint. */
    static String problem(ProductionMachineBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) return null;
        BlockPos pos = be.getBlockPos();
        int topY = pos.getY() + be.machineType().h;
        boolean roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > topY;
        if (!roof) {
            for (BlockPos p : Multiblock.cells(pos, be.facing(), be.machineType())) {
                if (p.getY() == pos.getY() && level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) > topY) {
                    roof = true;
                    break;
                }
            }
        }
        boolean air = airUnitNear(be);
        return formatProblem(roof, air);
    }

    /** null = clean; else what is missing, in plain words. */
    static String problem(Level level, BlockPos pos, int height) {
        if (level.getBlockEntity(pos) instanceof ProductionMachineBlockEntity be) return problem(be);
        boolean roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + height;
        boolean air = airUnitNear(level, pos);
        return formatProblem(roof, air);
    }

    private static String formatProblem(boolean roof, boolean air) {
        if (roof && air) return null;
        if (!roof && !air) return "no roof above it and no GMP Air Unit within " + RANGE + " blocks";
        return !roof ? "no roof above it" : "no GMP Air Unit within " + RANGE + " blocks";
    }

    private static boolean airUnitNear(ProductionMachineBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) return false;
        BlockPos c = be.getBlockPos();
        int minX = c.getX(), maxX = c.getX(), minY = c.getY(), maxY = c.getY(), minZ = c.getZ(), maxZ = c.getZ();
        List<BlockPos> cells = Multiblock.cells(c, be.facing(), be.machineType());
        for (BlockPos p : cells) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() > maxY) maxY = p.getY();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }
        return airUnitInBox(level, minX - RANGE, maxX + RANGE, minY - RANGE, maxY + RANGE, minZ - RANGE, maxZ + RANGE);
    }

    private static boolean airUnitNear(Level level, BlockPos c) {
        return airUnitInBox(level, c.getX() - RANGE, c.getX() + RANGE, c.getY() - RANGE, c.getY() + RANGE, c.getZ() - RANGE, c.getZ() + RANGE);
    }

    private static boolean airUnitInBox(Level level, int x0, int x1, int y0Raw, int y1Raw, int z0, int z1) {
        int y0 = Math.max(level.getMinBuildHeight(), y0Raw), y1 = Math.min(level.getMaxBuildHeight() - 1, y1Raw);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            if (!level.hasChunk(cx, cz)) continue;
            LevelChunk ch = level.getChunk(cx, cz);
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                LevelChunkSection sec = ch.getSection(ch.getSectionIndexFromSectionY(sy));
                if (!sec.maybeHas((BlockState s) -> s.is(PharmaLab.AIR_UNIT.get()))) continue;
                for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++)
                    for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++)
                        for (int y = Math.max(y0, sy << 4); y <= Math.min(y1, (sy << 4) + 15); y++)
                            if (sec.getBlockState(x & 15, y & 15, z & 15).is(PharmaLab.AIR_UNIT.get())) return true;
            }
        }
        return false;
    }
}
