/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.cargo.show;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.AirMesh;
import net.minecraft.util.Mth;

/**
 * The two cargo planes in pixels, nose to +z, wheels on y = 0, with what loads them (meshes: tools/mesh/cargo_planes.py).
 * The box drawings at the end are used when the meshes are switched off.
 */
final class ShowPlanes {
    private ShowPlanes() {}
    private static final int WHITE = 0xFFE8EAEC, GREY = 0xFFB4BAC0, ARMY = 0xFF8C949A, BLACK = 0xFF1C1E22, WIN = 0xFF35505E, YELLOW = 0xFFE0B030;

    /** Blocks per 16 pixels: 22 blocks long with 24 of span, and 44 long with 38 of span. */
    static final float PROP = 2.5f, JET = 3.5f;

    /**
     * time in ticks; gear 1 = down; rolled = blocks on the wheels; open 0..1 = cargo door; cargo = -1 none, 0..1 = the piece of freight
     * on its way from outside into the hold; tug = the push-back tractor is hooked on.
     */
    record Look(boolean jet, int colour, float time, float gear, float flap, float power, float rolled, float open, float cargo, boolean tug) {}

    static void draw(RenderCtx r, Look k) {
        Mesh m = MeshDraw.pick(k.jet ? "air_cargo_jet" : "air_cargo_prop"), g = MeshDraw.pick("air_cargo_gear");
        if (m == null || g == null) {
            r.push().scale(k.jet ? 1.5f / JET : 1.4f / PROP);
            if (k.jet) oldJet(r, k.colour); else oldProp(r, k.colour, k.power > 0.02f ? k.time * 67 % 360 : 0);
            r.pop();
            return;
        }
        boolean far = MeshDraw.far(r, k.jet ? 95 : 70);
        MeshDraw.part(r, m, far, "body");
        MeshDraw.part(r, m, far, "mark", k.colour, false);
        if (k.jet) jet(r, m, g, far, k); else prop(r, m, g, far, k);
        lamps(r, k);
    }

    // hinge lines from (x0, y0, z0) to (x1, y1, z1) on the left side
    private static final float[] F_P = {9.8f, 32.7f, -3.7f, 48, 33.5f, -2.6f}, F_J = {12.8f, 11.5f, -11, 50, 15.2f, -25.7f};

    private static void surfaces(RenderCtx r, Mesh m, boolean far, Look k, float[] flap) {
        for (int s = -1; s <= 1; s += 2) {
            AirMesh.surface(r, m, far, "flap_l", "flap_r", s, -22 * k.flap, flap[0], flap[1], flap[2], flap[3], flap[4], flap[5]);
            MeshDraw.part(r, m, far, s > 0 ? "ail_l" : "ail_r");
            MeshDraw.part(r, m, far, s > 0 ? "elev_l" : "elev_r");
        }
        MeshDraw.part(r, m, far, "rud", k.colour, false);
    }

    private static float wheel(Look k, float rad) { return k.rolled * 16 / (k.jet ? JET : PROP) / rad * Mth.RAD_TO_DEG % 360; }

    private static void noseGear(RenderCtx r, Mesh m, boolean far, Look k, float top, float z) {
        r.push().rotate(0, -(1 - k.gear) * 90, 0, top, z);
        MeshDraw.part(r, m, far, "nose_gear");
        for (int s = -1; s <= 1; s += 2) AirMesh.wheel(r, far, 1.8f * s, 3.4f, z, 3.4f, wheel(k, 3.4f));
        r.pop();
    }

