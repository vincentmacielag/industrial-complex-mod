/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.indcomplex.IndComplex;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Dev only: /indcseed <count> [start] scores world seeds for the spawn area (dry, level land where the town, the casino road, the
 *  station and the Industrial Park go) without generating any world. Results go to the log, best first. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class SeedScan {
    private SeedScan() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcseed").requires(s -> s.hasPermission(4))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 5000)).executes(c -> go(c.getSource().getLevel(), IntegerArgumentType.getInteger(c, "count"), 20261221L, c.getSource()))
                        .then(Commands.argument("start", LongArgumentType.longArg()).executes(c -> go(c.getSource().getLevel(), IntegerArgumentType.getInteger(c, "count"), LongArgumentType.getLong(c, "start"), c.getSource())))));
    }

    // regions relative to the town centre: {x1, z1, x2, z2, weight}
    static final int[][] REGIONS = {{-58, -54, 57, 53, 4}, {-267, -46, -155, 46, 2}, {-155, -36, -58, 36, 3}, {-100, 54, 100, 112, 3}, {59, -74, 381, 72, 2}, {-420, -330, 500, 330, 1}};
    static final String[] NAMES = {"town", "casino", "west road", "station", "park", "around"};

    private static int go(ServerLevel lv, int count, long start, net.minecraft.commands.CommandSourceStack src) {
        if (!(lv.getServer().overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen)) return 0;
        ServerLevel ow = lv.getServer().overworld();
        var noises = ow.registryAccess().lookupOrThrow(Registries.NOISE);
        var settings = gen.generatorSettings().value();
        int sea = gen.getSeaLevel();
        Thread t = new Thread(() -> {
            Random r = new Random(start); List<double[]> res = new ArrayList<>(); List<Long> seeds = new ArrayList<>();
            long t0 = System.currentTimeMillis();
            for (int n = 0; n < count; n++) {
                long seed = r.nextLong();
                try {
                    RandomState rs = RandomState.create(settings, noises, seed);
                    BlockPos sp = rs.sampler().findSpawnPosition();
                    // vanilla walks a spiral of chunks from there to the first one with land
                    int cx = sp.getX() >> 4, cz = sp.getZ() >> 4, tx = Integer.MIN_VALUE, tz = 0, ty = 0;
                    int k1 = 0, j = 0, k = 0, l = -1;
                    for (int i = 0; i < 121; i++) {
                        if (k1 >= -5 && k1 <= 5 && j >= -5 && j <= 5) {
                            int x = (cx + k1 << 4) + 8, z = (cz + j << 4) + 8, h = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ow, rs);
                            if (h >= sea) { tx = x; tz = z; ty = h; break; }
                        }
                        if (k1 == j || k1 < 0 && k1 == -j || k1 > 0 && k1 == 1 - j) { int o = k; k = -l; l = o; }
                        k1 += k; j += l;
                    }
                    if (tx == Integer.MIN_VALUE) continue;
                    double[] row = new double[REGIONS.length + 4]; double score = 0, wsum = 0;
                    for (int g = 0; g < REGIONS.length; g++) {
                        int[] q = REGIONS[g]; int step = g == 5 ? 60 : g == 4 ? 28 : 16, dry = 0, level = 0, all = 0;
                        for (int x = q[0]; x <= q[2]; x += step) for (int z = q[1]; z <= q[3]; z += step) {
                            int h = gen.getBaseHeight(tx + x, tz + z, Heightmap.Types.OCEAN_FLOOR_WG, ow, rs);
                            all++; if (h >= sea) { dry++; if (Math.abs(h - ty) <= (g == 5 ? 30 : 7)) level++; }
                        }
                        row[g] = dry / (double) all;
                        score += q[4] * (0.6 * dry + 0.4 * level) / all; wsum += q[4];
                    }
                    row[REGIONS.length] = 100 * score / wsum; row[REGIONS.length + 1] = tx; row[REGIONS.length + 2] = ty; row[REGIONS.length + 3] = tz;
                    res.add(row); seeds.add(seed);
                } catch (Throwable ex) { IndComplex.LOG.warn("[seedscan] seed {} failed: {}", seed, ex.toString()); }
            }
            Integer[] order = new Integer[res.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> Double.compare(res.get(b)[REGIONS.length], res.get(a)[REGIONS.length]));
            for (int i = 0; i < Math.min(15, order.length); i++) {
                double[] w = res.get(order[i]); StringBuilder sb = new StringBuilder();
                for (int g = 0; g < REGIONS.length; g++) sb.append(' ').append(NAMES[g]).append(' ').append(Math.round(w[g] * 100)).append('%');
                IndComplex.LOG.info("[seedscan] #{} seed {} score {} centre {} {} {} dry:{}", i + 1, seeds.get(order[i]), Math.round(w[REGIONS.length] * 10) / 10.0, (int) w[REGIONS.length + 1], (int) w[REGIONS.length + 2], (int) w[REGIONS.length + 3], sb);
            }
            IndComplex.LOG.info("[seedscan] done: {} seeds in {} s", res.size(), (System.currentTimeMillis() - t0) / 1000);
        }, "indc-seedscan");
        t.setDaemon(true); t.start();
        src.sendSuccess(() -> Component.literal("Scanning " + count + " seeds; results go to the log."), false);
        return 1;
    }
}
