/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.scene;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Sky that turns black with altitude, a curved planet under it and the ground around the pad. Near the pad the real
 * blocks are read when the client has them; far from home (chunks not loaded) a plain field with concrete aprons is drawn.
 */
final class EarthScene implements Scenes.Scene {
    /** Drawn radius of the planet. Much smaller than the real one so the curve shows like on a wide webcast lens. */
    static final double RADIUS = 2000;
    private static final int STEP = 3, CELLS = 64;                  // real ground: 192 x 192 blocks
    private static final int FAR_STEP = 24, FAR = 432;

    private final int[] top = new int[CELLS * CELLS], colour = new int[CELLS * CELLS];
    private BlockPos cacheMount, cachePad;
    private ClientLevel cacheLevel;
    private long cachedAt;
    private double bend;            // how much of the planet's curve the patch round the pad follows, 0..1
    private int alpha = 255;        // of that patch

    /** 0 up to 10 km, 1 from 40 km: how far the patch round the pad has given way to the planet under it. */
    static double away(double altM) { return smooth((altM - 10_000) / 30_000); }
    private static double smooth(double k) { k = Math.max(0, Math.min(1, k)); return k * k * (3 - 2 * k); }

    @Override public void backdrop(Scenes.Frame f) {
        double dip = Math.acos(RADIUS / (RADIUS + f.height()));
        double high = Math.max(0, Math.min(1, f.altM() / 60_000.0));
        float light = 0.12f + 0.88f * f.day();
        int horizon = Draw.shade(Draw.mix(0xBCD6F0, 0x4C86D8, high), light);
        int zenith = Draw.shade(Draw.mix(0x4F8EE8, 0x000004, high), light);
        double band = 0.75 + (0.09 - 0.75) * high;                  // how far up the air glows

        BufferBuilder b = Draw.begin();
        int rows = 30, cols = 48;
        for (int i = 0; i < rows; i++) {
            double e0 = skyRow(i, rows, dip), e1 = skyRow(i + 1, rows, dip);
            int c0 = sky(e0, dip, band, horizon, zenith), c1 = sky(e1, dip, band, horizon, zenith);
            for (int j = 0; j < cols; j++) {
                double a0 = j * 2 * Math.PI / cols, a1 = (j + 1) * 2 * Math.PI / cols;
                dome(b, a0, e0, c0); dome(b, a1, e0, c0); dome(b, a1, e1, c1); dome(b, a0, e1, c1);
            }
        }
        double stars = Math.max(high * 1.4 - 0.4, 0.8 - f.day() * 1.6);
        if (stars > 0) {
            int c = Draw.shade(0xFFFFFF, Math.min(1, stars));
            for (int i = 0; i < 260; i++) {
                double az = Draw.noise(i * 7.31, 1.5) * 40, el = Math.asin(Draw.noise(i * 3.17, 9.5) * 2 - 1);
                if (el < -dip + 0.1) continue;
                double s = (i % 9 == 0 ? 0.0022 : 0.0012);
                dome(b, az - s, el - s, c); dome(b, az + s, el - s, c); dome(b, az + s, el + s, c); dome(b, az - s, el + s, c);
            }
        }
        Draw.end(b);
        planet(f, dip, horizon, light);
    }

    private static double skyRow(int i, int rows, double dip) {
        double k = i / (double) rows;
        return -dip - 0.05 + (Math.PI / 2 + dip + 0.05) * k * k;    // fine steps near the horizon
    }
    private static int sky(double elev, double dip, double band, int horizon, int zenith) {
        double k = Math.max(0, (elev + dip) / band);
        return Draw.mix(horizon, zenith, Math.pow(Math.min(1, k), 0.65));
    }
    private static void dome(BufferBuilder b, double az, double el, int colour) {
        double r = 3000;
        Draw.v(b, Math.cos(az) * Math.cos(el) * r, Math.sin(el) * r, Math.sin(az) * Math.cos(el) * r, colour);
    }