    private static void prop(RenderCtx r, Mesh m, Mesh g, boolean far, Look k) {
        surfaces(r, m, far, k, F_P);
        boolean on = k.power > 0.02f;
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i < 2; i++) {
                float x = s * (i == 0 ? 25 : 50), y = i == 0 ? 28.8f : 29.5f;
                r.push().translate(x, y, 27).rotate(2, on ? k.time * 67 % 360 : 13 + 17 * i, 0, 0, 0);
                MeshDraw.part(r, m, far, "prop", k.colour, false);
                r.pop();
                if (on) { r.sprite("glass").tint(0x3020242C).cylinder(2, x, y, 28, 11.6f, 0.2f, 20); r.noTint(); }
            }
        if (k.gear > 0.02f) {
            r.push().translate(0, (1 - k.gear) * 4.4f, 0);
            for (int s = -1; s <= 1; s += 2) {
                MeshDraw.part(r, m, far, s > 0 ? "gear_l" : "gear_r");
                for (int i = -1; i <= 1; i += 2) AirMesh.wheel(r, far, 11 * s, 3.6f, 6.2f * i, 3.6f, wheel(k, 3.6f));
            }
            r.pop();
            noseGear(r, m, far, k, 9, 47);
        }
        MeshDraw.spun(r, m, far, "ramp", 0, -33 * k.open, 0, 5, -20);
        MeshDraw.spun(r, m, far, "aftdoor", 0, -62 * k.open, 0, 17.7f, -50);
        if (k.cargo >= 0 && k.open > 0.9f) {
            pallet(r, g, far, 0, -76, 0);
            pallet(r, g, far, 6.6f, 24, 0);
            float[] p = pallet(k.cargo);
            pallet(r, g, far, p[0], p[1], p[2]);
        }
        if (k.tug) tug(r, g, far, 47, 80, 1.25f);
    }

    /** Where the pallet is on its way from the ground up the ramp: {y, z, slope in degrees}. */
    static float[] pallet(float t) {
        float z = Mth.lerp(Mth.clamp(t * 1.15f, 0, 1), -76, 8);
        if (z < -38) return new float[]{0, z, 0};
        if (z < -20) return new float[]{6.6f * (z + 38) / 18, z, 20};
        return new float[]{6.6f, z, 0};
    }
    private static void pallet(RenderCtx r, Mesh g, boolean far, float y, float z, float slope) {
        r.push().translate(0, y + (slope > 0 ? 0.8f : 0), z).rotate(0, -slope, 0, 0, 0).scale(0.95f);
        MeshDraw.part(r, g, far, "pallet");
        r.pop();
    }

    private static void jet(RenderCtx r, Mesh m, Mesh g, boolean far, Look k) {
        surfaces(r, m, far, k, F_J);
        boolean on = k.power > 0.02f;
        MeshDraw.part(r, m, far, "burn", on ? 0xFFFFA050 : 0xFF2A2420, on);
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i < 2; i++) {
                r.push().translate(s * (i == 0 ? 31 : 57), i == 0 ? 7.4f : 9.8f, i == 0 ? 32.8f : 6.8f).rotate(2, on ? k.time * 53 % 360 : 0, 0, 0, 0);
                MeshDraw.part(r, m, far, "fan");
                r.pop();
            }
        if (k.gear > 0.02f) {
            for (int s = -1; s <= 1; s += 2) {
                r.push().rotate(2, -s * (1 - k.gear) * 88, 12 * s, 12.4f, 0);
                MeshDraw.part(r, m, far, s > 0 ? "gear_l" : "gear_r");
                for (int i = 0; i < 6; i++) AirMesh.wheel(r, far, (i < 3 ? 11 : 15) * s, 3.8f, -16.4f + 8.4f * (i % 3), 3.8f, wheel(k, 3.8f));
                r.pop();
            }
            noseGear(r, m, far, k, 10, 58);
        }
        r.push().rotate(0, -84 * k.open, 0, 30, 71);
        MeshDraw.part(r, m, far, "visor");
        MeshDraw.part(r, m, far, "vmark", k.colour, false);
        r.pop();
        if (k.cargo >= 0 && k.open > 0.9f) {
            float[] p = container(k.cargo);
            loader(r, g, far, 86, p[2]);
            loader(r, g, far, 115, LOW);
            uld(r, g, far, LOW, 121);
            uld(r, g, far, 9.6f, 24);
            uld(r, g, far, p[0], p[1]);
        }
        if (k.tug) tug(r, g, far, 58, 107, 0.95f);
    }

    /** Height of the loader's deck when it is down. */
    private static final float LOW = 6;

    /** The container on its way: over from the second loader, up on the deck, into the nose. {y, z, height of the deck}. */
    static float[] container(float t) {
        float over = Mth.clamp(t / 0.25f, 0, 1), up = Mth.clamp((t - 0.27f) / 0.15f, 0, 1), in = Mth.clamp((t - 0.44f) / 0.4f, 0, 1), down = Mth.clamp((t - 0.86f) / 0.12f, 0, 1);
        float deck = Mth.lerp(up - down, LOW, 9.6f);
        return new float[]{in > 0 ? 9.6f : deck, in > 0 ? Mth.lerp(in, 86, 10) : Mth.lerp(over, 121, 86), deck};
    }
    private static void uld(RenderCtx r, Mesh g, boolean far, float y, float z) { MeshDraw.moved(r, g, far, "uld", 0, y, z); }

    private static void loader(RenderCtx r, Mesh g, boolean far, float z, float deck) {
        MeshDraw.moved(r, g, far, "loader", 0, 0, z);
        for (int s = -1; s <= 1; s += 2)
            for (int i = -1; i <= 1; i += 2) AirMesh.wheel(r, far, 6.6f * s, 1.8f, z + 8.5f * i, 1.8f, 0);
        MeshDraw.moved(r, g, far, "deck", 0, deck, z);
        // two crossed pairs of legs between the chassis and the deck
        float lift = Math.max(0.2f, deck - 1.8f - 4), a = (float) Math.asin(lift / 20) * Mth.RAD_TO_DEG;
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i < 2; i++) {
                r.push().translate(6 * s - i * s, i == 0 ? 4.2f : 4.2f + lift, z - 10).rotate(0, i == 0 ? -a : a, 0, 0, 0);
                MeshDraw.part(r, g, far, "scissor");
                r.pop();
            }
    }

    private static void tug(RenderCtx r, Mesh g, boolean far, float gear, float z, float size) {
        r.push().translate(0, 0, z).scale(size);
        MeshDraw.part(r, g, far, "tug");
        for (int s = -1; s <= 1; s += 2)
            for (int i = -1; i <= 1; i += 2) AirMesh.wheel(r, far, 4.4f * s, 1.9f, 5 * i, 1.9f, 0);
        r.pop();
        box(r, 0xFFB03028, -0.5f, 2.6f, gear + 1, 0.5f, 3.6f, z - 16 * size);
        r.noTint();
    }

    /** Red left, green right, a white flash at the tail and landing lights while the engines run. */
    private static void lamps(RenderCtx r, Look k) {
        boolean on = k.power > 0.02f, flash = on && k.time % 26 < 3;
        float x = k.jet ? 82.4f : 77.6f, y = k.jet ? 18.7f : 34.8f, z = k.jet ? -40 : 5.5f;
        lamp(r, on, on ? 0xFFFF2020 : 0xFF7A2020, x, y, z);
        lamp(r, on, on ? 0xFF20FF50 : 0xFF207A38, -x, y, z);
        lamp(r, flash, flash ? 0xFFFFFFFF : 0xFF8A8A8A, 0, k.jet ? 68.4f : 61.4f, k.jet ? -101 : -70);
        if (on && k.gear > 0.5f) for (int s = -1; s <= 1; s += 2) lamp(r, true, 0xFFFFF4D0, s * (k.jet ? 12 : 13), k.jet ? 11.2f : 12, k.jet ? 33 : 13.6f);
    }
    private static void lamp(RenderCtx r, boolean lit, int colour, float x, float y, float z) {
        r.glow(lit).sprite("paint_white").tint(colour).box(x - 0.6f, y - 0.5f, z - 1, x + 0.6f, y + 0.5f, z + 1);
        r.noTint().glow(false);
    }

    // ------------------------------------------------------------------ box drawings

    private static void box(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite("paint_white").tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void both(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, tint, x0, y0, z0, x1, y1, z1);
        box(r, tint, -x1, y0, z0, -x0, y1, z1);
    }
    private static void cyl(RenderCtx r, int tint, float x, float y, float z, float rad, float len) {
        r.sprite("paint_white").tint(tint).cylinder(2, x, y, z, rad, len, 12);
    }
    private static void wheel(RenderCtx r, float x, float z) {
        r.sprite("indcomplex:block/vehicle/tire").tint(0xFFFFFFFF).cylinder(0, x, 4, z, 4, 3, 10);
    }

    /** Four propellers, high wing, loading ramp under the tail. */
    private static void oldProp(RenderCtx r, int colour, float spin) {
        cyl(r, ARMY, 0, 20, 0, 11, 110);
        r.sprite("paint_white").tint(ARMY).cone(2, 0, 19, 63, 11, 4, 16, 12);
        r.sprite("paint_white").tint(ARMY).cone(2, 0, 23, -70, 3, 11, 30, 12);
        box(r, WIN, -6, 24, 62, 6, 28, 69);
        both(r, BLACK, 10.6f, 12, -46, 11.4f, 13, -20);            // ramp seam
        both(r, BLACK, 10.6f, 12, -46, 11.4f, 25, -45);
        both(r, colour, 10.7f, 17, -10, 11.3f, 20, 40);
        box(r, GREY, -96, 30, -4, 96, 33, 20);
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i < 2; i++) {
                float x = s * (30 + i * 28);
                cyl(r, GREY, x, 27, 18, 5, 26);
                r.sprite("paint_white").tint(BLACK).cone(2, x, 27, 33, 3, 1, 5, 8);
                r.push().rotate(2, spin * s + i * 37, x, 27, 34);
                box(r, BLACK, x - 1, 13, 33.5f, x + 1, 41, 34.5f);
                box(r, BLACK, x - 14, 26, 33.5f, x + 14, 28, 34.5f);
                r.pop();
            }
        box(r, ARMY, -1.5f, 28, -86, 1.5f, 52, -66);
        box(r, colour, -1.7f, 52, -86, 1.7f, 62, -72);
        both(r, GREY, 2, 28, -86, 36, 30, -70);
        both(r, ARMY, 9, 6, -14, 15, 16, 16);                      // gear housings
        for (int s = -1; s <= 1; s += 2) { wheel(r, s * 14, -7); wheel(r, s * 14, 8); }
        box(r, GREY, -1, 4, 52, 1, 11, 54);
        wheel(r, 0, 53);
    }

    /** Swept wing, two engines, a big door on the left side of the main deck. */
    private static void oldJet(RenderCtx r, int colour) {
        cyl(r, WHITE, 0, 22, 0, 11, 150);
        r.sprite("paint_white").tint(WHITE).cone(2, 0, 22, 85, 11, 4, 20, 12);
        r.sprite("paint_white").tint(WHITE).cone(2, 0, 25, -90, 3, 11, 30, 12);
        box(r, WIN, -6, 26, 84, 6, 30, 90);
        box(r, YELLOW, 10.7f, 17, 26, 11.5f, 18, 52);              // cargo door frame
        box(r, YELLOW, 10.7f, 30, 26, 11.5f, 31, 52);
        box(r, YELLOW, 10.7f, 17, 26, 11.5f, 31, 27);
        box(r, YELLOW, 10.7f, 17, 51, 11.5f, 31, 52);
        both(r, colour, 10.6f, 14, -70, 11.2f, 16, 70);
        for (int i = 0; i < 7; i++) {
            float x0 = 8 + i * 12;
            both(r, GREY, x0, 15, -14 - i * 9, x0 + 12.5f, 17, 24 - i * 11);
        }
        for (int s = -1; s <= 1; s += 2) {
            cyl(r, GREY, s * 34, 9, 8, 7, 28);
            cyl(r, BLACK, s * 34, 9, 22.6f, 5.5f, 1);
        }
        both(r, GREY, 33, 12, 0, 35, 16, 14);
        box(r, colour, -1.6f, 32, -96, 1.6f, 50, -68);
        box(r, colour, -1.6f, 50, -100, 1.6f, 64, -82);
        for (int i = 0; i < 3; i++) both(r, GREY, 3 + i * 10, 26, -98 + i * 2, 13.5f + i * 10, 28, -80 - i * 2);
        for (int s = -1; s <= 1; s += 2) {
            box(r, GREY, s * 14 - 1, 7, -8, s * 14 + 1, 15, -5);
            wheel(r, s * 14, -12); wheel(r, s * 14, -2);
        }
        box(r, GREY, -1, 4, 68, 1, 13, 70);
        wheel(r, 0, 69);
    }
}
