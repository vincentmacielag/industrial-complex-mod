/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.stream.Stream;

public final class NationsBiomeSource extends BiomeSource {
    public static final MapCodec<NationsBiomeSource> CODEC = Biome.CODEC.listOf().fieldOf("biomes").xmap(NationsBiomeSource::new, s -> s.biomes);
    private final List<Holder<Biome>> biomes;
    private byte[] raster;

    public NationsBiomeSource(List<Holder<Biome>> biomes) { this.biomes = biomes; }

    @Override protected MapCodec<? extends BiomeSource> codec() { return CODEC; }
    @Override protected Stream<Holder<Biome>> collectPossibleBiomes() { return biomes.stream(); }

    @Override public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {
        if (raster == null) raster = NationMapData.biomeRaster();
        int x = qx * 4 + 2, z = qz * 4 + 2;
        int i = Math.max(0, Math.min(NationMap.N - 1, (x - NationMap.ORG) / NationMap.CELL)), j = Math.max(0, Math.min(NationMap.N - 1, (z - NationMap.ORG) / NationMap.CELL));
        if (x < NationMap.ORG) i = 0; if (z < NationMap.ORG) j = 0;
        int v = raster[j * NationMap.N + i] & 0xFF;
        return biomes.get(Math.min(v, biomes.size() - 1));
    }
}
