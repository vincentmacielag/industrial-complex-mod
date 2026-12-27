/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.satellite;

import net.indcomplex.client.model.RenderCtx;

public final class SatelliteModels {
    private SatelliteModels() {}
    /** The body starts here: top of the stand's ring. */
    public static final float STAND = 6.4f;
    private static final int GOLD = 0xFFFFFFFF;

    public static void draw(RenderCtx r, String id, int build, float open, boolean stand) {
        if (stand) stand(r);
        if (build > 0) switch (id) {
            case "gps_satellite" -> gps(r, build, open);
            case "recon_satellite" -> recon(r, build, open);
            default -> comms(r, build, open);
        }
        r.noTint().glow(false);
    }

    // ------------------------------------------------------------------ stand
    /** Transport stand: white steel frame on four casters, a clamp ring that holds the satellite, tie-down eyes, fork pockets. */
    private static void stand(RenderCtx r) {
        r.sprite("paint_white").tint(0xFFE9ECEF);
        r.box(-7.6f, 1.7f, -7.6f, -5.8f, 3.2f, 7.6f).box(5.8f, 1.7f, -7.6f, 7.6f, 3.2f, 7.6f);
        r.box(-5.8f, 1.7f, -7.4f, 5.8f, 3.2f, -5.8f).box(-5.8f, 1.7f, 5.8f, 5.8f, 3.2f, 7.4f);
        r.sprite("warning_stripes").noTint().box(-3, 1.8f, 7.4f, 3, 3.1f, 7.55f).box(-3, 1.8f, -7.55f, 3, 3.1f, -7.4f);
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            r.sprite("rubber_black").noTint().cylinder(0, sx * 6.7f, 0.85f, sz * 6.3f, 0.85f, 0.9f, 10);
            r.sprite("steel_bare").cylinder(0, sx * 6.7f, 0.85f, sz * 6.3f, 0.35f, 1.2f, 6).box(sx * 6.7f - 0.6f, 1.3f, sz * 6.3f - 0.6f, sx * 6.7f + 0.6f, 1.7f, sz * 6.3f + 0.6f);
            r.push().rotate(1, sx * sz > 0 ? 45 : -45, 0, 0, 0);          // struts up to the ring
            r.rotate(0, sz * -38, 0, 3, sz * 8.2f);
            r.sprite("paint_white").tint(0xFFE9ECEF).box(-0.5f, 2.6f, sz * 8.2f - 0.5f, 0.5f, 6.6f, sz * 8.2f + 0.5f);
            r.pop();
        }
        r.sprite("steel_bare").noTint().cylinder(1, 0, 5.5f, 0, 5.4f, 0.8f, 20);
        r.sprite("paint_dark").cylinder(1, 0, 6.1f, 0, 4.9f, 0.6f, 20);
        for (int i = 0; i < 6; i++) { r.push().rotate(1, i * 60, 0, 0, 0); r.sprite("paint_red").noTint().box(-0.5f, 5.3f, 5.0f, 0.5f, 6.5f, 5.9f); r.pop(); }
    }

    // ------------------------------------------------------------------ shared pieces
    /** Bare frame: corner posts, rails and cross braces, seen while it is being built. */
    private static void frame(RenderCtx r, float hx, float hz, float y0, float y1) {
        r.sprite("steel_bare").noTint();
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) r.box(sx * hx - sx * 0.8f, y0, sz * hz - sz * 0.8f, sx * hx, y1, sz * hz);
        for (float y : new float[]{y0, (y0 + y1) / 2 - 0.3f, y1 - 0.6f}) {
            for (int s = -1; s <= 1; s += 2) r.box(-hx, y, s * hz - s * 0.6f, hx, y + 0.6f, s * hz).box(s * hx - s * 0.6f, y, -hz, s * hx, y + 0.6f, hz);
        }
        r.sprite("carbon").cylinder(1, 0, (y0 + y1) / 2, 0, 1.6f, y1 - y0 - 0.4f, 12);     // central tube
    }

    /** Boxes with their harness round the central tube. */
    private static void electronics(RenderCtx r, float hx, float hz, float y0, float y1) {
        float m = (y0 + y1) / 2 + 0.3f;
        r.sprite("paint_dark").noTint().box(-hx + 0.9f, m, -hz + 0.9f, -1.8f, m + 3.4f, hz - 1.2f);
        r.sprite("control_panel").box(1.8f, m, -hz + 1, hx - 0.9f, m + 2.6f, hz - 1);
        r.sprite("paint_blue").box(-1.5f, m, 1.8f, 1.5f, m + 4f, hz - 0.9f);
        r.sprite("chrome").box(2.2f, m + 2.6f, -2, hx - 1.3f, m + 3.6f, 2);
        r.sprite("copper_coil").cylinder(0, 0, m + 4.6f, hz - 1.2f, 0.3f, hx * 1.7f, 6).cylinder(1, -hx + 1.2f, m, hz - 1.2f, 0.3f, 8, 6).cylinder(1, hx - 1.2f, m, hz - 1.2f, 0.3f, 8, 6);
    }

    /** Four propellant bottles round the tube, their lines and the main thruster. */
    private static void tank(RenderCtx r, float at, float y0) {
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            r.sprite("chrome").noTint().cylinder(1, 0, y0 + 3.4f, at, 1.7f, 3.6f, 12).cone(1, 0, y0 + 5.7f, at, 1.7f, 0.5f, 1, 12).cone(1, 0, y0 + 1.1f, at, 0.5f, 1.7f, 1, 12);
            r.sprite("pipe_steel").cylinder(1, 0, y0 + 6.6f, at, 0.25f, 1.2f, 6);
            r.pop();
        }
        r.sprite("cast_iron").noTint().cone(1, 0, y0 - 0.7f, 0, 1.7f, 0.7f, 2.2f, 14);
    }

    /** Small attitude thrusters, two bells on a block, at the four lower corners. */
    private static void jets(RenderCtx r, float hx, float hz, float y) {
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            r.sprite("steel_bare").noTint().box(sx * hx - 0.45f, y, sz * hz - 0.45f, sx * hx + 0.45f, y + 0.9f, sz * hz + 0.45f);
            r.sprite("cast_iron").cone(2, sx * hx, y + 0.45f, sz * (hz + 0.8f), sz > 0 ? 0.2f : 0.5f, sz > 0 ? 0.5f : 0.2f, 0.8f, 8);
        }
    }

    /** Star camera with its black baffle, looking up and outwards. */
    private static void star(RenderCtx r, float x, float y, float z, float yaw) {
        r.push().translate(x, y, z).rotate(1, yaw, 0, 0, 0).rotate(0, 38, 0, 0, 0);
        r.sprite("paint_white").noTint().box(-0.6f, 0, -0.6f, 0.6f, 1, 0.6f);
        r.sprite("paint_dark").cone(1, 0, 1.8f, 0, 0.45f, 0.85f, 1.6f, 10);
        r.pop();
    }

    /**
     * The two solar wings: leaves of width w hinged like a screen. open 0 = stacked flat against the side at x = hx, 1 = straight out.
     */
    private static void wings(RenderCtx r, float hx, float y0, float y1, float w, int leaves, float open) {
        double th = Math.toRadians(90 * (1 - open));
        float c = (float) Math.cos(th), s = (float) Math.sin(th), mid = (y0 + y1) / 2;
        for (int side = 0; side < 2; side++) {
            r.push().rotate(1, side * 180, 0, 0, 0);
            float boom = 0.5f + 3.5f * open, px = hx + boom, pz = -w / 2 * s;
            r.sprite("steel_bare").noTint().cylinder(0, hx + boom / 2, mid, 0, 0.45f, boom, 8).box(hx - 0.1f, mid - 1.2f, -1.2f, hx + 0.35f, mid + 1.2f, 1.2f);
            if (open > 0.02f) r.box(px - 0.25f, y0 + 1, -0.25f, px + 0.25f, y1 - 1, 0.25f);
            for (int i = 0; i < leaves; i++) {
                boolean fwd = i % 2 == 0;
                float ang = (float) Math.toDegrees(th) * (fwd ? 1 : -1);          // + = towards +z
                r.push().translate(px + i * 0.75f * s, 0, pz).rotate(1, -ang, 0, 0, 0);
                leaf(r, w, y0, y1);
                r.pop();
                px += w * c; pz += w * s * (fwd ? 1 : -1);
            }
            r.pop();
        }
    }

    private static void leaf(RenderCtx r, float w, float y0, float y1) {
        r.sprite("solar_array").noTint().box(0.3f, y0 + 0.3f, -0.18f, w - 0.3f, y1 - 0.3f, 0.18f, 0b001100);
        r.sprite("chrome").box(0, y0, -0.25f, w, y0 + 0.35f, 0.25f).box(0, y1 - 0.35f, -0.25f, w, y1, 0.25f)
                .box(0, y0, -0.25f, 0.35f, y1, 0.25f).box(w - 0.35f, y0, -0.25f, w, y1, 0.25f);
        // structural cross-bars & hinge knuckles dividing the solar wing into crisp cell sub-arrays
        r.sprite("steel_bare").box(0.3f, (y0 + y1) / 2 - 0.14f, -0.24f, w - 0.3f, (y0 + y1) / 2 + 0.14f, 0.24f)
                .box(w / 2 - 0.12f, y0 + 0.3f, -0.23f, w / 2 + 0.12f, y1 - 0.3f, 0.23f);
        r.sprite("foil_gold").tint(GOLD).box(-0.22f, y0 + 1.4f, -0.34f, 0.22f, y0 + 2.4f, 0.34f)
                .box(-0.22f, y1 - 2.4f, -0.34f, 0.22f, y1 - 1.4f, 0.34f);
    }

    /** Dish with a real bowl: rings of a parabola, rim, feed on three legs. Opens towards +y. */
    private static void dish(RenderCtx r, float rad, float depth, int argb) {
        int n = 4;
        r.sprite("paint_white").tint(argb);
        for (int i = 0; i < n; i++) {
            float a = i / (float) n, b = (i + 1) / (float) n;
            r.cone(1, 0, depth * (a * a + b * b) / 2, 0, rad * a, rad * b, depth * (b * b - a * a), 20);
        }
        r.sprite("steel_bare").noTint();
        for (int i = 0; i < 20; i++) { r.push().rotate(1, i * 18, 0, 0, 0); r.box(-rad * 0.16f, depth - 0.12f, rad - 0.12f, rad * 0.16f, depth + 0.18f, rad + 0.14f); r.pop(); }
        for (int i = 0; i < 3; i++) {
            r.push().rotate(1, i * 120, 0, 0, 0).translate(0, depth, rad * 0.95f).rotate(0, -52, 0, 0, 0);
            r.box(-0.12f, 0, -0.12f, 0.12f, rad * 1.18f, 0.12f);
            r.pop();
        }
        r.sprite("paint_dark").cylinder(1, 0, depth + rad * 0.72f, 0, rad * 0.14f, rad * 0.22f, 10);
        r.sprite("copper_coil").cone(1, 0, depth + rad * 0.52f, 0, rad * 0.16f, rad * 0.08f, rad * 0.2f, 10);
        r.sprite("steel_bare").cylinder(1, 0, -0.4f, 0, 0.7f, 0.9f, 8);
    }

    // ------------------------------------------------------------------ the three
    /** Communications: tall gold body with white radiators, one large dish on the front, one on the back, a horn cluster on top. */
    private static void comms(RenderCtx r, int build, float open) {
        float y0 = STAND + 1, y1 = 24.5f, hx = 4.2f, hz = 4.2f;
        r.sprite("steel_bare").noTint().cylinder(1, 0, STAND + 0.5f, 0, 4.2f, 1, 20);
        frame(r, hx, hz, y0, y1);
        if (build >= 2) electronics(r, hx, hz, y0, y1);
        if (build >= 3) { tank(r, 3.1f, y0); jets(r, hx + 0.1f, hz + 0.1f, y0 + 0.4f); }
        if (build >= 4) {
            r.sprite("foil_gold").tint(GOLD).box(-hx - 0.1f, y0 + 0.2f, -hz - 0.1f, hx + 0.1f, y1 + 0.1f, hz + 0.1f);
            for (int s = -1; s <= 1; s += 2) {                                  // radiators and edge trim on the wing sides
                r.sprite("paint_white").tint(0xFFF2F4F6).box(s * (hx + 0.1f), y0 + 1.4f, -hz + 0.7f, s * (hx + 0.35f), y1 - 1.2f, hz - 0.7f);
                r.sprite("steel_bare").noTint();
                for (int k = 0; k < 4; k++) r.box(s * (hx + 0.3f), y0 + 3.4f + k * 3.2f, -hz + 0.7f, s * (hx + 0.42f), y0 + 3.6f + k * 3.2f, hz - 0.7f);
            }
            r.sprite("chrome").noTint().box(-hx - 0.2f, y1 - 0.2f, -hz - 0.2f, hx + 0.2f, y1 + 0.3f, hz + 0.2f);
            wings(r, hx + 0.4f, y0 + 1, y1 - 0.8f, 7.6f, 3, open);
        }
        if (build >= 5) {
            for (int s = 0; s < 2; s++) {
                r.push().rotate(1, s * 180, 0, 0, 0);
                float tilt = 90 - 48 * open;                                    // folded flat on the face, then swung out
                r.translate(0, y0 + 9.2f, hz + 0.6f + 1.2f * open).rotate(0, tilt, 0, -1, 0);
                r.sprite("steel_bare").noTint().box(-0.8f, -1.2f, -0.8f, 0.8f, 0, 0.8f);
                dish(r, s == 0 ? 4.7f : 4.0f, 1.3f, s == 0 ? 0xFFF7F8FA : 0xFFE8D9A8);
                r.pop();
            }
            r.sprite("paint_light").noTint().box(-2.8f, y1 + 0.3f, -2.6f, 2.8f, y1 + 1.2f, 2.6f);
            for (int i = 0; i < 7; i++) {                                       // horn cluster
                double a = i * Math.PI / 3;
                float x = i == 6 ? 0 : 1.75f * (float) Math.cos(a), z = i == 6 ? 0 : 1.75f * (float) Math.sin(a);
                r.sprite("copper_coil").cone(1, x, y1 + 2.4f, z, 0.35f, 0.85f, 2.4f, 10);
            }
            r.sprite("paint_white").noTint().cylinder(1, 3.4f, y1 + 2.8f, -3.4f, 0.25f, 5, 6).cylinder(1, 3.4f, y1 + 5.5f, -3.4f, 0.45f, 0.7f, 8);
            // twin star trackers + optical Earth-sensor lens aperture
            star(r, -3.3f, y1 + 0.3f, -3.1f, 215);
            star(r, 3.1f, y1 + 0.3f, 3.1f, 35);
            r.sprite("paint_dark").noTint().cylinder(2, -2.2f, y0 + 4.4f, hz + 0.25f, 1.15f, 0.5f, 12);
            r.sprite("glass").tint(0xFF74C2FF).cylinder(2, -2.2f, y0 + 4.4f, hz + 0.55f, 0.85f, 0.2f, 12);
            r.noTint();
            port(r, hx, y0);
        }
    }

    /** Navigation: broad silver body, a deck of twelve helix antennas on top, four long wing leaves, clock window in front. */
    private static void gps(RenderCtx r, int build, float open) {
        float y0 = STAND + 1, y1 = 21.5f, hx = 4.6f, hz = 5;
        r.sprite("steel_bare").noTint().cylinder(1, 0, STAND + 0.5f, 0, 4.2f, 1, 20);
        frame(r, hx, hz, y0, y1);
        if (build >= 2) electronics(r, hx, hz, y0, y1);
        if (build >= 3) { tank(r, 3.3f, y0); jets(r, hx + 0.1f, hz + 0.1f, y0 + 0.4f); }
        if (build >= 4) {
            r.sprite("foil_silver").tint(0xFFFFFFFF).box(-hx - 0.1f, y0 + 0.2f, -hz - 0.1f, hx + 0.1f, y1 + 0.1f, hz + 0.1f);
            for (int s = -1; s <= 1; s += 2) {
                r.sprite("foil_gold").tint(GOLD).box(-hx - 0.2f, y0 + 0.2f, s * hz, hx + 0.2f, y0 + 4.2f, s * (hz + 0.2f));
                r.sprite("vent_grille").noTint().box(-hx + 1, y0 + 5.6f, s * hz, -0.3f, y1 - 1.2f, s * (hz + 0.3f));
                r.sprite("paint_white").tint(0xFFF2F4F6).box(0.4f, y0 + 5.6f, s * hz, hx - 0.8f, y1 - 1.2f, s * (hz + 0.35f));
                r.sprite("paint_blue").noTint().box(0.4f, y0 + 9.2f, s * hz, hx - 0.8f, y0 + 10, s * (hz + 0.42f));
            }
            wings(r, hx + 0.2f, y0 + 0.8f, y1 - 0.6f, 9.2f, 3, open);
        }
        if (build >= 5) {
            r.sprite("paint_white").tint(0xFFE4E8EC).box(-5.4f, y1 + 0.1f, -5.4f, 5.4f, y1 + 1, 5.4f);          // antenna deck
            r.sprite("chrome").noTint().box(-5.5f, y1 + 0.35f, -5.5f, 5.5f, y1 + 0.6f, 5.5f);
            for (int i = 0; i < 12; i++) {
                double a = Math.toRadians(i < 4 ? 45 + i * 90 : 22.5 + (i - 4) * 45);
                float rr = i < 4 ? 1.8f : 4.3f, x = rr * (float) Math.cos(a), z = rr * (float) Math.sin(a);
                helix(r, x, y1 + 1, z, i < 4 ? 6.4f : 5.2f);
            }
            star(r, 3.4f, y0 + 12.6f, 5.1f, 20);
            r.sprite("paint_dark").noTint().cylinder(2, -2.4f, y0 + 2.2f, hz + 0.35f, 1.1f, 0.5f, 12);          // laser reflector
            r.sprite("glass").tint(0xFF88D8FF).cylinder(2, -2.4f, y0 + 2.2f, hz + 0.65f, 0.8f, 0.2f, 12);
            r.noTint();
            port(r, hx, y0);
        }
    }

    private static void helix(RenderCtx r, float x, float y, float z, float h) {
        r.sprite("steel_bare").noTint().cylinder(1, x, y + 0.2f, z, 0.95f, 0.4f, 10);
        r.sprite("paint_white").cylinder(1, x, y + h / 2, z, 0.35f, h, 6);
        r.sprite("copper_coil");
        for (float k = 0.9f; k < h - 0.3f; k += 0.85f) r.cylinder(1, x, y + k, z, 0.66f, 0.3f, 8);
    }

    /** Reconnaissance: a telescope in a foil barrel with an opening lid, equipment ring, curved-in wings, small steerable dish. */
    private static void recon(RenderCtx r, int build, float open) {
        float y0 = STAND + 1, y1 = 27.5f, rad = 4;
        r.sprite("steel_bare").noTint().cylinder(1, 0, STAND + 0.5f, 0, 4.2f, 1, 20);
        for (int i = 0; i < 8; i++) { r.push().rotate(1, 22.5f + i * 45, 0, 0, 0); r.sprite("steel_bare").box(-0.35f, y0, rad - 0.7f, 0.35f, y1 - 1, rad - 0.1f); r.pop(); }
        for (float y : new float[]{y0 + 0.4f, y0 + 6.4f, y0 + 13, y1 - 1.4f}) ring(r, y, rad);
        if (build >= 2) {
            r.sprite("paint_dark").noTint().box(-2.6f, y0 + 0.8f, -1.6f, 2.6f, y0 + 3.6f, 1.6f);
            r.sprite("control_panel").box(-1.6f, y0 + 1, -2.7f, 1.6f, y0 + 5.4f, 2.7f);
            r.sprite("copper_coil").cylinder(1, 2.6f, y0 + 7, 0, 0.3f, 9, 6).cylinder(1, -2.6f, y0 + 7, 0, 0.3f, 9, 6);
        }
        if (build >= 3) {
            r.sprite("chrome").noTint().cylinder(1, 0, y0 + 7.4f, 0, 2.7f, 0.9f, 16);                          // main mirror
            r.sprite("paint_dark").cylinder(1, 0, y0 + 10.6f, 0, 0.7f, 5.4f, 10);
            for (int i = 0; i < 4; i++) {
                r.push().rotate(1, 45 + i * 90, 0, 0, 0);
                r.sprite("chrome").noTint().cylinder(1, 0, y0 + 2.8f, 3.1f, 1.1f, 3.2f, 10).cone(1, 0, y0 + 4.7f, 3.1f, 1.1f, 0.3f, 0.7f, 10);
                r.pop();
            }
            r.sprite("cast_iron").cone(1, 0, y0 - 0.7f, 0, 1.7f, 0.7f, 2.2f, 14);
        }
        if (build >= 4) {
            r.sprite("foil_silver").tint(0xFFFFFFFF).cylinder(1, 0, y0 + 3.4f, 0, rad + 0.9f, 6.4f, 16);        // equipment section
            r.sprite("paint_dark").noTint();
            for (int i = 0; i < 8; i++) { r.push().rotate(1, 11.25f + i * 45, 0, 0, 0); r.box(-1.1f, y0 + 1.4f, rad + 0.7f, 1.1f, y0 + 5.2f, rad + 1.05f); r.pop(); }
            r.sprite("foil_gold").tint(GOLD).cylinder(1, 0, (y0 + 6.6f + y1 - 1) / 2, 0, rad + 0.1f, y1 - 1 - y0 - 6.6f, 16);
            r.sprite("steel_bare").noTint();
            for (float y : new float[]{y0 + 6.7f, y0 + 11.6f, y0 + 16}) r.cylinder(1, 0, y, 0, rad + 0.3f, 0.5f, 16);
            wings(r, rad + 0.3f, y0 + 8, y1 - 2, 6.6f, 2, open);
        }
        if (build >= 5) {
            r.sprite("foil_black").tint(0xFFFFFFFF).cone(1, 0, y1 - 0.2f, 0, rad + 0.1f, rad + 0.35f, 1.8f, 16);       // black mouth
            r.sprite("paint_dark").noTint().cylinder(1, 0, y1 - 1.2f, 0, rad - 0.1f, 0.2f, 16);
            r.sprite("glass").tint(0xFF5CA4FF).cylinder(1, 0, y1 - 0.7f, 0, rad - 0.35f, 0.2f, 16);
            // secondary mirror hub & 4 spider vanes inside the optical payload aperture
            r.sprite("steel_bare").noTint().box(-rad + 0.4f, y1 - 0.5f, -0.14f, rad - 0.4f, y1 - 0.25f, 0.14f)
                    .box(-0.14f, y1 - 0.5f, -rad + 0.4f, 0.14f, y1 - 0.25f, rad - 0.4f);
            r.sprite("paint_dark").cylinder(1, 0, y1 - 0.35f, 0, 0.85f, 0.5f, 12);
            r.noTint();
            r.push().rotate(0, -112 * open, 0, y1 + 0.8f, -rad - 0.3f);                                         // lid
            r.sprite("foil_silver").tint(0xFFFFFFFF).cylinder(1, 0, y1 + 1.1f, 0, rad + 0.4f, 0.6f, 16);
            r.sprite("paint_dark").noTint().cylinder(1, 0, y1 + 0.75f, 0, rad - 0.1f, 0.15f, 16);
            r.pop();
            r.sprite("steel_bare").box(-1.2f, y1 - 0.6f, -rad - 0.9f, 1.2f, y1 + 1, -rad - 0.2f);
            r.push().translate(0, y0 + 9.5f, rad + 0.2f);                                                              // steerable dish on its arm
            r.sprite("steel_bare").box(-0.4f, -4, 0, 0.4f, 1, 0.7f);
            r.translate(0, 1, 0.9f + 2 * open).rotate(0, 90 - 40 * open, 0, 0, 0);
            dish(r, 2.5f, 0.8f, 0xFFF7F8FA);
            r.pop();
            star(r, 3.5f, y0 + 6.7f, 3.2f, 45); star(r, -3.5f, y0 + 6.7f, 3.2f, -45);
            port(r, rad - 0.4f, y0 + 0.8f);
        }
    }

    private static void ring(RenderCtx r, float y, float rad) {
        r.sprite("steel_bare").noTint();
        float half = rad * 0.4142f;
        for (int i = 0; i < 8; i++) { r.push().rotate(1, i * 45, 0, 0, 0); r.box(-half, y, rad - 0.7f, half, y + 0.6f, rad); r.pop(); }
    }

    /** Test plug and the red cover ribbon that comes off before the flight. */
    private static void port(RenderCtx r, float hx, float y0) {
        r.sprite("paint_dark").noTint().box(1.2f, y0 + 0.8f, -5.35f, 3, y0 + 2, -4.6f);
        r.sprite("paint_red").box(1.7f, y0 - 1.4f, -5.45f, 2.5f, y0 + 1.4f, -5.3f);
    }

    // ------------------------------------------------------------------ for the picture tool
    static void lookFolded(RenderCtx r) { row(r, 0, 5); }
    static void lookOpen(RenderCtx r) { row(r, 1, 5); }
    static void lookBuild(RenderCtx r) {
        for (int i = 1; i <= 5; i++) for (int k = 0; k < 3; k++) { r.push().translate(i * 26, 0, k * 40); draw(r, IDS[k], i, 0, true); r.pop(); }
    }
    static final String[] IDS = {"comms_satellite", "gps_satellite", "recon_satellite"};
    private static void row(RenderCtx r, float open, int build) {
        for (int k = 0; k < 3; k++) { r.push().translate(k * (24 + 50 * open), 0, 0); draw(r, IDS[k], build, open, open == 0); r.pop(); }
    }
}