    private void planet(Scenes.Frame f, double dip, int haze, float light) {
        BufferBuilder b = Draw.begin();
        int rings = 40, cols = 96;
        double h = f.height();
        double[] ring = new double[cols + 1], drop = new double[cols + 1];
        int[] last = new int[cols + 1];
        double px = f.flight().mountPos.getX(), pz = f.flight().mountPos.getZ();
        for (int i = 0; i <= rings; i++) {
            double k = i / (double) rings, th = dip * k * k * (1.6 - 0.6 * k * k);   // dip at k = 1
            double r = RADIUS * Math.sin(th), y = -h - RADIUS * (1 - Math.cos(th));
            int[] now = new int[cols + 1];
            for (int j = 0; j <= cols; j++) {
                double a = (j % cols) * 2 * Math.PI / cols;
                now[j] = ground(f.eyeX() + r * Math.cos(a) * (1 + h / 60), f.eyeZ() + r * Math.sin(a) * (1 + h / 60), px, pz, h, haze, light, Math.pow(k, 3));
            }
            if (i > 0) {
                for (int j = 0; j < cols; j++) {
                    double a0 = j * 2 * Math.PI / cols, a1 = (j + 1) * 2 * Math.PI / cols;
                    Draw.v(b, ring[0] * Math.cos(a0), drop[0], ring[0] * Math.sin(a0), last[j]);
                    Draw.v(b, r * Math.cos(a0), y, r * Math.sin(a0), now[j]);
                    Draw.v(b, r * Math.cos(a1), y, r * Math.sin(a1), now[j + 1]);
                    Draw.v(b, ring[0] * Math.cos(a1), drop[0], ring[0] * Math.sin(a1), last[j + 1]);
                }
            }
            ring[0] = r; drop[0] = y; last = now;
        }
        Draw.end(b);
    }

    /** Colour of the planet at a spot: land around the pad, then continents, sea and (seen from high up) clouds. */
    private static int ground(double x, double z, double px, double pz, double height, int haze, float light, double far) {
        double near = Math.hypot(x - px, z - pz);
        double land = Draw.noise(x / 900, z / 900) * 0.7 + Draw.noise(x / 230, z / 230) * 0.3;
        int c;
        if (near > 700 && land < 0.42) c = Draw.mix(0x123E6E, 0x2766A0, land * 2);
        else c = Draw.mix(0x4A6B33, 0x8C8657, (Draw.noise(x / 140, z / 140) - 0.3) * 1.6);
        c = Draw.shade(c, 0.9 + 0.2 * Draw.noise(x / 37, z / 37));
        if (height > 25) {
            double cloud = Draw.noise(x / 420 + 11, z / 300 + 5) * 0.7 + Draw.noise(x / 130, z / 110) * 0.3;
            c = Draw.mix(c, 0xF0F4F8, (cloud - 0.58) * 4 * Math.min(1, (height - 25) / 60));
        }
        return Draw.mix(Draw.shade(c, light), haze, far * 0.9);
    }

    // ground around the pad

    @Override public void terrain(Scenes.Frame f) {
        BlockPos mount = f.flight().mountPos, pad = f.flight().padPos;
        read(mount, pad, (int) Math.floor(f.baseY()));
        float light = 0.2f + 0.8f * f.day();
        double drop = f.eyeY() - f.baseY() - f.height();            // move the ground to where it should look from this height
        int cx = (mount.getX() + pad.getX()) / 2, cz = (mount.getZ() + pad.getZ()) / 2;
        int x0 = cx - CELLS * STEP / 2, z0 = cz - CELLS * STEP / 2;
        bend = smooth((f.altM() - 2_000) / 8_000);                  // or its far edge would stand above the planet's horizon
        // never 0: an unseen patch still has to hide the site pieces, which stand at their true spot far below it
        alpha = Math.max(1, (int) Math.round(255 * (1 - away(f.altM()))));
        BufferBuilder b = Draw.begin();
        for (int i = 0; i < CELLS; i++) for (int j = 0; j < CELLS; j++) {
            int k = i * CELLS + j;
            double ax = x0 + i * STEP - f.eyeX(), az = z0 + j * STEP - f.eyeZ(), y = top[k] + drop - f.eyeY();
            int c = Draw.shade(colour[k], light);
            quad(b, ax, y, az, ax + STEP, az + STEP, c);
            // walls down to the lower neighbours
            if (i + 1 < CELLS && top[k + CELLS] != top[k]) wall(b, ax + STEP, az, ax + STEP, az + STEP, y, top[k + CELLS] + drop - f.eyeY(), Draw.shade(c, 0.65));
            if (j + 1 < CELLS && top[k + 1] != top[k]) wall(b, ax, az + STEP, ax + STEP, az + STEP, y, top[k + 1] + drop - f.eyeY(), Draw.shade(c, 0.8));
        }
        int half = CELLS * STEP / 2;
        double base = f.baseY() + drop - f.eyeY() - 0.05;
        for (int x = -FAR; x < FAR; x += FAR_STEP) for (int z = -FAR; z < FAR; z += FAR_STEP) {
            if (x >= -half && x < half && z >= -half && z < half) continue;
            double d = Math.hypot(x, z);
            if (d > FAR) continue;
            int c = Draw.shade(Draw.mix(0x55783A, 0x857F52, Draw.noise((cx + x) / 90.0, (cz + z) / 90.0)), light);
            double ax = cx + x - f.eyeX(), az = cz + z - f.eyeZ();
            quad(b, ax, base, az, ax + FAR_STEP, az + FAR_STEP, c);
        }
        Draw.end(b);
    }

