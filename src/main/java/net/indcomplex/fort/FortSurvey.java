/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

import net.indcomplex.campus.Campus;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.sentry.SentryBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;

import java.util.*;

public final class FortSurvey implements FortGrid.Terrain {
    private final ServerLevel lv;
    /** recorded fort blocks and campus fence blocks: the block that was put there */
    final Map<BlockPos, BlockState> recorded = new HashMap<>();
    private final Set<Long> armed = new HashSet<>(), fenceSites = new HashSet<>();
    private final Map<Long, Integer> beds = new HashMap<>();
    private final Map<Long, int[]> placed = new HashMap<>();
    private final List<int[]> buildings = new ArrayList<>(), works = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private final Map<Long, String> wallColumns = new HashMap<>();

    FortSurvey(ServerLevel lv, AABB land, Map<BlockPos, BlockState> fort) {
        this.lv = lv;
        recorded.putAll(fort);
        for (ConstructData.Site s : ConstructData.get(lv).sites.values()) {
            if (s.what.startsWith("fort_")) continue;
            if (s.x1b < land.minX || s.x0b > land.maxX || s.z1b < land.minZ || s.z0b > land.maxZ) continue;
            if (!s.done) works.add(new int[]{s.x0b, s.z0b, s.x1b, s.z1b});
            if (s.what.equals("campus_fence")) {
                for (int i = 0; i < s.pos.size(); i++) if (!s.state.get(i).isAir()) recorded.put(s.pos.get(i), s.state.get(i));
            } else if (s.wall) {
                for (BlockPos q : s.pos) wallColumns.put(BlockPos.asLong(q.getX(), 0, q.getZ()), "builders' wall");
            } else {
                buildings.add(new int[]{s.x0b, s.z0b, s.x1b, s.z1b});
                names.add(s.what.replace('_', ' '));
            }
        }
        for (Emplaced e : lv.getEntitiesOfClass(Emplaced.class, land.inflate(2))) armed.add(BlockPos.asLong(e.getBlockX(), 0, e.getBlockZ()));
    }

    private final Map<Long, Boolean> busy = new HashMap<>();

    /** The block as FortGround sees it. */
    private int kind(BlockPos at) {
        BlockState s = lv.getBlockState(at);
        if (s.isAir()) return FortGround.OPEN;
        BlockState mine = recorded.get(at);
        if (mine != null && mine.getBlock() == s.getBlock()) return FortGround.FORT;
        if (s.hasBlockEntity()) return FortGround.OTHER;
        if (s.getBlock() instanceof LeavesBlock) return s.getValue(LeavesBlock.PERSISTENT) ? FortGround.OTHER : FortGround.LEAF;
        if (s.is(BlockTags.LOGS)) {
            String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();   // stripped and all-bark logs never grow
            return id.endsWith("_log") && !id.startsWith("stripped") ? FortGround.LOG : FortGround.OTHER;
        }
        if (!s.getFluidState().isEmpty() && s.canBeReplaced()) return FortGround.WATER;
        if (s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE)
                || s.is(Blocks.BAMBOO) || s.is(Blocks.SNOW)) return FortGround.OPEN;
        if (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)) return FortGround.SOIL;
        if (s.is(BlockTags.TERRACOTTA)) {   // only the plain badlands colours, only in the badlands
            boolean band = s.is(Blocks.TERRACOTTA) || s.is(Blocks.WHITE_TERRACOTTA) || s.is(Blocks.ORANGE_TERRACOTTA) || s.is(Blocks.YELLOW_TERRACOTTA)
                    || s.is(Blocks.BROWN_TERRACOTTA) || s.is(Blocks.RED_TERRACOTTA) || s.is(Blocks.LIGHT_GRAY_TERRACOTTA);
            return band && lv.getBiome(at).is(BiomeTags.IS_BADLANDS) ? FortGround.ROCK : FortGround.OTHER;
        }
        if (s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE))
            return lv.getBiome(at).value().coldEnoughToSnow(at) ? FortGround.ROCK : FortGround.STONE;
        if (s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE))
            return lv.getBiome(at).is(BiomeTags.IS_BADLANDS) ? FortGround.ROCK : FortGround.STONE;
        if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Tags.Blocks.ORES) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.CALCITE)) {
            var biome = lv.getBiome(at);
            return biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL) || biome.is(Biomes.STONY_SHORE) ? FortGround.ROCK : FortGround.STONE;
        }
        return FortGround.OTHER;
    }

    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private final FortGround.Cells cells = (x, y, z) -> kind(probe.set(x, y, z));

    ServerLevel world() { return lv; }

    /** May a crew take this block away or build over it. */
    boolean clearable(BlockPos at) {
        return switch (kind(at)) {
            case FortGround.OPEN, FortGround.WATER, FortGround.LEAF, FortGround.FORT -> true;
            case FortGround.LOG -> FortGround.tree(cells, at.getX(), at.getY(), at.getZ());
            case FortGround.SOIL, FortGround.STONE, FortGround.ROCK -> FortGround.ground(cells, at.getX(), at.getY(), at.getZ());
            default -> false;
        };
    }

    @Override public int bed(int x, int z) {
        return beds.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            while (y > lv.getMinBuildHeight() + 1 && !FortGround.ground(cells, x, y, z)) y--;
            return y;
        });
    }

    @Override public int water(int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, bed(x, z) + 1, z);
        int n = 0;
        while (n < 16 && !lv.getFluidState(p).isEmpty()) { n++; p.move(0, 1, 0); }
        return n;
    }

    @Override public String building(int x, int z) {
        for (int i = 0; i < buildings.size(); i++) {
            int[] b = buildings.get(i);
            if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) return names.get(i);
        }
        return wallColumns.get(BlockPos.asLong(x, 0, z));
    }

    @Override public int[] placed(int x, int z) {
        int[] found = placed.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
            int bed = bed(x, z);
            for (int y = bed + 1; y <= bed + 14; y++) {
                BlockPos at = new BlockPos(x, y, z);
                if (lv.getBlockState(at).getBlock() instanceof SentryBlock) armed.add(k);
                if (!clearable(at)) return new int[]{x, y, z};
            }
            return new int[0];
        });
        return found.length == 0 ? null : found;
    }

    @Override public boolean armed(int x, int z) {
        placed(x, z);   // finds sentries
        return armed.contains(BlockPos.asLong(x, 0, z));
    }

    @Override public boolean busy(int x, int z) {
        for (int[] b : works) if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) return true;
        return busy.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> Campus.spotTaken(lv, x, z, x, z) != null);
    }
}
