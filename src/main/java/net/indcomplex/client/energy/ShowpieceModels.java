/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.energy;

import net.indcomplex.client.model.RenderCtx;

import java.util.HashMap;
import java.util.Map;

/**
 * Real-size models of the six power plant showpieces (pixels: 16 per block, local frame x = long side, y up, z = depth).
 * Built from boxes, prisms and cones of the machine textures; blade rows, twisted airfoils and windings are real geometry, not painted on.
 */
final class ShowpieceModels {
    private ShowpieceModels() {}
    interface Model { void render(RenderCtx c, float t); }
    static final Map<String, Model> MODELS = new HashMap<>();
    static {
        MODELS.put("display_turbine_rotor", ShowpieceModels::rotor);
        MODELS.put("display_wind_blade", ShowpieceModels::windBlade);
        MODELS.put("display_stator", ShowpieceModels::stator);
        MODELS.put("display_wind_turbine_set", ShowpieceModels::windTurbine);
        MODELS.put("display_condenser", ShowpieceModels::condenser);
        MODELS.put("display_transformer", ShowpieceModels::transformer);
        MODELS.put("display_core_barrel", ShowpieceModels::coreBarrel);
        MODELS.put("display_circuit_breaker", ShowpieceModels::breaker);
    }

    // ---- small helpers
    static void bx(RenderCtx c, String s, float x0, float y0, float z0, float x1, float y1, float z1) { c.sprite(s).box(x0, y0, z0, x1, y1, z1); }
    static void cy(RenderCtx c, String s, int axis, float x, float y, float z, float r, float len, int sides) { c.sprite(s).cylinder(axis, x, y, z, r, len, sides); }
    static void co(RenderCtx c, String s, int axis, float x, float y, float z, float r0, float r1, float len, int sides) { c.sprite(s).cone(axis, x, y, z, r0, r1, len, sides); }

    // ================= 1. steam turbine rotor, 14 x 5 x 5 blocks (224 x 80 x 80 px): shaft, ten stages of blades that grow along the flow, bearings, cradles
    static void rotor(RenderCtx c, float t) {
        final float cy0 = 38, cz = 40;
        cy(c, "chrome", 0, 112, cy0, cz, 6, 216, 12);                       // shaft
        for (float x : new float[]{12, 212}) { cy(c, "chrome", 0, x, cy0, cz, 8.5f, 14, 12); cy(c, "steel_bare", 0, x + (x < 100 ? -10 : 10), cy0, cz, 5, 6, 10); }  // journals
        for (float x : new float[]{4, 220}) {                              // coupling flanges with bolt heads
            cy(c, "cast_iron", 0, x, cy0, cz, 14, 8, 16);
            for (int k = 0; k < 8; k++) { c.push().rotate(0, k * 45, x, cy0, cz); bx(c, "chrome", x - 3, cy0 + 9, cz - 1.5f, x + 3, cy0 + 12.5f, cz + 1.5f); c.pop(); }
        }
        cy(c, "steel_bare", 0, 112, cy0, cz, 10.5f, 150, 14);               // drum
        for (int i = 0; i < 10; i++) {
            float x = 36 + i * 16.2f, tip = 18 + i * 1.7f, root = 9;
            cy(c, "cast_iron", 0, x, cy0, cz, 12.5f + i * 0.5f, 3, 14);    // wheel disc
            int n = 14 + i;
            for (int k = 0; k < n; k++) {
                c.push().rotate(0, k * 360f / n + t * 0.6f + i * 7, x, cy0, cz).rotate(1, 28 - i * 2, x, 0, cz);
                bx(c, i < 5 ? "chrome" : "steel_bare", x - 3.2f, cy0 + root, cz - 1.1f, x + 3.2f, cy0 + tip, cz + 1.1f);
                bx(c, "cast_iron", x - 3.6f, cy0 + tip - 0.8f, cz - 1.4f, x + 3.6f, cy0 + tip, cz + 1.4f);   // shroud tip
                c.pop();
            }
        }
        for (float x : new float[]{34, 190}) {                              // cradles
            bx(c, "cast_iron", x - 12, 0, 14, x + 12, 8, 66);
            bx(c, "paint_dark", x - 7, 8, 26, x + 7, 22, 54);
            bx(c, "rubber_black", x - 7, 22, 30, x + 7, 24, 50);
        }
        bx(c, "warning_stripes", 20, 0, 66, 204, 1.5f, 70);
    }

