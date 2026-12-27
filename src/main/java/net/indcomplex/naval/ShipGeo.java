/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import java.util.ArrayList;
import java.util.List;

/**
 * Walkable geometry of a real-size ship, in the ship's own frame (metres): x = left, y = up from the keel (the entity's y),
 * z = bow. Solid boxes are what players and mobs stand on or bump into; hit boxes are the coarse segments the PartEntities cover
 * (bullets and shells hit those and the damage goes to the ship). Built from the same numbers the pixel models use.
 */
public final class ShipGeo {
    public interface F { float at(float z); }

    /** Collision boxes: {x0,y0,z0,x1,y1,z1, flags}. flag 1 = hull rail. */
    public final List<float[]> solids = new ArrayList<>();
    public final List<float[]> hits = new ArrayList<>();
    public float halfLen, maxY, railTop;
    /** hull half-width and deck height (m) at a station */
    public F half, top;
    public float[] ladderZ = {};
    public float gangZ = 0f;
    public net.indcomplex.naval.inside.InsideSolids inside;
    private float[][] allCache;
    private final float[][][] gangCache = new float[3][][];

    public static final float RAIL_H = 0.9f, RAIL_T = 0.3f, STEP = 2.0f;

    // ---------------------------------------------------------------- building blocks
    void box(float x0, float y0, float z0, float x1, float y1, float z1) { solids.add(new float[]{x0, y0, z0, x1, y1, z1, 0}); if (y1 > maxY) maxY = y1; }
    /** solid + hit box, symmetric in x */
    void block(float hx, float y0, float z0, float y1, float z1) {
        box(-hx, y0, z0, hx, y1, z1);
        hits.add(new float[]{-hx, y0, z0, hx, y1, z1});
    }
    void blockAt(float cx, float hx, float y0, float z0, float y1, float z1) {
        box(cx - hx, y0, z0, cx + hx, y1, z1);
        hits.add(new float[]{cx - hx, y0, z0, cx + hx, y1, z1});
    }
    /** hull body slices (solid under the deck), rails along both sides, and coarse hit slices */
    void hull(float z0, float z1, float hitStep, float railFrac) {
        for (float z = z0; z < z1 - 1e-3f; z += STEP) {
            float z2 = Math.min(z + STEP, z1), zc = (z + z2) * 0.5f;
            float h = half.at(zc) * railFrac, t = Math.min(top.at(zc), top.at(z));
            box(-h, 0, z, h, t, z2);
            float tt = top.at(z2 > z ? zc : z);
            for (int s = -1; s <= 1; s += 2) {
                float[] r = s < 0 ? new float[]{-h, t, z, -h + RAIL_T, t + RAIL_H, z2, 1} : new float[]{h - RAIL_T, t, z, h, t + RAIL_H, z2, 1};
                solids.add(r);
            }
            if (t + RAIL_H > railTop) railTop = t + RAIL_H;
        }
        for (float z = z0; z < z1 - 1e-3f; z += hitStep) {
            float z2 = Math.min(z + hitStep, z1);
            float h = 0, t = 0;
            for (float q = z; q <= z2 + 1e-3f; q += 1f) { h = Math.max(h, half.at(Math.min(q, z2)) * railFrac); t = Math.max(t, top.at(Math.min(q, z2))); }
            hits.add(new float[]{-h, 0, z, h, t, z2});
        }
    }
    public float halfAt(float lz) { return half.at(Math.max(-halfLen, Math.min(halfLen, lz))) * 0.985f; }

    /** All collision boxes for a given gangway side (0 none, +1 left, -1 right). */
    public float[][] solidsFor(int gangSide, float gangTop, float quayTop) {
        int k = gangSide + 1;
        if (gangSide == 0) { if (allCache == null) allCache = solids.toArray(new float[0][]); return allCache; }
        if (gangCache[k] != null) return gangCache[k];
        List<float[]> out = new ArrayList<>();
        for (float[] b : solids) {
            boolean rail = b[6] == 1;
            if (rail && ((gangSide > 0 && b[3] > 0) || (gangSide < 0 && b[0] < 0)) && b[5] > gangZ - 1.5f && b[2] < gangZ + 1.5f) continue;
            out.add(b);
        }
        float h = halfAt(gangZ);
        // landing at deck height, then steps down to the quay
        float x = h - 0.4f, run = 0.45f;
        float y = gangTop;
        int n = Math.max(2, (int) Math.ceil((gangTop - quayTop) / 0.5f));
        float dy = (gangTop - quayTop) / n;
        for (int i = 0; i <= n; i++) {
            float x0 = x + i * run, x1 = x0 + run;
            float top = gangTop - i * dy;
            float a = gangSide > 0 ? x0 : -x1, b = gangSide > 0 ? x1 : -x0;
            out.add(new float[]{a, 0, gangZ - 1.2f, b, top, gangZ + 1.2f, 2});
        }
        gangCache[k] = out.toArray(new float[0][]);
        return gangCache[k];
    }
    public float gangStepRun() { return 0.45f; }