    private void quad(BufferBuilder b, double x0, double y, double z0, double x1, double z1, int c) {
        ground(b, x0, y, z0, c); ground(b, x0, y, z1, c); ground(b, x1, y, z1, c); ground(b, x1, y, z0, c);
    }
    private void wall(BufferBuilder b, double x0, double z0, double x1, double z1, double y0, double y1, int c) {
        ground(b, x0, y0, z0, c); ground(b, x0, y1, z0, c); ground(b, x1, y1, z1, c); ground(b, x1, y0, z1, c);
    }
    /** One corner of the patch, camera-relative: bent down with the planet and faded with height. */
    private void ground(BufferBuilder b, double x, double y, double z, int c) {
        Draw.v(b, x, y - bend * (x * x + z * z) / (2 * RADIUS), z, c & 0xFFFFFF | alpha << 24);
    }

    private void read(BlockPos mount, BlockPos pad, int base) {
        ClientLevel lv = Minecraft.getInstance().level;
        long now = System.currentTimeMillis();
        if (mount.equals(cacheMount) && pad.equals(cachePad) && lv == cacheLevel && now - cachedAt < 4000) return;
        cacheMount = mount; cachePad = pad; cacheLevel = lv; cachedAt = now;
        boolean home = lv != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        int cx = (mount.getX() + pad.getX()) / 2, cz = (mount.getZ() + pad.getZ()) / 2;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < CELLS; i++) for (int j = 0; j < CELLS; j++) {
            int k = i * CELLS + j, x = cx - CELLS * STEP / 2 + i * STEP + 1, z = cz - CELLS * STEP / 2 + j * STEP + 1;
            boolean got = false;
            if (home && lv.getChunkSource().hasChunk(x >> 4, z >> 4)) {
                int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                // the pieces are drawn as models by their own layer, so the ground goes under them
                while (net.indcomplex.client.space.SpaceClient.PIECES.containsKey(p.set(x, y - 1, z))) y--;
                if (y > lv.getMinBuildHeight()) {
                    BlockState s = lv.getBlockState(p.set(x, y - 1, z));
                    int c = s.getMapColor(lv, p).col;
                    top[k] = y;
                    colour[k] = Draw.shade(c == 0 ? 0x9AA0A6 : c, 0.92 + 0.14 * Draw.noise(x * 0.7, z * 0.7));
                    got = true;
                }
            }
            if (!got) {
                top[k] = base;
                boolean apron = Math.max(Math.abs(x - mount.getX()), Math.abs(z - mount.getZ())) <= 9
                        || Math.max(Math.abs(x - pad.getX()), Math.abs(z - pad.getZ())) <= 7;
                colour[k] = apron ? Draw.shade(0x8E9196, 0.94 + 0.12 * Draw.noise(x * 0.5, z * 0.5))
                        : Draw.mix(0x55783A, 0x857F52, Draw.noise(x / 40.0, z / 40.0));
            }
        }
    }
}