    // ================= airfoil blade along +x from x=0: chord along z, thickness along y, twisting about x. Used by the wind blade and the turbine.
    static void airfoil(RenderCtx c, float len, float rootChord, float tipChord, float twistRoot, float twistTip, float cy0, float cz0, String skin, int segs, boolean redTip) {
        float seg = len / segs;
        for (int i = 0; i < segs; i++) {
            float u = (i + 0.5f) / segs, x0 = i * seg;
            float chord = rootChord + (tipChord - rootChord) * (float) Math.pow(u, 0.75);
            if (u < 0.12f) chord = rootChord * (0.55f + 0.45f * u / 0.12f) ;   // round root cylinder
            float th = Math.max(2.2f, chord * (0.30f - 0.18f * u));            // thick near the root, thin at the tip
            float tw = twistRoot + (twistTip - twistRoot) * (float) Math.pow(u, 0.6);
            String sk = redTip && i >= segs - Math.max(2, segs / 9) ? "paint_red" : skin;
            c.push().rotate(0, tw, x0, cy0, cz0);
            bx(c, sk, x0, cy0 - th * 0.5f, cz0 - chord * 0.30f, x0 + seg + 0.2f, cy0 + th * 0.5f, cz0 + chord * 0.55f);               // main body
            cy(c, sk, 0, x0 + seg / 2, cy0, cz0 - chord * 0.30f, th * 0.5f, seg + 0.2f, 8);                                              // round leading edge
            bx(c, sk, x0, cy0 - th * 0.22f, cz0 + chord * 0.55f, x0 + seg + 0.2f, cy0 + th * 0.22f, cz0 + chord * 0.70f);               // thin trailing edge
            bx(c, "carbon", x0, cy0 + th * 0.5f, cz0 - chord * 0.08f, x0 + seg + 0.2f, cy0 + th * 0.5f + 0.5f, cz0 + chord * 0.06f);       // spar cap showing on the suction side
            c.pop();
        }
    }

    // ================= 2. wind blade, 26 x 4 x 4 blocks (416 x 64 x 64 px)
    static void windBlade(RenderCtx c, float t) {
        final float cy0 = 34, cz = 30;
        cy(c, "chrome", 0, 10, cy0, cz, 15, 20, 14);                         // root ring
        for (int k = 0; k < 12; k++) { c.push().rotate(0, k * 30, 10, cy0, cz); bx(c, "steel_bare", 1, cy0 + 12.5f, cz - 1.2f, 3.5f, cy0 + 17.5f, cz + 1.2f); bx(c, "steel_bare", 16.5f, cy0 + 12.5f, cz - 1.2f, 19, cy0 + 17.5f, cz + 1.2f); c.pop(); }
        airfoil(c, 396, 30, 6, 16, -3, cy0, cz, "paint_white", 26, true);
        for (float x : new float[]{110, 280}) {                              // padded stands
            bx(c, "cast_iron", x - 10, 0, 6, x + 10, 6, 54);
            bx(c, "paint_dark", x - 8, 6, 12, x + 8, 17 - (x > 200 ? 4 : 0), 48);
            bx(c, "rubber_black", x - 8, 16 - (x > 200 ? 4 : 0), 16, x + 8, 18 - (x > 200 ? 4 : 0), 44);
        }
        bx(c, "warning_stripes", 6, 0, 56, 410, 1.5f, 62);
    }

