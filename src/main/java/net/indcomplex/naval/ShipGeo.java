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
            int n = (int) Math.ceil(halfLen) * 2 + 4;
            List<List<float[]>> l = new ArrayList<>();
            for (int i = 0; i < n; i++) l.add(new ArrayList<>());
            for (float[] b : all) for (int i = cutAt(b[2] - 0.5, n); i <= cutAt(b[5] + 0.5, n); i++) l.get(i).add(b);
            cuts = l.stream().map(x -> x.toArray(new float[0][])).toArray(float[][][]::new);
            cutOf = all;
        }
        return cuts[cutAt(lz, cuts.length)];
    }
    private int cutAt(double z, int n) { return Math.max(0, Math.min(n - 1, (int) Math.floor(z + halfLen) + 1)); }

    // ---------------------------------------------------------------- DCS civilian ships (true 1:1 metres + walkable Inside rooms)
    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float smooth(float a, float b, float x) { float t = clamp01((x - a) / (b - a)); return t * t * (3 - 2 * t); }
    private static float lerp(float t, float a, float b) { return a + (b - a) * t; }
    private static F plan(float hb, float zb, float h2, float p, float e, float tip, float zs, float aft) {
        return z -> {
            if (z > zb) return Math.max(tip, hb * (float) Math.pow(Math.max(0.0, 1.0 - Math.pow(clamp01((z - zb) / (h2 - zb)), p)), e));
            if (z < zs) return hb * lerp((float) Math.pow(clamp01((zs - z) / (zs + h2)), 1.5), 1f, aft);
            return hb;
        };
    }

    public static ShipGeo npc(int shipId, boolean looted) {
        ShipGeo g = new ShipGeo();
        g.halfLen = 50.0f;
        g.half = plan(8.0f, 24.0f, 50.0f, 2.1f, 0.58f, 0.18f, -38.0f, 0.85f);
        g.top = z -> 6.3f + 2.0f * smooth(33.0f, 44.0f, z);
        g.hull(-50.0f, 50.0f, 8f, 0.985f);
        float deck = 6.3f;
        // 5 cargo hatch coamings
        for (float[] h : new float[][]{{-27.2f, -14.4f}, {-13.4f, -0.6f}, {0.4f, 13.2f}, {14.2f, 27.0f}, {28.0f, 34.6f}})
            g.block(5.6f, deck, h[0], 7.50f, h[1]);
        // 9x4 20ft ISO container stacks: exact match with ContainerShipModel
        float[] slotZ = {-24.0f, -17.7f, -10.2f, -3.9f, 3.6f, 9.9f, 17.4f, 23.7f, 31.3f};
        float[] colX = {-4.2f, -1.4f, 1.4f, 4.2f};
        int seed = shipId * 31 + 7;
        float load = looted ? 0.55f : 1f;
        for (int slot = 0; slot < slotZ.length; slot++) for (int col = 0; col < colX.length; col++) {
            int hsh = (seed + slot * 13 + col * 7) * 2654435761L > 0 ? (seed + slot * 13 + col * 7) : -(seed + slot * 13 + col * 7);
            int hgt = 2 + (Math.abs(hsh * 2654435) >> 4) % 3;
            if (slot == 0 || slot == slotZ.length - 1) hgt = Math.min(hgt, 3);
            hgt = Math.max(1, Math.round(hgt * load));
            float y1 = 7.50f + hgt * 2.61f;
            g.blockAt(colX[col], 1.22f, 7.50f, slotZ[slot] - 3.05f, y1, slotZ[slot] + 3.05f);
        }
        // 5-tier stern accommodation superstructure + panoramic bridge wings (20 rooms cut out by InsideSolids)
        g.block(6.6f, deck, -45.5f, deck + 2.8f, -29.5f);
        g.block(6.2f, deck + 2.8f, -44.8f, deck + 5.6f, -30.5f);
        g.block(5.8f, deck + 5.6f, -44.2f, deck + 8.4f, -31.5f);
        g.block(5.4f, deck + 8.4f, -43.6f, deck + 11.2f, -32.2f);
        g.block(8.85f, deck + 11.2f, -37.2f, deck + 14.2f, -32.25f);
        g.block(6.4f, deck + 11.2f, -40.5f, deck + 14.2f, -37.2f);
        g.ladderZ = new float[]{-26.5f, 27.5f};
        g.gangZ = -26.5f;
        return net.indcomplex.naval.inside.InsideSolids.applyToShell("ship_box", g);
    }
    /** deck height for the gangway of the NPC container ship */
    public static final float NPC_DECK = 6.3f;

    // ---------------------------------------------------------------- cargo freighter (player, 50m x 14m)
    public static ShipGeo freighter(int stacks) {
        ShipGeo g = new ShipGeo();
        g.halfLen = 25.0f;
        g.half = plan(7.0f, 11.5f, 25.0f, 2.0f, 0.58f, 0.16f, -18.5f, 0.84f);
        g.top = z -> 6.3f + 1.65f * smooth(16.2f, 22.8f, z);
        g.hull(-25.0f, 25.0f, 6f, 0.985f);
        float deck = 6.3f;
        for (float[] h : new float[][]{{-9.2f, 1.8f}, {4.6f, 15.6f}}) g.block(5.05f, deck, h[0], 7.54f, h[1]);
        float[][] pos = {{-2.0f, -3.7f}, {2.0f, -3.7f}, {-2.0f, 10.1f}, {2.0f, 10.1f}};
        for (int i = 0; i < stacks && i < pos.length; i++)
            g.blockAt(pos[i][0], 1.22f, 7.54f, pos[i][1] - 3.05f, 7.54f + 3 * 2.61f, pos[i][1] + 3.05f);
        // 3-tier stern accommodation + panoramic bridge wings (12 rooms cut out by InsideSolids)
        g.block(5.5f, deck, -23.0f, deck + 2.8f, -10.5f);
        g.block(5.1f, deck + 2.8f, -22.2f, deck + 5.6f, -11.5f);
        g.block(7.55f, deck + 5.6f, -15.8f, deck + 8.5f, -11.55f);
        g.block(5.0f, deck + 5.6f, -18.8f, deck + 8.5f, -15.8f);
        g.ladderZ = new float[]{-9.8f, 3.2f};
        g.gangZ = -9.8f;
        return net.indcomplex.naval.inside.InsideSolids.applyToShell("ship_freighter", g);
    }

    // ---------------------------------------------------------------- Coast Guard fast patrol cutter (17.5m x 5.2m)
    private static ShipGeo PATROL_CACHE;
    public static synchronized ShipGeo patrol() {
        if (PATROL_CACHE != null) return PATROL_CACHE;
        ShipGeo g = new ShipGeo();
        g.halfLen = 8.75f;
        g.half = plan(2.60f, 1.6f, 8.75f, 2.05f, 0.56f, 0.14f, -7.2f, 0.90f);
        g.top = z -> 2.15f + 0.72f * smooth(3.4f, 8.75f, z);
        g.hull(-8.75f, 8.75f, 4f, 0.985f);
        g.block(1.82f, 2.15f, -4.60f, 4.92f, 1.10f);
        g.block(0.68f, 2.40f, 4.92f, 3.56f, 6.28f);
        g.ladderZ = new float[]{-6.2f};
        g.gangZ = -6.2f;
        PATROL_CACHE = net.indcomplex.naval.inside.InsideSolids.applyToShell("ship_patrol", g);
        return PATROL_CACHE;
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
