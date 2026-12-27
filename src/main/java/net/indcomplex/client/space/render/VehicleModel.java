/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render;

import net.indcomplex.client.model.RenderCtx;

/**
 * Cricket and Heron, drawn from parts with their real engine layouts. Units are pixels (16 = 1 block).
 * Origin = engine exit plane on the long axis, +y up. Deployed landing feet reach 1 block BELOW the origin, so a body
 * standing with its origin 1 block above the ground has its feet on the ground and the bells clear of it.
 * No Minecraft calls here, so the pictures script can draw it without the game.
 *
 * Models: cricket (10 tall), heron_booster (27), heron_upper (origin = the booster's top, 27 up; its bell hangs
 * 4 below), fairing_left / fairing_right (origin = fairing base, 6 above the upper stage origin), heron_stack (all, 40).
 */
public final class VehicleModel {
    private VehicleModel() {}

    /** legs, fins: 0 folded to 1 out. soot: 0 clean to 1. flights: painted on the booster (0 = nothing). sat: upper stage still carries its satellite. */
    public record Art(float legs, float fins, long lit, float soot, int flights, boolean sat, float time) {
        public static Art of(float legs) { return new Art(legs, 0, 0, 0, 0, true, 0); }
    }

    /** As the flight profile places them: the upper stage sits on the booster's top, the fairing 6 blocks above that. */
    public static final float STACK_UPPER = 27, FAIRING_ON_UPPER = 6;
    /** Where the engines' exits are along the body, in blocks: the upper stage's bell hangs below its origin. */
    public static float engineY(String model) { return "heron_upper".equals(model) ? -4 : 0; }
    private static final int SIDES = 20;
    private static final float CR = 12, HR = 17;