    // ================= 3. generator stator, 8 x 5 x 5 blocks (128 x 80 x 80 px): laminated core ring, copper windings inside and at both ends, frame, terminal box
    static void stator(RenderCtx c, float t) {
        final float cy0 = 42, cz = 40; final int n = 28;
        for (int k = 0; k < n; k++) {                                        // core: ring of lamination packs
            c.push().rotate(0, k * 360f / n, 64, cy0, cz);
            bx(c, k % 2 == 0 ? "steel_bare" : "cast_iron", 22, cy0 + 24, cz - 4.6f, 106, cy0 + 36, cz + 4.6f);
            c.pop();
        }
        for (float x : new float[]{16, 112}) cy(c, "paint_dark", 0, x, cy0, cz, 36.5f, 4, 28);     // end plates (bar rings)
        for (int k = 0; k < n; k++) {                                        // windings: bars in the bore + bent end windings
            c.push().rotate(0, k * 360f / n + 6.4f, 64, cy0, cz);
            bx(c, "copper_coil", 14, cy0 + 20.5f, cz - 2, 114, cy0 + 24, cz + 2);
            bx(c, "copper_coil", 8, cy0 + 22, cz - 2.2f, 17, cy0 + 29, cz + 2.2f);
            bx(c, "copper_coil", 111, cy0 + 22, cz - 2.2f, 120, cy0 + 29, cz + 2.2f);
            c.pop();
        }
        cy(c, "copper_coil", 0, 5, cy0, cz, 28, 2, 28); cy(c, "copper_coil", 0, 123, cy0, cz, 28, 2, 28);   // connection rings
        cy(c, "cast_iron", 0, 5, cy0, cz, 22.5f, 1, 28); cy(c, "cast_iron", 0, 123, cy0, cz, 22.5f, 1, 28);
        for (float z : new float[]{cz - 33, cz + 25}) { bx(c, "paint_navy", 20, 0, z, 108, 12, z + 8); bx(c, "cast_iron", 14, 0, z - 1, 114, 3, z + 9); }   // feet
        bx(c, "paint_navy", 46, cy0 + 36, cz - 12, 82, cy0 + 40, cz + 12);                                           // terminal box
        bx(c, "paint_light", 50, cy0 + 40, cz - 9, 78, cy0 + 44.5f, cz + 9);
        for (int k = 0; k < 3; k++) cy(c, "chrome", 1, 56 + k * 8, cy0 + 40, cz, 2.2f, 7, 8);                        // bushings
        bx(c, "warning_stripes", 0, 0, 74, 128, 1.5f, 80);
    }

    // ================= 4. wind turbine, 3 x 3 x 22 blocks (48 x 352 x 48 px) with a rotor of 7.5 block blades; the rotor turns
    static void windTurbine(RenderCtx c, float t) {
        final float cx = 24, cz = 24, hub = 322;
        cy(c, "concrete", 1, cx, 2, cz, 21, 4, 20);                                   // foundation plate
        cy(c, "steel_bare", 1, cx, 7, cz, 15, 6, 16);                                 // flange
        co(c, "paint_white", 1, cx, 165, cz, 13.2f, 7.4f, 300, 18);                   // tapered tower
        for (float y : new float[]{60, 120, 190, 250}) cy(c, "steel_bare", 1, cx, y, cz, 12 - y * 0.017f + 1.4f, 1.6f, 18);   // flanges between tower sections
        bx(c, "paint_dark", cx - 4, 8, cz + 11.5f, cx + 4, 30, cz + 13.8f);          // door
        bx(c, "rubber_black", cx - 3, 8, cz + 13.8f, cx + 3, 28, cz + 14);
        bx(c, "paint_light", cx - 14, hub - 12, cz - 10, cx + 28, hub + 12, cz + 10);          // nacelle
        bx(c, "paint_white", cx - 12, hub + 12, cz - 7, cx + 24, hub + 14, cz + 7);
        bx(c, "vent_grille", cx - 16, hub - 6, cz - 6, cx - 13.9f, hub + 6, cz + 6);
        cy(c, "steel_bare", 1, cx + 2, hub + 18, cz + 4, 1, 12, 6); bx(c, "paint_dark", cx - 1, hub + 14, cz + 2, cx + 6, hub + 16, cz + 6);   // anemometer mast
        co(c, "paint_white", 0, cx + 34, hub, cz, 11, 5, 18, 14);                      // hub spinner
        co(c, "paint_white", 0, cx + 46, hub, cz, 5, 0.6f, 8, 14);
        c.push().translate(cx + 30, hub, cz).rotate(0, t * 1.3f, 0, 0, 0);
        for (int b = 0; b < 3; b++) {
            c.push().rotate(0, b * 120, 0, 0, 0).rotate(2, 90, 0, 0, 0);
            airfoil(c, 118, 17, 3.2f, 14, -2, 0, -4, "paint_white", 9, true);
            c.pop();
        }
        c.pop();
    }

