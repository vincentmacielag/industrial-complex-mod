/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.moon.terrain;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Grey plains and craters, flat round the landing site. The same everywhere for every world: no seed, no ores, no caves. */
public final class MoonChunkGenerator extends ChunkGenerator {
    public static final MapCodec<MoonChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i ->
            i.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource)).apply(i, MoonChunkGenerator::new));

    public MoonChunkGenerator(BiomeSource source) { super(source); }

    private static double rnd(int x, int z, int salt) {
        long h = x * 341873128712L + z * 132897987541L + salt * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    private static double smooth(double k) { k = Math.max(0, Math.min(1, k)); return k * k * (3 - 2 * k); }

    private static double noise(int x, int z, int cell, int salt) {
        int cx = Math.floorDiv(x, cell), cz = Math.floorDiv(z, cell);
        double fx = smooth((x - cx * cell) / (double) cell), fz = smooth((z - cz * cell) / (double) cell);
        double a = rnd(cx, cz, salt) * (1 - fx) + rnd(cx + 1, cz, salt) * fx;
        double b = rnd(cx, cz + 1, salt) * (1 - fx) + rnd(cx + 1, cz + 1, salt) * fx;
        return a * (1 - fz) + b * fz;
    }

    /** Height of the top block. */
    public static int height(int x, int z) {
        double h = (noise(x, z, 64, 1) - 0.5) * 10 + (noise(x, z, 17, 2) - 0.5) * 3;
        int cx = Math.floorDiv(x, 96), cz = Math.floorDiv(z, 96);
        for (int i = cx - 1; i <= cx + 1; i++) for (int j = cz - 1; j <= cz + 1; j++) {
            if (rnd(i, j, 3) > 0.7) continue;
            double r = 8 + rnd(i, j, 4) * rnd(i, j, 4) * 34;
            double k = Math.hypot(x - (i + rnd(i, j, 5)) * 96, z - (j + rnd(i, j, 6)) * 96) / r;
            if (k < 1) h += -r * 0.28 * (1 - k * k) + r * 0.09 * k * k * k * k;
            else if (k < 1.8) h += r * 0.09 * (1 - smooth((k - 1) / 0.8));
        }
        double d = Math.hypot(x - MoonTravel.SITE.getX(), z - MoonTravel.SITE.getZ());
        h *= smooth((d - MoonTravel.FLAT) / 48);
        return MoonTravel.GROUND + (int) Math.round(h);
    }

    static boolean ice(int x, int z) {
        double dx = x - MoonTravel.SITE.getX(), dz = z - MoonTravel.SITE.getZ();
        return net.indcomplex.moon2.Moon2.on() && dx * dx + dz * dz > 40 * 40 && noise(x, z, 7, 11) > (net.indcomplex.space.science.MoonRegions.polar(x, z) ? 0.68 : 0.80);   // 040 moonmis: more of it in the cold north
    }
    // 040 moonmis: below: the dark plains, basalt instead of dust; the height stays as it was
    public static boolean maria(int x, int z) {
        double dx = x - MoonTravel.SITE.getX(), dz = z - MoonTravel.SITE.getZ();
        return dx * dx + dz * dz > 200 * 200 && noise(x, z, 420, 23) + (noise(x, z, 60, 73) - 0.5) * 0.12 > 0.6;
    }

    private static BlockState at(int y, int top) {
        if (y == 0) return Blocks.BEDROCK.defaultBlockState();
        if (y > top) return Blocks.AIR.defaultBlockState();
        return (y > top - 4 ? MoonTerrain.REGOLITH : MoonTerrain.ROCK).get().defaultBlockState();
    }

    @Override protected MapCodec<? extends ChunkGenerator> codec() { return CODEC; }

    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender b, RandomState r, StructureManager s, ChunkAccess chunk) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int top = height(chunk.getPos().getMinBlockX() + x, chunk.getPos().getMinBlockZ() + z);
            // 040 moonmis: below
            boolean dark = net.indcomplex.space.science.Science.on() && net.indcomplex.space.science.MoonRegions.maria(chunk.getPos().getMinBlockX() + x, chunk.getPos().getMinBlockZ() + z);
            for (int y = 0; y <= top; y++) {
                BlockState state = at(y, top);
                if (dark && y > 0 && y > top - 4) state = net.indcomplex.space.science.Science.BASALT.get().defaultBlockState();
                if (y == top && y > 0 && ice(chunk.getPos().getMinBlockX() + x, chunk.getPos().getMinBlockZ() + z)) state = net.indcomplex.moon2.Moon2.ICE.get().defaultBlockState();
                chunk.setBlockState(p.set(x, y, z), state, false);
                floor.update(x, y, z, state);
                surface.update(x, y, z, state);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override public int getBaseHeight(int x, int z, Heightmap.Types t, LevelHeightAccessor l, RandomState r) { return height(x, z) + 1; }

    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor l, RandomState r) {
        int top = height(x, z);
        BlockState[] col = new BlockState[top + 1];
        for (int y = 0; y <= top; y++) col[y] = at(y, top);
        return new NoiseColumn(0, col);
    }

    @Override public void applyCarvers(WorldGenRegion level, long seed, RandomState r, BiomeManager b, StructureManager s, ChunkAccess c, GenerationStep.Carving step) {}
    @Override public void buildSurface(WorldGenRegion level, StructureManager s, RandomState r, ChunkAccess c) {}
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess c, StructureManager s) {}
    @Override public void spawnOriginalMobs(WorldGenRegion level) {}
    @Override public int getGenDepth() { return 256; }
    @Override public int getSeaLevel() { return 0; }
    @Override public int getMinY() { return 0; }
    @Override public void addDebugScreenInfo(List<String> info, RandomState r, BlockPos p) {}
}