    /** Ladders on the houses: {x, z of the edge at the top, nx, nz (out of the wall), low deck, high deck, how far the foot stands out, 1 = the game draws it}. */
    public float[][] ladders = {};
    private float[][] cutOf;
    private float[][][] cuts;
    /** The boxes near this place along the ship; all of them for the smaller ships. */
    public float[][] near(float[][] all, double lz) {
        if (all.length < 400) return all;
        if (cutOf != all) {
            int n = (int) Math.ceil(halfLen / 2) * 2 + 2;
            List<List<float[]>> l = new ArrayList<>();
            for (int i = 0; i < n; i++) l.add(new ArrayList<>());
            for (float[] b : all) for (int i = cutAt(b[2] - 1, n); i <= cutAt(b[5] + 1, n); i++) l.get(i).add(b);
            cuts = l.stream().map(x -> x.toArray(new float[0][])).toArray(float[][][]::new);
            cutOf = all;
        }
        return cuts[cutAt(lz, cuts.length)];
    }
    private int cutAt(double z, int n) { return Math.max(0, Math.min(n - 1, (int) Math.floor((z + halfLen) / 2) + 1)); }

    // ---------------------------------------------------------------- Bluewater container ship (NPC)
    private static final float PX = 0.175f, PZ = 0.3125f;
    private static float smooth(float a, float b, float x) { float t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); }
    private static float npcHalfPx(float z) {
        if (z < -148) return lerp((z + 160f) / 12f, 38f, 46f);
        if (z <= 72) return 46f;
        float t = Math.min(1f, (z - 72) / 88f);
        return Math.max(1.2f, 46f * (float) Math.pow(1 - Math.pow(t, 1.8), 0.55));
    }
    private static float lerp(float t, float a, float b) { return a + (b - a) * t; }

    public static ShipGeo npc(int shipId, boolean looted) {
        ShipGeo g = new ShipGeo();
        g.halfLen = 160f * PZ;
        g.half = z -> npcHalfPx(z / PZ) * PX;
        g.top = z -> (36f + 8f * smooth(100f, 130f, z / PZ)) * PX;
        g.hull(-160f * PZ, 160f * PZ, 8f, 0.985f);
        float deck = 36f * PX;
        // container stacks: same hash as ContainerShipModel
        float[] bayZ = {-68f, -28f, 12f, 52f, 92f};
        float[] colX = {-28.5f, -9.5f, 9.5f, 28.5f};
        int seed = shipId * 31 + 7;
        float load = looted ? 0.55f : 1f;
        for (int bay = 0; bay < 5; bay++) for (int col = 0; col < 4; col++) {
            int hsh = (seed + bay * 13 + col * 7) * 2654435761L > 0 ? (seed + bay * 13 + col * 7) : -(seed + bay * 13 + col * 7);
            int hgt = 2 + (Math.abs(hsh * 2654435) >> 4) % 3;
            if (bay == 0) hgt = Math.min(hgt, 3);
            hgt = Math.max(1, Math.round(hgt * load));
            float y1 = deck + hgt * 13.9f * PX;
            g.blockAt(colX[col] * PX, 9f * PX, deck, (bayZ[bay] - 19f) * PZ, y1, (bayZ[bay] + 19f) * PZ);
        }
        // bridge block (three tiers) and stern deckhouse
        g.block(40 * PX, deck, -152 * PZ, deck + 18 * PX, -112 * PZ);
        g.block(36 * PX, deck + 18 * PX, -150 * PZ, deck + 36 * PX, -116 * PZ);
        g.block(32 * PX, deck + 36 * PX, -148 * PZ, deck + 52 * PX, -120 * PZ);
        g.ladderZ = new float[]{-20f, 22f};
        g.gangZ = 4f;
        return g;
    }
    /** deck height and quay edge helpers for the gangway of the NPC ship */
    public static final float NPC_DECK = 36f * PX;

    // ---------------------------------------------------------------- cargo freighter (player)
    private static final float FK = 3.5f / 16f;
    private static float frHalfPx(float z) {
        if (z < -96) return lerp((z + 112f) / 16f, 24f, 32f);
        if (z <= 58) return 32f;
        float t = Math.min(1f, (z - 58) / 54f);
        return Math.max(1.2f, 32f * (float) Math.pow(1 - Math.pow(t, 1.8), 0.55));
    }
    public static ShipGeo freighter(int stacks) {
        ShipGeo g = new ShipGeo();
        g.halfLen = 112f * FK;
        g.half = z -> frHalfPx(z / FK) * FK;
        g.top = z -> (28.8f + 9f * smooth(72f, 98f, z / FK)) * FK;
        g.hull(-112f * FK, 112f * FK, 6f, 0.985f);
        float deck = 28.8f * FK;
        for (float[] h : new float[][]{{-60, -8}, {2, 54}}) g.block(24 * FK, deck, h[0] * FK, deck + 4.5f * FK, h[1] * FK);
        float[][] pos = {{-11.5f, -34}, {11.5f, -34}, {-11.5f, 28}, {11.5f, 28}};
        for (int i = 0; i < stacks && i < 4; i++) g.blockAt(pos[i][0] * FK, 9f * FK, deck + 4.5f * FK, (pos[i][1] - 20) * FK, deck + 47f * FK, (pos[i][1] + 20) * FK);
        g.block(27 * FK, deck, -104 * FK, deck + 16 * FK, -64 * FK);
        g.block(23 * FK, deck + 16 * FK, -102 * FK, deck + 46 * FK, -70 * FK);
        g.ladderZ = new float[]{-9f, 9f};
        return g;
    }

    // ---------------------------------------------------------------- warships (all px figures are the WarshipModel ones)
    private static final java.util.Map<WarClass, ShipGeo> WAR = new java.util.EnumMap<>(WarClass.class);
    public static synchronized ShipGeo war(WarClass c) { if (c.fleet != null) return c.fleet.geo(0); return WAR.computeIfAbsent(c, ShipGeo::buildWar); }
    private static ShipGeo buildWar(WarClass c) {
        ShipGeo g = new ShipGeo();
        final float k = c.k, m = k / 16f;
        final float L = c.len / k * 16f, hb = c.half / k * 16f, D = c.deck / k * 16f;
        g.halfLen = c.len * 0.5f;
        g.half = z -> {
            float zp = z / m, zb = 0.2f * L, h = L * 0.5f, r;
            if (zp > zb) { float t = Math.min(1f, (zp - zb) / (h - zb)); r = Math.max(1.2f, hb * (float) Math.pow(1 - Math.pow(t, 2.2), 0.6)); }
            else if (zp < -0.36f * L) { float t = Math.min(1f, (-0.36f * L - zp) / (0.14f * L)); r = hb * (1f - 0.1f * t); }
            else r = hb;
            return r * m;
        };
        g.top = z -> {
            float zp = z / m, zs = 0.22f * L;
            return (zp > zs ? D + 14f * ((zp - zs) / (L * 0.5f - zs)) * ((zp - zs) / (L * 0.5f - zs)) : D) * m;
        };
        g.hull(-c.len * 0.5f, c.len * 0.5f, Math.max(4f, c.len / 10f), 0.985f);
        float d = D;
        switch (c) {
            case PATROL -> g.house(m, 11, d, d + 13, -34, -6);
            case CORVETTE -> { g.house(m, 24, d, d + 22, -34, 26); g.house(m, 19, d + 22, d + 37, -22, 22); g.house(m, 18, d, d + 22, -76, -40); }
            case FRIGATE -> { g.house(m, 30, d, d + 28, 34, 100); g.house(m, 24, d + 28, d + 46, 50, 96); g.house(m, 30, d, d + 40, -70, 28); }
            case DESTROYER -> {
                g.house(m, 36, d, d + 30, 24, 120); g.house(m, 30, d + 30, d + 54, 40, 116);
                g.house(m, 24, d, 72, 160, 206); g.house(m, 32, d, d + 14, -62, 0); g.house(m, 30, d, 53, -112, -66);
            }
            default -> { g.house(m, 16, d, d + 18, -52, -4); g.house(m, 6, d, d + 8, 66, 76); }
        }
        for (WarClass.Mount mt : c.mounts) {
            if (mt.type() == WarClass.MG) continue;
            float hx = mt.type() == WarClass.GUN ? 1.5f : 1.8f;
            g.blockAt(mt.x(), hx, c.deck, mt.z() - hx, Math.max(c.deck + 0.9f, mt.y()), mt.z() + hx);
        }
        ShipMissiles.solids(g, c);
        g.ladderZ = new float[]{-0.12f * c.len, 0.12f * c.len};
        return g;
    }
    void house(float m, float hxPx, float y0Px, float y1Px, float z0Px, float z1Px) { block(hxPx * m, y0Px * m, z0Px * m, y1Px * m, z1Px * m); }

    /** nearest distance from a local point to the ship's footprint (0 if inside) */
    public float distToFootprint(double lx, double lz) {
        double dz = Math.max(0, Math.abs(lz) - halfLen);
        double h = half.at((float) Math.max(-halfLen, Math.min(halfLen, lz)));
        double dx = Math.max(0, Math.abs(lx) - h);
        return (float) Math.hypot(dx, dz);
    }
}