    // ================= 5. shell-and-tube condenser, 11 x 4 x 4 blocks (176 x 64 x 64 px) with a cutaway that shows the tube bundle
    static void condenser(RenderCtx c, float t) {
        final float cy0 = 30, cz = 32;
        cy(c, "paint_navy", 0, 40, cy0, cz, 22, 52, 18);                             // shell, left part
        cy(c, "paint_navy", 0, 136, cy0, cz, 22, 52, 18);                            // shell, right part
        for (float x : new float[]{15, 66, 110, 161}) cy(c, "cast_iron", 0, x, cy0, cz, 24.5f, 3, 18);   // flange / tube sheet rings
        for (int r = 0; r < 4; r++) for (int k = 0; k < (r == 0 ? 1 : 6 * r); k++) {   // visible tube bundle in the cutaway
            double a = 2 * Math.PI * k / Math.max(1, 6 * r); float ox = (float) Math.cos(a) * r * 4.6f, oy = (float) Math.sin(a) * r * 4.6f;
            cy(c, "chrome", 0, 88, cy0 + oy, cz + ox, 1.5f, 46, 6);
        }
        cy(c, "grating", 0, 74, cy0, cz, 18, 2, 18); cy(c, "grating", 0, 102, cy0, cz, 18, 2, 18);        // tube support plates
        bx(c, "steel_bare", 66, cy0 - 21, cz - 21, 110, cy0 - 20, cz + 21);
        co(c, "paint_navy", 0, 6, cy0, cz, 14, 22, 12, 18); co(c, "paint_navy", 0, 170, cy0, cz, 22, 14, 12, 18);   // water box ends
        cy(c, "paint_navy", 0, 6, cy0, cz, 14, 4, 18); cy(c, "paint_navy", 0, 172, cy0, cz, 14, 4, 18);
        cy(c, "pipe_red", 1, 12, cy0 + 25, cz, 5, 24, 10); cy(c, "pipe_steel", 1, 164, cy0 + 25, cz, 5, 24, 10);   // cooling water in / out
        cy(c, "cast_iron", 1, 12, cy0 + 36, cz, 7, 3, 10); cy(c, "cast_iron", 1, 164, cy0 + 36, cz, 7, 3, 10);
        bx(c, "paint_navy", 70, cy0 + 20, cz - 14, 106, cy0 + 28, cz + 14);          // steam inlet neck from the turbine
        bx(c, "cast_iron", 66, cy0 + 28, cz - 17, 110, cy0 + 31, cz + 17);
        bx(c, "rubber_black", 72, cy0 + 31, cz - 12, 104, cy0 + 34, cz + 12);        // expansion joint
        bx(c, "cast_iron", 68, cy0 + 34, cz - 17, 108, cy0 + 37, cz + 17);
        bx(c, "paint_navy", 78, cy0 - 25, cz - 9, 98, cy0 - 18, cz + 9);              // hotwell
        cy(c, "pipe_yellow", 1, 88, cy0 - 31, cz, 4, 8, 8);
        for (float x : new float[]{28, 148}) { bx(c, "cast_iron", x - 9, 0, cz - 20, x + 9, 5, cz + 20); bx(c, "paint_dark", x - 7, 5, cz - 13, x + 7, cy0 - 17, cz + 13); }   // saddles
        c.sprite("glass").box(80, cy0 - 20.5f, cz - 20.5f, 96, cy0 + 20.5f, cz + 20.5f, 0b110000);   // cutaway side glass
    }

