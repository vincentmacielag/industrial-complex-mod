/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Oil deposits: pure functions of the world seed (no chunk scans, no saved state), plus dev-forced ones saved in {@link OilData}. */
public final class OilField {
    private OilField() {}

    public record Deposit(int x, int z, int r, double peak) {
        public double richAt(double px, double pz) {
            double d = Math.hypot(px - x, pz - z) / r;
            return d >= 1 ? 0 : peak * (1 - d * d);
        }
    }
    public static final int CELL = 160;
    private static final Map<Long, Deposit> CACHE = new ConcurrentHashMap<>();
    private static final Deposit NONE = new Deposit(0, 0, 1, 0);

    public static void clearCache() { CACHE.clear(); }

    static long mix(long a) { a ^= a >>> 33; a *= 0xff51afd7ed558ccdL; a ^= a >>> 33; a *= 0xc4ceb9fe1a85ec53L; a ^= a >>> 33; return a; }
    static double unit(long h) { return (h >>> 11) / (double) (1L << 53); }

    static double biomeFactor(ServerLevel lv, int x, int z) {
        try {
            var cs = lv.getChunkSource();
            Holder<Biome> b = cs.getGenerator().getBiomeSource().getNoiseBiome(x >> 2, 16, z >> 2, cs.randomState().sampler());
            if (b.is(Biomes.DESERT) || b.is(BiomeTags.IS_BADLANDS)) return 2.4;
            if (b.is(Biomes.PLAINS) || b.is(Biomes.SAVANNA) || b.is(Biomes.SUNFLOWER_PLAINS) || b.is(Biomes.SAVANNA_PLATEAU)) return 1.5;
            if (b.is(BiomeTags.IS_BEACH)) return 1.4;
            if (b.is(Biomes.DEEP_OCEAN) || b.is(Biomes.DEEP_COLD_OCEAN) || b.is(Biomes.DEEP_FROZEN_OCEAN) || b.is(Biomes.DEEP_LUKEWARM_OCEAN)) return 0.0;
            if (b.is(BiomeTags.IS_OCEAN)) return 1.3;          // shallow seas
            if (b.is(Biomes.SWAMP) || b.is(Biomes.MANGROVE_SWAMP)) return 1.1;
            if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA)) return 0.7;
            if (b.is(BiomeTags.IS_JUNGLE)) return 0.6;
            if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(Biomes.SNOWY_PLAINS) || b.is(Biomes.ICE_SPIKES)) return 0.25;
            return 0.9;
        } catch (Exception e) { return 1.0; }
    }

    private static Deposit cell(ServerLevel lv, int cx, int cz) {
        long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
        Deposit d = CACHE.get(key);
        if (d != null) return d;
        long h = mix(lv.getSeed() * 31 + mix(cx * 341873128712L + cz * 132897987541L + 0x0111L));
        int x = cx * CELL + 20 + (int) (unit(h) * (CELL - 40));
        int z = cz * CELL + 20 + (int) (unit(mix(h + 1)) * (CELL - 40));
        double bf = biomeFactor(lv, x, z);
        double chance = Math.min(0.85, 0.30 * bf);
        if (unit(mix(h + 2)) < chance) {
            int r = 18 + (int) (unit(mix(h + 3)) * 24);
            double peak = Math.min(1.0, (0.45 + unit(mix(h + 4)) * 0.55) * (0.75 + 0.25 * Math.min(1.5, bf)));
            d = new Deposit(x, z, r, peak);
        } else d = NONE;
        CACHE.put(key, d);
        return d;
    }

    /** All natural deposits whose cell is within one ring of (x,z), plus forced dev ones. */
    public static List<Deposit> near(ServerLevel lv, int x, int z, int cells) {
        List<Deposit> out = new ArrayList<>();
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        for (int dx = -cells; dx <= cells; dx++) for (int dz = -cells; dz <= cells; dz++) {
            Deposit d = cell(lv, cx + dx, cz + dz);
            if (d != NONE) out.add(d);
        }
        for (Deposit d : OilData.get(lv.getServer()).forced) out.add(d);
        return out;
    }

    public static double richnessAt(Level level, int x, int z) {
        if (!(level instanceof ServerLevel lv)) return 0;
        double best = 0;
        for (Deposit d : near(lv, x, z, 1)) best = Math.max(best, d.richAt(x, z));
        best = Math.max(best, net.indcomplex.oil.site.OilLand.richness(lv, x, z));
        return best;
    }

    public static String label(double r) { return r >= 0.55 ? "rich" : r >= 0.2 ? "fair" : "none"; }

    /** Nearest deposit with a usable core (peak >= 0.25) within maxDist, or null. */
    public static Deposit nearest(ServerLevel lv, BlockPos from, int maxDist) {
        Deposit best = null; double bd = Double.MAX_VALUE;
        int cells = maxDist / CELL + 1;
        for (Deposit d : near(lv, from.getX(), from.getZ(), cells)) {
            if (d.peak() < 0.25) continue;
            double dist = Math.hypot(d.x() - from.getX(), d.z() - from.getZ());
            if (dist < bd && dist <= maxDist) { bd = dist; best = d; }
        }
        return best;
    }
}