    /** Engine positions in pixels, {x, z, exit radius}; index = bit number in Pose.lit. */
    public static float[][] engines(String model) {
        if (net.indcomplex.client.space.render.big.BigModel.is(model)) return net.indcomplex.client.space.render.big.BigModel.engines(model);
        switch (model) {
            case "cricket": return new float[][] {{0, 0, 7.4f}};
            case "heron_upper": return new float[][] {{0, 0, 13f}};
            case "heron_booster", "heron_stack": {
                float[][] e = new float[9][];
                e[0] = new float[] {0, 0, 4.1f};
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2 * i / 8;
                    e[i + 1] = new float[] {(float) Math.sin(a) * 11.8f, (float) Math.cos(a) * 11.8f, 4.1f};
                }
                return e;
            }
            default: return new float[0][];
        }
    }
    /** Height in blocks. */
    public static float height(String model) {
        if (net.indcomplex.client.space.render.big.BigModel.is(model)) return net.indcomplex.client.space.render.big.BigModel.height(model);
        return switch (model) { case "cricket" -> 10; case "heron_booster" -> 27; case "heron_stack" -> 40; case "heron_upper" -> 8; default -> 7; };
    }

    public static void draw(RenderCtx r, String model, Art a) {
        r.noTint().glow(false);
        if (net.indcomplex.client.space.render.big.BigModel.is(model)) {
            net.indcomplex.client.space.render.big.BigModel.draw(r, model, new net.indcomplex.client.space.render.big.BigModel.Art(a.fins(), 1, a.lit(), a.soot(), a.flights(), -1));
            return;
        }
        long start = System.nanoTime();
        if (!VehicleMesh.draw(r, model, a)) boxes(r, model, a);
        net.indcomplex.client.mesh.MeshDebug.drawn(start);
    }

    private static void boxes(RenderCtx r, String model, Art a) {
        switch (model) {
            case "cricket" -> cricket(r, a);
            case "heron_booster" -> booster(r, a);
            case "heron_upper" -> upper(r, a);
            case "fairing_left" -> fairing(r, 1);       // its side of the split is +x, the way it drifts off
            case "fairing_right" -> fairing(r, -1);
            case "heron_stack" -> {
                booster(r, a);
                r.push().translate(0, STACK_UPPER * 16, 0);
                upper(r, new Art(0, 0, 0, 0, 0, false, a.time()));
                r.push().translate(0, FAIRING_ON_UPPER * 16, 0);
                fairing(r, -1); fairing(r, 1);
                r.pop().pop();
            }
            case "heron_stack_capsule" -> {
                booster(r, a);
                r.push().translate(0, STACK_UPPER * 16, 0);
                upper(r, new Art(0, 0, 0, 0, 0, false, a.time()));
                r.push().translate(0, FAIRING_ON_UPPER * 16, 0);
                capsule(r);
                r.pop().pop();
            }
            case "heron_upper_capsule" -> {
                upper(r, new Art(0, 0, a.lit(), 0, 0, false, a.time()));
                r.push().translate(0, FAIRING_ON_UPPER * 16, 0);
                capsule(r);
                r.pop();
            }
            default -> { }
        }
        r.noTint().glow(false);
    }

    // ------------------------------------------------------------------ Cricket
    private static void cricket(RenderCtx r, Art a) {
        // one engine: regeneratively cooled chamber and bell, injector dome, turbopump on the side, gas generator exhaust
        bell(r, 0, 0, 0, 14, 7.4f, 3.2f);
        r.sprite("copper_coil").cylinder(1, 0, 17, 0, 3.4f, 6, 12);
        r.sprite("chrome").cone(1, 0, 21.5f, 0, 3.8f, 1.8f, 3, 12);
        r.sprite("steel_bare").cylinder(1, 6.8f, 18, 0, 2.3f, 6, 10).cylinder(1, 6.8f, 22.5f, 0, 1.5f, 3, 8);
        r.sprite("chrome").cylinder(0, 4.2f, 20, 0, 0.9f, 5, 8);
        strut(r, "pipe_steel", 6.8f, 15, 0, 9.5f, 3, 2, 0.8f);
        // thrust frame
        for (int i = 0; i < 4; i++) {
            float[] in = polar(45 + i * 90, 3), out = polar(45 + i * 90, 10);
            strut(r, "steel_bare", in[0], 20, in[1], out[0], 27, out[1], 0.9f);
        }
        r.sprite("paint_dark").cylinder(1, 0, 28, 0, 11.6f, 3, SIDES);
        r.sprite("steel_bare").cone(1, 0, 32, 0, 8.5f, CR, 5, SIDES);
        // tanks: kerosene below, oxygen above
        paint(r, CR, 34.5f, 118, 0xFFFFFF, a.soot(), 34.5f, 150, 7);
        ring(r, CR, 70, 0.7f);
        ring(r, CR, 100, 0.7f);
        r.sprite("paint_blue").tint(0xFF2F62B8).cylinder(1, 0, 108, 0, CR + 0.15f, 5, SIDES);
        r.noTint();
        r.sprite("steel_bare").box(-0.9f, 34, CR - 0.3f, 0.9f, 118, CR + 0.8f);   // raceway
        word(r, "CRICKET", CR + 0.35f, 96, 1.0f, 0xFF20252E, 90);
        // avionics ring with four cold gas thrusters
        r.sprite("vent_grille").cylinder(1, 0, 122, 0, CR + 0.1f, 8, SIDES);
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90, 0, 0, 0);
            r.sprite("paint_dark").box(-2, 119.5f, CR - 0.5f, 2, 124.5f, CR + 2.2f);
            r.sprite("carbon").cone(2, -1, 122, CR + 2.8f, 0.5f, 1.1f, 1.4f, 8).cone(2, 1, 122, CR + 2.8f, 0.5f, 1.1f, 1.4f, 8);
            r.pop();
        }
        // nose
        paint(r, CR, 126, 132, 0xFFFFFF, 0, 0, 1, 1);
        ogive(r, CR, 132, 160);
        r.sprite("paint_dark").cylinder(1, 0, 160.5f, 0, 0.5f, 3, 6);
        for (int i = 0; i < 4; i++) leg(r, 45 + i * 90, CR, 42, 38, -16, a.legs(), 2.1f, 66);
    }

    // ------------------------------------------------------------------ Heron booster
    private static void booster(RenderCtx r, Art a) {
        // nine engines: eight around one
        for (float[] e : engines("heron_booster")) {
            bell(r, e[0], e[1], 0, 13, e[2], 1.8f);
            r.sprite("copper_coil").cylinder(1, e[0], 15, e[1], 2.0f, 4, 8);
        }
        r.sprite("carbon").cylinder(1, 0, 17, 0, HR - 1.2f, 2, SIDES);              // base heat shield
        paint(r, HR, 17, 32, 0x8A8F96, a.soot(), 0, 368, 2);                         // engine section
        r.sprite("steel_bare").cylinder(1, 0, 32.4f, 0, HR + 0.3f, 1, SIDES);
        paint(r, HR, 33, 368, 0xFFFFFF, a.soot(), 0, 368, 14);
        for (int y : new int[] {96, 168, 200, 272, 344}) ring(r, HR, y, 0.8f);
        r.sprite("steel_bare").box(-1.1f, 33, HR - 0.4f, 1.1f, 368, HR + 1.0f);      // raceway
        r.sprite("paint_dark").box(-0.4f, 33, HR + 0.9f, 0.4f, 368, HR + 1.2f);
        r.sprite("paint_navy").tint(0xFF1F3A6E).cylinder(1, 0, 188, 0, HR + 0.12f, 7, SIDES);
        r.noTint();
        word(r, "HERON", HR + 0.5f, 312, 1.8f, 0xFF1F3A6E, 58);
        word(r, "HERON", HR + 0.5f, 312, 1.8f, 0xFF1F3A6E, 238);
        if (a.flights() > 0) number(r, a.flights(), HR + 0.5f, 344 + 6, 2.0f, 0xFF20252E);
        // interstage (black, carbon) and its rim
        r.sprite("carbon").tint(0xFF55585E).cylinder(1, 0, 400, 0, HR + 0.15f, 64, SIDES);
        r.noTint();
        ring(r, HR, 369, 1.6f);
        ring(r, HR, 431, 1.6f);
        for (int i = 0; i < 4; i++) gridFin(r, i * 90 + 45, a.fins());
        for (int i = 0; i < 4; i++) leg(r, i * 90, HR, 40, 80, -16, a.legs(), 3.4f, 118);
        // cold gas pods near the top
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90, 0, 0, 0);
            r.sprite("paint_dark").box(-2.5f, 386, HR - 0.5f, 2.5f, 394, HR + 2.4f);
            r.sprite("carbon").cone(2, -1.2f, 390, HR + 3, 0.6f, 1.2f, 1.4f, 8).cone(2, 1.2f, 390, HR + 3, 0.6f, 1.2f, 1.4f, 8);
            r.pop();
        }
    }

    // ------------------------------------------------------------------ Heron upper stage
    private static void upper(RenderCtx r, Art a) {
        r.push().translate(0, engineY("heron_upper") * 16, 0);
        bell(r, 0, 0, 0, 36, 13f, 3.6f);                                             // one wide vacuum bell
        r.sprite("copper_coil").cylinder(1, 0, 39, 0, 4f, 6, 12);
        r.sprite("chrome").cone(1, 0, 43.5f, 0, 4.4f, 2.4f, 3, 12);
        r.sprite("steel_bare").cylinder(1, 7, 41, 0, 2.4f, 6, 10);
        for (int i = 0; i < 4; i++) {
            float[] in = polar(45 + i * 90, 4), out = polar(45 + i * 90, 13);
            strut(r, "steel_bare", in[0], 44, in[1], out[0], 56, out[1], 1f);
        }
        r.sprite("steel_bare").cone(1, 0, 59, 0, 11f, HR - 0.2f, 6, SIDES);
        paint(r, HR - 0.1f, 62, 156, 0xFFFFFF, 0, 0, 1, 1);
        ring(r, HR - 0.1f, 100, 0.8f);
        r.sprite("vent_grille").cylinder(1, 0, 158, 0, HR, 4, SIDES);
        r.sprite("steel_bare").cone(1, 0, 165, 0, 14, 8, 10, 16);                    // payload adapter
        if (a.sat()) satellite(r);
        r.pop();
    }

    /** 043: the satellite of the rocket being drawn, and the seconds since it was let go (-1 = still on the stage). Set by SpaceScene. */
    static String satId = "comms_satellite";
    static float satLoose = -1;
    static void satellite(RenderCtx r) {
        float away = Math.max(0, satLoose);
        r.push().translate(0, 170 - net.indcomplex.client.satellite.SatelliteModels.STAND * 1.6f + away * 9, 0).scale(1.6f);
        if (away > 0) r.rotate(1, away * 4, 0, 0, 0);
        net.indcomplex.client.satellite.SatelliteModels.draw(r, satId, 5, Math.max(0, Math.min(1, (away - 2) / 6)), false);
        r.pop();
    }

    /** Crew capsule on its trunk, origin at the fairing base: solar trunk, heat shield rim, white cone, windows, docking nose. */
    private static void capsule(RenderCtx r) {
        r.noTint().sprite("paint_white").tint(0xFFF4F6F8).cylinder(1, 0, 18, 0, HR - 0.4f, 36, SIDES);
        for (int side = 0; side < 2; side++) {
            r.push().rotate(1, 90 + side * 180, 0, 0, 0);
            r.sprite("solar_blue").noTint().box(-9, 3, HR - 0.8f, 9, 33, HR + 0.2f);
            r.pop();
        }
        for (int i = 0; i < 4; i++) {                                       // trunk fins
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            r.sprite("paint_dark").noTint().box(-0.6f, 0, HR - 1, 0.6f, 18, HR + 4);
            r.pop();
        }
        r.sprite("carbon").tint(0xFF6A5A50).cylinder(1, 0, 38, 0, HR + 0.6f, 4, SIDES);
        r.sprite("paint_white").tint(0xFFFFFFFF).cone(1, 0, 63, 0, HR, 8.5f, 46, SIDES);
        r.sprite("steel_bare").noTint().cylinder(1, 0, 87.5f, 0, 8.6f, 3, SIDES);
        r.sprite("paint_dark").cone(1, 0, 94, 0, 8, 4.5f, 10, SIDES);
        r.sprite("chrome").cylinder(1, 0, 101, 0, 3.5f, 4, 12);
        for (int i = 0; i < 4; i++) {                                       // windows, on the sloping wall
            r.push().rotate(1, i * 90 + 20, 0, 0, 0).translate(0, 58, 13.6f).rotate(0, -10.5f, 0, 0, 0);
            r.sprite("paint_dark").tint(0xFF1C2838).box(-3.4f, -5, -1, 3.4f, 5, 0.9f);
            r.pop();
        }
        r.noTint();
    }

    // ------------------------------------------------------------------ fairing
    private static void fairing(RenderCtx r, int side) {
        float[][] prof = {{0, HR}, {10, 22}, {56, 22}, {72, 20.4f}, {86, 17.2f}, {98, 12.2f}, {107, 6.4f}, {112, 1.2f}};
        int panels = 9;
        double step = Math.PI / panels;
        for (int p = 0; p < panels; p++) {
            float az = (float) Math.toDegrees(p * step + step / 2) + (side > 0 ? 0 : 180);
            for (int s = 0; s + 1 < prof.length; s++) {
                float y0 = prof[s][0], r0 = prof[s][1], y1 = prof[s + 1][0], r1 = prof[s + 1][1];
                float len = (float) Math.hypot(y1 - y0, r1 - r0);
                float tilt = (float) Math.toDegrees(Math.atan2(r1 - r0, y1 - y0));
                float w0 = (float) (r0 * Math.tan(step / 2)), w1 = (float) (r1 * Math.tan(step / 2));
                float w = Math.max((w0 + w1) * 0.5f + 0.25f, (Math.max(w0, w1)) * 0.8f);
                r.push().rotate(1, az, 0, 0, 0).translate(0, y0, r0).rotate(0, tilt, 0, 0, 0);
                r.sprite("paint_light").box(-w, -0.1f, -0.7f, w, len + 0.1f, 0.1f);
                r.pop();
            }
        }
    }

    // ------------------------------------------------------------------ shared parts
    private static void bell(RenderCtx r, float x, float z, float y0, float len, float exit, float throat) {
        // flared nozzle in three steps, open at the bottom, with a cooled rim
        float m1 = throat + (exit - throat) * 0.62f, m2 = throat + (exit - throat) * 0.88f;
        r.sprite("carbon").tint(0xFF9A8E86).cone(1, x, y0 + len * 0.17f, z, exit, m2, len * 0.34f, 12);
        r.cone(1, x, y0 + len * 0.5f, z, m2, m1, len * 0.32f, 12);
        r.cone(1, x, y0 + len * 0.83f, z, m1, throat, len * 0.34f, 12);
        r.sprite("steel_bare").noTint().cone(1, x, y0 + len * 0.34f, z, m2 + 0.25f, m2 + 0.2f, 0.6f, 12);
        r.cone(1, x, y0 + len * 0.66f, z, m1 + 0.25f, m1 + 0.2f, 0.6f, 12);
        // the inside of the nozzle (negative length = faces inwards), so it looks open from below
        r.sprite("carbon").tint(0xFF4A302A).cone(1, x, y0 + len * 0.5f, z, throat * 0.95f, exit * 0.95f, -len, 12);
        r.noTint();
    }

    private static void paint(RenderCtx r, float radius, float y0, float y1, int rgb, float soot, float sootFrom, float sootTo, int bands) {
        float h = (y1 - y0) / bands;
        for (int i = 0; i < bands; i++) {
            float y = y0 + h * (i + 0.5f);
            float k = soot <= 0 ? 0 : soot * clamp(1.05f - 0.75f * (y - sootFrom) / Math.max(1, sootTo - sootFrom));
            r.sprite("paint_white").tint(0xFF000000 | mix(rgb, 0x4C4640, k)).cylinder(1, 0, y, 0, radius, h + 0.02f, SIDES);
        }
        streaks(r, radius, y0, y1, soot);
        r.noTint();
    }

    /** Dark streaks left by re-entry. */
    static void streaks(RenderCtx r, float radius, float y0, float y1, float soot) {
        if (soot > 0.05f && y1 - y0 > 60) {                                            // streaks left by re-entry
            for (int i = 0; i < 11; i++) {
                float az = i * 33 + 17 * (i % 3), len = (y1 - y0) * soot * (0.25f + 0.4f * ((i * 37) % 10) / 10f);
                r.push().rotate(1, az, 0, 0, 0);
                r.sprite("paint_dark").tint(0xFF6A625A).box(-0.9f, y0, radius - 0.6f, 0.9f, y0 + len, radius + 0.08f);
                r.pop();
            }
        }
        r.noTint();
    }

    private static void ring(RenderCtx r, float radius, float y, float h) {
        r.sprite("steel_bare").tint(0xFFB8BEC6).cylinder(1, 0, y, 0, radius + 0.28f, h, SIDES);
        r.noTint();
    }

    private static void ogive(RenderCtx r, float base, float y0, float y1) {
        int n = 6;
        for (int i = 0; i < n; i++) {
            float a = i / (float) n, b = (i + 1) / (float) n;
            float ra = base * (float) Math.sqrt(1 - a * a * 0.985f), rb = base * (float) Math.sqrt(1 - b * b * 0.985f);
            float h = (y1 - y0) / n;
            r.sprite("paint_white").cone(1, 0, y0 + h * (i + 0.5f), 0, ra, rb, h, SIDES);
        }
    }

    /** A landing leg hinged at radius hr, height hy; deployed its pad is at radius fr, height fy. Folded it lies up along the body. */
    private static void leg(RenderCtx r, float az, float hr, float hy, float fr, float fy, float out, float thick, float braceY) {
        float len = (float) Math.hypot(fr - hr, hy - fy);
        double down = Math.atan2(fr - hr, hy - fy), folded = Math.toRadians(179);
        double th = folded + (down - folded) * clamp(out);
        float er = hr + 0.9f + (float) Math.sin(th) * len, ey = hy - (float) Math.cos(th) * len;
        float[] h = polar(az, hr + 0.9f), e = polar(az, er);
        float mr = (hr + er) / 2 + 0.45f, my = (hy + ey) / 2;
        float[] m = polar(az, mr);
        strut(r, "carbon", h[0], hy, h[1], m[0], my, m[1], thick);
        strut(r, "carbon", m[0], my, m[1], e[0], ey, e[1], thick * 0.7f);
        float[] b = polar(az, hr);
        strut(r, "chrome", b[0], braceY, b[1], m[0], my, m[1], thick * 0.38f);       // hydraulic strut
        strut(r, "steel_bare", b[0], hy + 4, b[1], m[0], my, m[1], thick * 0.3f);
        if (out > 0.05f) r.sprite("steel_bare").cylinder(1, e[0], ey + 0.8f, e[1], thick * 2.1f, 1.6f, 10);
    }

    /** A grid fin: stowed flat up against the interstage, deployed it sticks straight out. */
    private static void gridFin(RenderCtx r, float az, float out) {
        r.push().rotate(1, az, 0, 0, 0).translate(0, 408, HR + 1.2f);
        r.sprite("paint_dark").box(-3.5f, -2, -1.4f, 3.5f, 2.5f, 1.2f);              // hinge housing
        r.rotate(0, 90 * clamp(out), 0, 0, 0);
        float w = 10, len = 24;
        r.sprite("steel_bare").tint(0xFF9AA2AC);
        r.box(-w, 1, 0, -w + 1.2f, len, 2.4f).box(w - 1.2f, 1, 0, w, len, 2.4f);
        r.box(-w, 1, 0, w, 2.4f, 2.4f).box(-w, len - 1.4f, 0, w, len, 2.4f);
        for (float x = -w + 4; x < w - 2; x += 4) r.box(x - 0.3f, 1.5f, 0.3f, x + 0.3f, len - 0.5f, 2.0f);
        for (float y = 6; y < len - 2; y += 4.6f) r.box(-w + 0.5f, y - 0.3f, 0.3f, w - 0.5f, y + 0.3f, 2.0f);
        r.noTint();
        r.pop();
    }

    private static void strut(RenderCtx r, String sprite, float x0, float y0, float z0, float x1, float y1, float z1, float t) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.01f) return;
        r.push().translate(x0, y0, z0);
        r.rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0);
        r.rotate(0, (float) Math.toDegrees(Math.acos(dy / len)), 0, 0, 0);
        r.sprite(sprite).box(-t / 2, 0, -t / 2, t / 2, len, t / 2);
        r.pop();
    }

    private static float[] polar(float azDeg, float radius) {
        double a = Math.toRadians(azDeg);
        return new float[] {(float) Math.sin(a) * radius, (float) Math.cos(a) * radius};
    }

    // 3x5 letters, one int per row top to bottom
    private static int[] glyph(char c) {
        return switch (c) {
            case 'C' -> new int[] {7, 4, 4, 4, 7}; case 'E' -> new int[] {7, 4, 6, 4, 7}; case 'H' -> new int[] {5, 5, 7, 5, 5};
            case 'I' -> new int[] {7, 2, 2, 2, 7}; case 'K' -> new int[] {5, 5, 6, 5, 5}; case 'N' -> new int[] {5, 7, 7, 7, 5};
            case 'O' -> new int[] {7, 5, 5, 5, 7}; case 'R' -> new int[] {6, 5, 6, 6, 5}; case 'T' -> new int[] {7, 2, 2, 2, 2};
            case '0' -> new int[] {7, 5, 5, 5, 7}; case '1' -> new int[] {2, 6, 2, 2, 7}; case '2' -> new int[] {7, 1, 7, 4, 7};
            case '3' -> new int[] {7, 1, 7, 1, 7}; case '4' -> new int[] {5, 5, 7, 1, 1}; case '5' -> new int[] {7, 4, 7, 1, 7};
            case '6' -> new int[] {7, 4, 7, 5, 7}; case '7' -> new int[] {7, 1, 1, 1, 1}; case '8' -> new int[] {7, 5, 7, 5, 7};
            case '9' -> new int[] {7, 5, 7, 1, 7}; default -> new int[] {0, 0, 0, 0, 0};
        };
    }

    /** Letters stacked top to bottom on the body at azimuth az, starting at height top. */
    static void word(RenderCtx r, String text, float radius, float top, float px, int argb, float az) {
        r.push().rotate(1, az, 0, 0, 0);
        float y = top;
        for (char c : text.toCharArray()) { letter(r, c, -1.5f * px, y, radius, px, argb); y -= 6 * px; }
        r.pop();
    }

    static void number(RenderCtx r, int n, float radius, float top, float px, int argb) {
        String s = Integer.toString(Math.min(n, 99));
        for (float az : new float[] {135, 315}) {
            r.push().rotate(1, az, 0, 0, 0);
            float x = -(s.length() * 4 - 1) * px / 2;
            for (char c : s.toCharArray()) { letter(r, c, x, top, radius, px, argb); x += 4 * px; }
            r.pop();
        }
    }

    private static void letter(RenderCtx r, char c, float x, float top, float radius, float px, int argb) {
        int[] g = glyph(c);
        r.sprite("paint_white").tint(argb);
        for (int row = 0; row < 5; row++)
            for (int col = 0; col < 3; col++)
                if ((g[row] >> (2 - col) & 1) != 0)
                    r.box(x + col * px, top - (row + 1) * px, radius - 0.6f, x + (col + 1) * px, top - row * px, radius + 0.1f);
        r.noTint();
    }

    static int mix(int a, int b, float k) {
        k = clamp(k);
        int rr = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
        int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return rr << 16 | g << 8 | bl;
    }
    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