    // ================= 6. power transformer, 6 x 5 x 5 blocks (96 x 80 x 80 px): tank, cooling fins, conservator, bushings, fans
    static void transformer(RenderCtx c, float t) {
        bx(c, "cast_iron", 6, 0, 8, 90, 6, 72);                                      // base
        bx(c, "paint_olive", 22, 6, 18, 74, 40, 62);                                 // tank
        bx(c, "paint_olive", 19, 40, 15, 77, 44, 65);                                // cover lip
        for (int k = 0; k < 9; k++) { bx(c, "paint_olive", 10, 8, 20 + k * 4.6f, 21, 38, 21.2f + k * 4.6f); bx(c, "paint_olive", 75, 8, 20 + k * 4.6f, 86, 38, 21.2f + k * 4.6f); }   // radiator fins
        bx(c, "pipe_steel", 10, 34, 20, 21, 36, 59); bx(c, "pipe_steel", 10, 8, 20, 21, 10, 59); bx(c, "pipe_steel", 75, 34, 20, 86, 36, 59); bx(c, "pipe_steel", 75, 8, 20, 86, 10, 59);
        for (int k = 0; k < 3; k++) { cy(c, "rubber_black", 1, 31 + k * 17, 52, 28, 3, 3, 8); for (int j = 0; j < 5; j++) co(c, "paint_white", 1, 31 + k * 17, 46 + j * 5.5f, 28, 5.8f - j * 0.5f, 3.4f, 5, 10); cy(c, "chrome", 1, 31 + k * 17, 77.5f, 28, 1.3f, 5, 8); }   // HV bushings
        for (int k = 0; k < 3; k++) { for (int j = 0; j < 3; j++) co(c, "paint_light", 1, 31 + k * 17, 47 + j * 4.5f, 52, 3.6f - j * 0.4f, 2.4f, 4, 8); cy(c, "chrome", 1, 31 + k * 17, 61, 52, 1, 3, 8); }     // LV bushings
        cy(c, "paint_olive", 0, 48, 62, 40, 6.5f, 58, 12);                           // conservator
        bx(c, "pipe_steel", 46, 44, 40, 50, 56, 44);
        bx(c, "control_panel", 42, 14, 62, 62, 34, 66);                              // tap changer / control cabinet
        bx(c, "warning_stripes", 22, 6, 17.5f, 74, 8, 18);
        for (float x : new float[]{16, 80}) { cy(c, "paint_dark", 1, x, 46, 66, 7, 2, 12); for (int k = 0; k < 4; k++) { c.push().rotate(1, k * 90 + t * 12, x, 0, 66); bx(c, "carbon", x - 1, 47, 59.5f, x + 1, 47.5f, 72.5f); c.pop(); } }   // fans
    }

    // ================= reactor core barrel, 5 x 5 x 9 blocks: flanged chrome cylinder with nozzle stubs and rows of flow holes
    static void coreBarrel(RenderCtx c, float t) {
        bx(c, "cast_iron", 8, 0, 8, 72, 5, 72);
        bx(c, "warning_stripes", 8, 5, 8, 72, 7, 72);
        cy(c, "steel_bare", 1, 40, 11, 40, 26, 8, 24);
        cy(c, "chrome", 1, 40, 72, 40, 22, 116, 24);
        for (float y : new float[]{17, 52, 98}) cy(c, "steel_bare", 1, 40, y, 40, 24, 4, 24);
        cy(c, "cast_iron", 1, 40, 133, 40, 28, 6, 24);
        for (int k = 0; k < 16; k++) { c.push().rotate(1, k * 22.5f, 40, 0, 40); bx(c, "chrome", 38.5f, 136, 63, 41.5f, 139, 66); c.pop(); }
        for (int k = 0; k < 4; k++) {
            c.push().rotate(1, k * 90 + 45, 40, 0, 40);
            cy(c, "chrome", 2, 40, 112, 66, 7, 10, 16); cy(c, "paint_dark", 2, 40, 112, 71.5f, 5, 1, 16);
            c.pop();
        }
        for (int row = 0; row < 3; row++) for (int k = 0; k < 12; k++) {
            c.push().rotate(1, k * 30 + row * 15, 40, 0, 40); bx(c, "paint_dark", 38, 26 + row * 8, 61.4f, 42, 30 + row * 8, 62.4f); c.pop();
        }
    }

    // ================= circuit breaker, 5 x 3 x 6 blocks: grey tank base, three ribbed insulator columns with breaker heads
    static void breaker(RenderCtx c, float t) {
        bx(c, "cast_iron", 6, 0, 6, 74, 4, 42);
        bx(c, "paint_light", 10, 4, 10, 70, 22, 38);
        bx(c, "control_panel", 30, 7, 38, 50, 19, 39.5f);
        bx(c, "warning_stripes", 10, 4, 38, 26, 7, 38.6f);
        for (int k = 0; k < 3; k++) {
            float x = 18 + k * 22;
            cy(c, "pipe_steel", 1, x, 25, 24, 7, 6, 12);
            for (int j = 0; j < 8; j++) co(c, "paint_white", 1, x, 31 + j * 6, 24, 7.5f, 4, 6, 14);
            cy(c, "steel_bare", 1, x, 82, 24, 6, 6, 14);
            cy(c, "chrome", 2, x, 82, 24, 3, 22, 10);
            cy(c, "chrome", 1, x, 89, 24, 2, 8, 8);
        }
    }
}
