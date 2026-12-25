/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.oil;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;

public final class OilUnitModels {
    private OilUnitModels() {}

    private static final int WHITE = 0xFFE9ECEF, SILVER = 0xFFB9C2CB, ORANGE = 0xFFE8821E, YELLOW = 0xFFE7C11C, GREEN = 0xFF2E9E4F,
            BLUE = 0xFF2F7FD6, AMBERC = 0xFFD39222, DARK = 0xFF3A4047, RED = 0xFFC23A2E, CREAM = 0xFFD9D3C3;
    /** Product ordinal -> colour: crude, refined, gasoline, diesel, jet */
    public static final int[] PRODUCT = {0xFF2A241F, 0xFFD39222, 0xFFD0342C, 0xFF2E9E4F, 0xFF3B8EDB};

    /** trim of a tank by the site's building look: eave ring, roof rail, stair rail */
    public static int trim(String look) {
        return switch (look) {
            case "brick" -> 0xFF8E3B2C;
            case "concrete" -> 0xFFE8821E;
            case "glasshouse" -> 0xFF2B4FB0;
            default -> 0xFF3A4047;
        };
    }

    // ------------------------------------------------------------------ the meshes (tools/mesh/oil.py); null = draw the boxes below

    private static Mesh mesh() { return MeshDraw.pick("oil"); }

    /** from the middle of the unit, so that a big one is near on all its sides */
    private static boolean far(RenderCtx r, float w, float d) {
        r.push().translate(w / 2, 16, d / 2);
        boolean f = MeshDraw.far(r, 24 + w / 32);
        r.pop();
        return f;
    }

    /** pump coupling, turning */
    private static void coupling(RenderCtx r, Mesh m, boolean far, float x, float z, float t) {
        if (far) return;
        r.push().translate(x + 2.3f, 9, z).rotate(0, t * 40, 0, 0, 0);
        MeshDraw.part(r, m, false, "coupling");
        r.pop();
    }

    /** the two fans of an air cooler */
    private static void fans(RenderCtx r, Mesh m, boolean far, float x0, float x1, float z0, float z1, float y, float t) {
        float rad = Math.min((x1 - x0) / 4, (z1 - z0) / 2) - 2;
        for (int k = 0; k < 2; k++) {
            r.push().translate(x0 + (x1 - x0) * (k == 0 ? 0.27f : 0.73f), y + 12.6f, (z0 + z1) / 2).rotate(1, t * (k == 0 ? 33 : -29), 0, 0, 0).scale(rad / 10);
            MeshDraw.part(r, m, far, "fan");
            r.pop();
        }
    }

    /** lit screen and stack lamp of a mesh cabinet */
    private static void lampsOf(RenderCtx r, float x, float z, int lamp) {
        r.noTint().sprite("control_screen").glow(lamp == 1 || lamp == 2).box(x - 8, 12, z + 3, x + 8, 24, z + 3.6f, 8);
        r.glow(false);
        for (int i = 0; i < 3; i++) {
            boolean lit = lamp == 3 - i;
            paint(r, lit ? LAMPS[i] : 0xFF4A4F55);
            r.glow(lit).cylinder(1, x + 7.5f, 37.8f + i * 4, z, 2.1f, 3.6f, 10);
            r.glow(false);
        }
        done(r);
    }
    private static final int[] LAMPS = {0xFFE23A2E, 0xFFF2B01E, 0xFF35D35F};

    // ------------------------------------------------------------------ parts

    private static void paint(RenderCtx r, int c) { r.sprite("paint_light").tint(c); }
    private static void done(RenderCtx r) { r.noTint(); }

    /** open round shell without end caps, ringed every block so the texture never stretches */
    private static void shell(RenderCtx r, String spr, int tint, float cx, float cz, float rad, float y0, float y1, int sides) {
        r.sprite(spr).tint(tint);
        for (float y = y0; y < y1 - 0.01f; y += 16) {
            float top = Math.min(y1, y + 16);
            r.cone(1, cx, (y + top) / 2, cz, rad, rad, top - y, sides);
        }
        r.noTint();
    }

    /** dished or cone head from radius r0 at y up to r1 */
    private static void head(RenderCtx r, String spr, int tint, float cx, float cz, float y, float r0, float r1, float h, int sides) {
        r.sprite(spr).tint(tint).cone(1, cx, y + h / 2, cz, r0, r1, h, sides);
        r.noTint();
    }

    /** grated walkway ring with posts and a yellow hand rail */
    private static void deck(RenderCtx r, float cx, float cz, float rad, float y) {
        int n = Math.max(12, Math.min(32, (int) (rad / 3)));
        r.sprite("grating").cone(1, cx, y, cz, rad + 9, rad, 1.2f, n);
        paint(r, YELLOW);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            float x = cx + (float) Math.cos(a) * (rad + 8), z = cz + (float) Math.sin(a) * (rad + 8);
            r.box(x - 0.5f, y, z - 0.5f, x + 0.5f, y + 14, z + 0.5f);
        }
        r.cone(1, cx, y + 14, cz, rad + 8.6f, rad + 7.4f, 1.2f, n);
        r.cone(1, cx, y + 7, cz, rad + 8.3f, rad + 7.7f, 0.8f, n);
        done(r);
    }

    /** ladder on the front of a vessel */
    private static void ladder(RenderCtx r, float x, float z, float y0, float y1) {
        paint(r, YELLOW);
        r.box(x - 5, y0, z, x - 4, y1, z + 1.2f).box(x + 4, y0, z, x + 5, y1, z + 1.2f);
        for (float y = y0 + 4; y < y1; y += 5) r.box(x - 4, y, z, x + 4, y + 0.8f, z + 0.8f);
        done(r);
    }

    /** a tall column: concrete plinth, welded white shell with a coloured band, head, vent, decks and ladder */
    private static void column(RenderCtx r, float cx, float cz, float rad, float h, int accent, float... decks) {
        shell(r, "concrete", -1, cx, cz, rad + 3, 0, 8, 16);
        head(r, "concrete", -1, cx, cz, 8, rad + 3, rad, 0.6f, 16);
        shell(r, "paint_light", WHITE, cx, cz, rad, 8, h, 24);
        for (float y = 40; y < h - 8; y += 32) shell(r, "steel_bare", -1, cx, cz, rad + 0.6f, y, y + 2, 24);
        shell(r, "paint_light", accent, cx, cz, rad + 0.8f, h - 22, h - 10, 24);
        head(r, "paint_light", SILVER, cx, cz, h, rad, rad * 0.55f, rad * 0.35f, 24);
        head(r, "paint_light", SILVER, cx, cz, h + rad * 0.35f, rad * 0.55f, 0.1f, rad * 0.2f, 24);
        r.sprite("steel_bare").cylinder(1, cx, h + rad * 0.55f + 8, cz, 3, 16, 10).cylinder(1, cx, h + rad * 0.55f + 17, cz, 5, 2, 10);
        for (float y : decks) deck(r, cx, cz, rad, y);
        if (decks.length > 0) ladder(r, cx, cz + rad + 1, 8, decks[decks.length - 1]);
    }

    private static void pipeX(RenderCtx r, int c, float x0, float x1, float y, float z, float rad) {
        paint(r, c);
        r.cylinder(0, (x0 + x1) / 2, y, z, rad, Math.abs(x1 - x0), 8);
        r.cylinder(0, x0, y, z, rad + 1, 2, 8).cylinder(0, x1, y, z, rad + 1, 2, 8);
        done(r);
    }
    private static void pipeY(RenderCtx r, int c, float x, float z, float y0, float y1, float rad) {
        paint(r, c);
        r.cylinder(1, x, (y0 + y1) / 2, z, rad, Math.abs(y1 - y0), 8);
        r.cylinder(1, x, y0, z, rad + 1, 2, 8).cylinder(1, x, y1, z, rad + 1, 2, 8);
        done(r);
    }
    private static void pipeZ(RenderCtx r, int c, float x, float y, float z0, float z1, float rad) {
        paint(r, c);
        r.cylinder(2, x, y, (z0 + z1) / 2, rad, Math.abs(z1 - z0), 8);
        r.cylinder(2, x, y, z0, rad + 1, 2, 8).cylinder(2, x, y, z1, rad + 1, 2, 8);
        done(r);
    }

    /** lying vessel along x on two concrete saddles */
    private static void drum(RenderCtx r, int c, float x0, float x1, float y, float z, float rad) {
        paint(r, c);
        r.cone(0, (x0 + x1) / 2, y, z, rad, rad, x1 - x0, 16);
        r.cone(0, x0 - 3, y, z, rad * 0.5f, rad, 6, 16).cone(0, x1 + 3, y, z, rad, rad * 0.5f, 6, 16);
        r.cone(0, x0 - 6.5f, y, z, 0.1f, rad * 0.5f, 1, 16).cone(0, x1 + 6.5f, y, z, rad * 0.5f, 0.1f, 1, 16);
        done(r);
        for (float x : new float[]{x0 + 8, x1 - 8}) r.sprite("concrete").box(x - 4, 0, z - rad * 0.8f, x + 4, y - rad * 0.7f, z + rad * 0.8f);
        r.sprite("steel_bare").cylinder(1, (x0 + x1) / 2, y + rad + 3, z, 3, 6, 10);
    }

    /** pump with motor on a plinth; the coupling turns */
    private static void pump(RenderCtx r, float x, float z, float t, int c) {
        r.sprite("concrete").box(x - 8, 0, z - 6, x + 10, 3, z + 6);
        paint(r, c);
        r.cylinder(2, x - 2, 9, z, 5.5f, 7, 12);
        done(r);
        paint(r, DARK);
        r.cylinder(0, x + 6, 9, z, 4, 8, 10);
        done(r);
        r.push().rotate(0, t * 40, x + 1.5f, 9, z);
        r.sprite("warning_stripes").box(x + 0.5f, 6.5f, z - 2.5f, x + 2.5f, 11.5f, z + 2.5f);
        r.pop();
        r.sprite("steel_bare").cylinder(1, x - 2, 17, z, 2, 8, 8);
    }

    /** air cooler: a box on four legs with fans that turn */
    private static void cooler(RenderCtx r, float x0, float x1, float z0, float z1, float y, float t) {
        paint(r, DARK);
        for (float x : new float[]{x0, x1 - 3}) for (float z : new float[]{z0, z1 - 3}) r.box(x, 0, z, x + 3, y, z + 3);
        done(r);
        r.sprite("steel_bare").box(x0 - 1, y, z0 - 1, x1 + 1, y + 9, z1 + 1);
        r.sprite("grating").box(x0, y + 9, z0, x1, y + 9.6f, z1);
        float cz = (z0 + z1) / 2, rad = Math.min((x1 - x0) / 4, (z1 - z0) / 2) - 2;
        for (int k = 0; k < 2; k++) {
            float cx = x0 + (x1 - x0) * (k == 0 ? 0.27f : 0.73f);
            paint(r, DARK);
            r.cone(1, cx, y + 12, cz, rad + 1, rad + 1, 6, 16);
            done(r);
            r.push().rotate(1, t * (k == 0 ? 33 : -29), cx, y + 12, cz);
            paint(r, SILVER);
            r.box(cx - rad, y + 11.6f, cz - 2, cx + rad, y + 12.6f, cz + 2).box(cx - 2, y + 11.4f, cz - rad, cx + 2, y + 12.4f, cz + rad);
            done(r);
            r.pop();
            r.sprite("steel_bare").cylinder(1, cx, y + 13, cz, 2.5f, 3, 8);
        }
    }

    /** local panel at the front: cabinet with a lit screen, stack lamp, name plate in the unit's colour */
    private static void cabinet(RenderCtx r, float x, float z, int accent, int lamp) {
        r.sprite("concrete").box(x - 12, 0, z - 5, x + 12, 3, z + 5);
        paint(r, CREAM);
        r.box(x - 10, 3, z - 3, x + 10, 27, z + 3);
        done(r);
        paint(r, accent);
        r.box(x - 11, 27, z - 4, x + 11, 31, z + 4);
        done(r);
        r.sprite("control_screen").glow(lamp == 1 || lamp == 2).box(x - 8, 12, z + 3, x + 8, 24, z + 3.5f, 8);
        r.glow(false);
        r.sprite("steel_bare").box(x + 6.5f, 31, z - 1, x + 8.5f, 36, z + 1);
        int[] col = {0xFFE23A2E, 0xFFF2B01E, 0xFF35D35F};
        int[] on = {3, 2, 1};
        for (int i = 0; i < 3; i++) {
            boolean lit = lamp == on[i];
            paint(r, lit ? col[i] : 0xFF4A4F55);
            r.glow(lit).box(x + 5.5f, 36 + i * 4, z - 2, x + 9.5f, 39.6f + i * 4, z + 2);
            r.glow(false);
            done(r);
        }
    }

    /** painted frame on the ground with a concrete slab */
    private static void pad(RenderCtx r, float w, float d) {
        r.sprite("concrete").box(2, 0, 2, w - 2, 1, d - 2);
        r.sprite("warning_stripes").box(2, 1, 2, w - 2, 1.3f, 4).box(2, 1, d - 4, w - 2, 1.3f, d - 2).box(2, 1, 4, 4, 1.3f, d - 4).box(w - 4, 1, 4, w - 2, 1.3f, d - 4);
    }

    // ------------------------------------------------------------------ units

    /** 15 x 13 x 24: atmospheric and vacuum columns, fired heater with stack, air cooler, desalter drum, pumps */
    public static void crude(RenderCtx r, float t, int lamp) {
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 240, 208);
            MeshDraw.part(r, m, far, "crude");
            for (float x : new float[]{166, 196}) {
                r.noTint().sprite("carbon").box(x, 30, 176, x + 20, 48, 177);
                r.sprite(lamp == 1 ? "flame" : "carbon").glow(lamp == 1).box(x + 3, 33, 177, x + 17, 45, 177.6f, 8);
                r.glow(false);
            }
            fans(r, m, far, 92, 148, 96, 136, 78, t);
            coupling(r, m, far, 128, 186, t);
            coupling(r, m, far, 156, 186, t);
            lampsOf(r, 40, 194, lamp);
            return;
        }
        pad(r, 240, 208);
        column(r, 56, 64, 26, 340, ORANGE, 96, 184, 272, 340);
        column(r, 128, 56, 18, 240, ORANGE, 112, 240);
        // fired heater on the right: legs, brick box, hood, banded stack
        paint(r, DARK);
        for (float x : new float[]{162, 218}) for (float z : new float[]{116, 168}) r.box(x, 0, z, x + 5, 16, z + 5);
        done(r);
        r.sprite("firebrick").box(160, 16, 112, 224, 72, 176);
        r.sprite("steel_bare").box(159, 70, 111, 225, 74, 177).box(159, 16, 111, 225, 19, 177);
        for (float x : new float[]{160, 190, 220}) r.box(x, 16, 176, x + 4, 72, 177.5f);
        head(r, "firebrick", -1, 192, 144, 74, 40, 14, 22, 4);
        shell(r, "paint_light", WHITE, 192, 144, 11, 92, 288, 14);
        for (float y : new float[]{228, 260}) shell(r, "paint_light", RED, 192, 144, 11.6f, y, y + 14, 14);
        shell(r, "steel_bare", -1, 192, 144, 12.5f, 286, 292, 14);
        deck(r, 192, 144, 11, 200);
        for (float x : new float[]{166, 196}) {
            r.sprite("carbon").box(x, 30, 176, x + 20, 48, 177);
            r.sprite(lamp == 1 ? "flame" : "carbon").glow(lamp == 1).box(x + 3, 33, 177, x + 17, 45, 177.6f, 8);
            r.glow(false);
        }
        // desalter drum, cooler, piping
        drum(r, SILVER, 24, 104, 26, 160, 17);
        cooler(r, 92, 148, 96, 136, 78, t);
        pipeX(r, SILVER, 82, 128, 300, 64, 5);
        pipeY(r, SILVER, 128, 64, 252, 300, 5);
        pipeY(r, SILVER, 56, 64, 358, 372, 4);
        pipeZ(r, SILVER, 128, 92, 56, 116, 5);
        pipeX(r, ORANGE, 82, 112, 176, 70, 3.5f);
        pipeY(r, ORANGE, 112, 70, 20, 176, 3.5f);
        pipeZ(r, ORANGE, 112, 20, 70, 178, 3.5f);
        pipeX(r, ORANGE, 112, 160, 40, 150, 3.5f);
        pipeX(r, YELLOW, 82, 110, 232, 58, 3);
        pipeX(r, DARK, 110, 162, 12, 188, 4);
        pipeY(r, DARK, 224, 60, 0, 150, 3);
        pipeX(r, DARK, 146, 224, 150, 60, 3);
        pipeZ(r, DARK, 224, 60, 60, 112, 3);
        pump(r, 128, 186, t, ORANGE);
        pump(r, 154, 186, t, ORANGE);
        pipeZ(r, AMBERC, 200, 24, 0, 208, 5);
        cabinet(r, 40, 194, ORANGE, lamp);
    }

    /** 13 x 11 x 20: cat cracker - regenerator on legs, tall reactor, sloped riser, cyclone stack, air blower */
    public static void gasoline(RenderCtx r, float t, int lamp) {
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 208, 176);
            MeshDraw.part(r, m, far, "gasoline");
            r.push().translate(148, 19, 149.6f).rotate(2, t * 24, 0, 0, 0);
            MeshDraw.part(r, m, far, "wheel");
            r.pop();
            coupling(r, m, far, 108, 162, t);
            lampsOf(r, 36, 158, lamp);
            return;
        }
        pad(r, 208, 176);
        paint(r, DARK);
        for (float x : new float[]{26, 82}) for (float z : new float[]{42, 98}) {
            r.box(x, 0, z, x + 5, 70, z + 5);
        }
        r.box(26, 34, 42, 31, 37, 103).box(82, 34, 42, 87, 37, 103).box(26, 34, 42, 87, 37, 47).box(26, 34, 98, 87, 37, 103);
        done(r);
        // regenerator: cone bottom, fat shell, dome
        head(r, "rust", -1, 56, 72, 40, 10, 37, 30, 28);
        shell(r, "paint_light", CREAM, 56, 72, 37, 70, 176, 28);
        for (float y : new float[]{86, 160}) shell(r, "steel_bare", -1, 56, 72, 37.8f, y, y + 3, 28);
        shell(r, "paint_light", RED, 56, 72, 37.6f, 118, 132, 28);
        head(r, "paint_light", SILVER, 56, 72, 176, 37, 24, 14, 28);
        head(r, "paint_light", SILVER, 56, 72, 190, 24, 0.1f, 6, 28);
        deck(r, 56, 72, 37, 108);
        ladder(r, 56, 110, 0, 108);
        // cyclones and flue stack on top
        for (float x : new float[]{40, 72}) {
            head(r, "steel_bare", -1, x, 72, 196, 2, 9, 18, 12);
            shell(r, "steel_bare", -1, x, 72, 9, 214, 232, 12);
            head(r, "steel_bare", -1, x, 72, 232, 9, 0.1f, 4, 12);
        }
        pipeX(r, SILVER, 40, 72, 240, 72, 3);
        pipeY(r, DARK, 56, 72, 196, 300, 6);
        shell(r, "steel_bare", -1, 56, 72, 8, 298, 308, 12);
        column(r, 144, 56, 21, 272, RED, 144, 224);
        // sloped riser from the foot of the reactor into the regenerator
        r.push().rotate(2, 36, 140, 40, 72);
        paint(r, RED);
        r.cylinder(1, 140, 88, 72, 7, 96, 12);
        done(r);
        r.pop();
        pipeX(r, SILVER, 93, 123, 160, 66, 7);
        pipeY(r, SILVER, 144, 56, 290, 312, 4);
        pipeX(r, SILVER, 144, 190, 312, 56, 4);
        pipeY(r, SILVER, 190, 56, 40, 312, 4);
        pipeZ(r, SILVER, 190, 40, 56, 116, 4);
        // air blower with a turning wheel
        r.sprite("concrete").box(128, 0, 112, 192, 4, 156);
        paint(r, RED);
        r.box(132, 4, 118, 164, 34, 150);
        done(r);
        paint(r, DARK);
        r.cylinder(0, 174, 20, 134, 12, 22, 14);
        done(r);
        r.sprite("carbon").box(137, 8, 150, 159, 30, 150.6f, 8);
        r.push().rotate(2, t * 24, 148, 19, 151);
        paint(r, SILVER);
        r.box(139, 17.5f, 150.6f, 157, 20.5f, 151.6f).box(146.5f, 10, 150.6f, 149.5f, 28, 151.6f);
        done(r);
        r.pop();
        pipeY(r, SILVER, 148, 126, 34, 58, 6);
        pipeX(r, SILVER, 90, 148, 58, 126, 6);
        pipeZ(r, SILVER, 90, 58, 92, 126, 6);
        pump(r, 110, 162, t, RED);
        pipeZ(r, RED, 168, 24, 0, 176, 5);
        cabinet(r, 36, 158, RED, lamp);
    }

    /** 13 x 11 x 16: hydrotreater - two reactors, separator drum, open compressor shed with a working piston set */
    public static void diesel(RenderCtx r, float t, int lamp) {
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 208, 176);
            MeshDraw.part(r, m, far, "diesel");
            for (int i = 0; i < 3; i++) {
                float x = 140 + i * 16, up = (float) Math.sin(t * 0.55f + i * 2.1f) * 4;
                MeshDraw.moved(r, m, far, "cylinder", x, 20.6f, 124);
                MeshDraw.moved(r, m, far, "piston", x, 25 + up, 124);
            }
            r.push().translate(160, 24, 146).rotate(2, t * 20, 0, 0, 0);
            MeshDraw.part(r, m, far, "flywheel");
            r.pop();
            fans(r, m, far, 132, 190, 20, 74, 84, t);
            coupling(r, m, far, 94, 140, t);
            lampsOf(r, 32, 164, lamp);
            return;
        }
        pad(r, 208, 176);
        column(r, 45, 51, 23, 176, GREEN, 96, 176);
        column(r, 112, 51, 23, 208, GREEN, 96, 208);
        pipeX(r, SILVER, 45, 112, 236, 51, 5);
        pipeY(r, SILVER, 45, 51, 194, 236, 5);
        pipeY(r, SILVER, 112, 51, 226, 236, 5);
        pipeX(r, GREEN, 68, 89, 64, 51, 4);
        drum(r, SILVER, 24, 88, 24, 140, 15);
        // compressor shed, open to the front: flywheel and three pistons
        r.sprite("concrete").box(128, 0, 96, 192, 4, 160);
        paint(r, DARK);
        for (float x : new float[]{128, 188}) for (float z : new float[]{96, 156}) r.box(x, 4, z, x + 4, 62, z + 4);
        done(r);
        r.sprite("steel_bare").box(128, 4, 96, 192, 50, 98);
        paint(r, GREEN);
        r.box(125, 60, 93, 195, 66, 163);
        r.box(132, 4, 108, 184, 20, 140);
        done(r);
        for (int i = 0; i < 3; i++) {
            float x = 140 + i * 16, up = (float) Math.sin(t * 0.55f + i * 2.1f) * 4;
            r.sprite("steel_bare").cylinder(1, x, 26, 124, 6, 12, 10);
            r.sprite("steel_bare").cylinder(1, x, 35, 124, 2, 10, 8);
            r.sprite("paint_red").cylinder(1, x, 38 + up, 124, 4, 10, 10);
            r.sprite("steel_bare").cylinder(1, x, 47 + up, 124, 1.5f, 10, 8);
        }
        r.sprite("steel_bare").cylinder(2, 160, 19, 142, 3, 6, 8).box(158, 18, 143, 162, 26, 145);
        r.push().rotate(2, t * 20, 160, 24, 146);
        paint(r, DARK);
        r.cylinder(2, 160, 24, 146, 14, 4, 16);
        done(r);
        paint(r, YELLOW);
        r.box(147, 22.5f, 148, 173, 25.5f, 148.8f).box(158.5f, 11, 148, 161.5f, 37, 148.8f);
        done(r);
        r.pop();
        cooler(r, 132, 190, 20, 74, 84, t);
        pipeY(r, SILVER, 176, 90, 4, 92, 4);
        pipeX(r, SILVER, 135, 176, 92, 68, 4);
        pipeZ(r, GREEN, 112, 8, 74, 164, 4);
        pipeX(r, GREEN, 56, 112, 8, 164, 4);
        pump(r, 106, 140, t, GREEN);
        pipeZ(r, GREEN, 168, 24, 0, 176, 5);
        cabinet(r, 32, 164, GREEN, lamp);
    }

    /** 11 x 11 x 18: fractionator, hydrogen ball on legs, treating drum */
    public static void jet(RenderCtx r, float t, int lamp) {
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 176, 176);
            MeshDraw.part(r, m, far, "jet");
            coupling(r, m, far, 100, 154, t);
            coupling(r, m, far, 148, 154, t);
            lampsOf(r, 36, 158, lamp);
            return;
        }
        pad(r, 176, 176);
        column(r, 48, 48, 22, 240, BLUE, 80, 160, 240);
        float cx = 120, cz = 56, cy = 76, R = 34;
        paint(r, DARK);
        for (float x : new float[]{-24, 20}) for (float z : new float[]{-24, 20}) r.box(cx + x, 0, cz + z, cx + x + 4, cy, cz + z + 4);
        done(r);
        for (int i = 0; i < 12; i++) {
            float a0 = (float) Math.PI * i / 12, a1 = (float) Math.PI * (i + 1) / 12;
            float r0 = R * (float) Math.sin(a0) + 0.1f, r1 = R * (float) Math.sin(a1) + 0.1f;
            float y0 = cy - R * (float) Math.cos(a0), y1 = cy - R * (float) Math.cos(a1);
            head(r, "paint_light", i == 5 || i == 6 ? BLUE : WHITE, cx, cz, y0, r0, r1, y1 - y0, 24);
        }
        deck(r, cx, cz, R, cy);
        r.sprite("steel_bare").cylinder(1, cx, cy + R + 5, cz, 3, 10, 10);
        pipeY(r, SILVER, cx, cz, cy + R + 8, cy + R + 40, 3.5f);
        pipeX(r, SILVER, 70, cx, cy + R + 40, cz, 3.5f);
        drum(r, SILVER, 40, 128, 26, 122, 16);
        pipeY(r, BLUE, 48, 48, 258, 284, 4);
        pipeX(r, BLUE, 48, 160, 284, 48, 4);
        pipeY(r, BLUE, 160, 48, 12, 284, 4);
        pipeZ(r, BLUE, 160, 12, 48, 150, 4);
        pipeX(r, BLUE, 132, 160, 12, 122, 4);
        pipeZ(r, SILVER, 64, 50, 68, 122, 4);
        pump(r, 104, 154, t, BLUE);
        pump(r, 138, 154, t, BLUE);
        pipeZ(r, BLUE, 136, 24, 0, 176, 5);
        cabinet(r, 36, 158, BLUE, lamp);
    }

    /** 7 x 5 x 5: filling gantry with three heads over drums moving along a roller table */
    public static void filler(RenderCtx r, float t, int lamp) {
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 112, 80);
            MeshDraw.part(r, m, far, "filler");
            for (float x = 6; x < 108; x += 7) {
                r.push().translate(x, 9, 47).rotate(2, t * 12, 0, 0, 0);
                MeshDraw.part(r, m, far, "roller");
                r.pop();
            }
            float go = (t % 60) < 20 ? (t % 60) / 20f * 30 : 0;
            for (int i = -1; i < 3; i++) {
                float x = 24 + i * 30 + go;
                if (x >= 10 && x <= 102) { r.push().translate(x, 11.2f, 47); MeshDraw.part(r, m, far, "barrel", 0xFF3F74B5, false); r.pop(); }
            }
            float down = (t % 60) >= 24 && lamp == 1 ? 8 : 0;
            for (int i = 0; i < 3; i++) MeshDraw.moved(r, m, far, "spout", 24 + i * 30, 52 - down, 47);
            lampsOf(r, 96, 72, lamp);
            return;
        }
        pad(r, 112, 80);
        paint(r, SILVER);
        r.box(4, 0, 19, 12, 62, 29).box(100, 0, 19, 108, 62, 29).box(4, 56, 19, 108, 64, 29);
        done(r);
        pipeX(r, SILVER, 6, 106, 70, 24, 4);
        pipeY(r, SILVER, 8, 12, 0, 70, 3);
        pipeZ(r, SILVER, 8, 70, 12, 24, 3);
        // roller table
        paint(r, DARK);
        for (float x : new float[]{6, 38, 70, 102}) r.box(x, 0, 34, x + 4, 8, 37).box(x, 0, 57, x + 4, 8, 60);
        r.box(2, 8, 33, 110, 11, 36).box(2, 8, 58, 110, 11, 61);
        done(r);
        for (float x = 6; x < 108; x += 7) {
            r.push().rotate(2, t * 12, x, 9, 47);
            r.sprite("steel_bare").cylinder(2, x, 9, 47, 2, 22, 6);
            r.pop();
        }
        // drums stop under the heads, then move on
        float move = (t % 60) < 20 ? (t % 60) / 20f * 30 : 0;
        for (int i = -1; i < 3; i++) {
            float x = 24 + i * 30 + move;
            if (x < 10 || x > 102) continue;
            paint(r, SILVER);
            r.cylinder(1, x, 23, 47, 8.5f, 24, 14);
            done(r);
            r.sprite("steel_bare").cylinder(1, x, 17, 47, 9, 1.4f, 14).cylinder(1, x, 29, 47, 9, 1.4f, 14).cylinder(1, x, 35.5f, 47, 8, 1, 14);
        }
        float drop = (t % 60) >= 24 && lamp == 1 ? 8 : 0;
        for (int i = 0; i < 3; i++) {
            float x = 24 + i * 30;
            pipeZ(r, SILVER, x, 66, 24, 47, 2.5f);
            pipeY(r, SILVER, x, 47, 52, 66, 2.5f);
            r.sprite("paint_red").cylinder(1, x, 55, 47, 4, 5, 8);
            r.sprite("steel_bare").cylinder(1, x, 48 - drop, 47, 1.6f, 9, 8);
        }
        pipeZ(r, SILVER, 56, 70, 0, 24, 5);
        cabinet(r, 96, 72, SILVER, lamp);
    }

    // ------------------------------------------------------------------ tank

    /** 15 x 15 x 13: welded white tank with a product band, sight gauge on the front, spiral stair and railed roof */
    public static void tank(RenderCtx r, float fill, int product, String look) {
        float cx = 120, cz = 120, R = 106, H = 168;
        int c = product < 0 ? SILVER : PRODUCT[product % PRODUCT.length];
        Mesh m = mesh();
        if (m != null) {
            boolean far = far(r, 240, 240);
            MeshDraw.part(r, m, far, "tank");
            MeshDraw.part(r, m, far, "tank_colour", c, false);
            MeshDraw.part(r, m, far, "tank_trim", trim(look), false);
            level(r, cx + 52, cz + (float) Math.sqrt(R * R - 52 * 52) + 1, 16, 112, fill, c);
            return;
        }
        shell(r, "concrete", -1, cx, cz, R + 6, 0, 8, 40);
        head(r, "concrete", -1, cx, cz, 8, R + 6, R, 0.6f, 40);
        shell(r, "paint_light", WHITE, cx, cz, R, 8, H, 40);
        for (float y = 39; y < H; y += 32) shell(r, "steel_bare", -1, cx, cz, R + 0.7f, y, y + 1.6f, 40);
        shell(r, "paint_light", c, cx, cz, R + 0.9f, 118, 144, 40);
        shell(r, "paint_light", trim(look), cx, cz, R + 2, H - 6, H + 3, 40);
        head(r, "paint_light", SILVER, cx, cz, H, R, R * 0.6f, 16, 40);
        head(r, "paint_light", SILVER, cx, cz, H + 16, R * 0.6f, 0.1f, 10, 40);
        shell(r, "paint_light", c, cx, cz, 16, H + 22, H + 32, 16);
        head(r, "paint_light", c, cx, cz, H + 32, 16, 0.1f, 6, 16);
        // roof rail
        paint(r, trim(look));
        for (int i = 0; i < 32; i++) {
            double a = 2 * Math.PI * i / 32;
            float x = cx + (float) Math.cos(a) * (R - 2), z = cz + (float) Math.sin(a) * (R - 2);
            r.box(x - 0.7f, H + 1, z - 0.7f, x + 0.7f, H + 17, z + 0.7f);
        }
        r.cone(1, cx, H + 16.5f, cz, R - 1, R - 3, 1.4f, 32);
        done(r);
        // spiral stair up the side, from the front right to the roof
        for (int i = 0; i < 34; i++) {
            float deg = 62 - i * 3.6f, y = 4 + i * 5f;
            r.push().rotate(1, -deg, cx, y, cz);
            r.sprite("grating").box(cx + R, y, cz - 5, cx + R + 11, y + 1.4f, cz + 5);
            paint(r, YELLOW);
            r.box(cx + R + 9.6f, y, cz - 0.6f, cx + R + 10.8f, y + 15, cz + 0.6f).box(cx + R + 9.4f, y + 14, cz - 5, cx + R + 11, y + 15.2f, cz + 5);
            done(r);
            r.pop();
        }
        // thin level gauge: a glass tube with its column, level marks
        float y0 = 16, y1 = 112, gx = cx + 52, z = cz + (float) Math.sqrt(R * R - 52 * 52) + 1;
        paint(r, DARK);
        r.box(gx - 4, y0 - 2, z - 3, gx + 4, y0, z + 3).box(gx - 4, y1, z - 3, gx + 4, y1 + 2, z + 3);
        r.box(gx - 3, y0, z - 2, gx - 2, y1, z + 1.6f).box(gx + 2, y0, z - 2, gx + 3, y1, z + 1.6f);
        done(r);
        level(r, gx, z, y0, y1, fill, c);
        paint(r, WHITE);
        for (int i = 0; i <= 4; i++) {
            float y = y0 + (y1 - y0) * i / 4f;
            r.box(gx + 3, y - 0.6f, z - 1, gx + 8, y + 0.6f, z + 2);
        }
        done(r);
        // product label
        paint(r, DARK);
        r.box(cx - 30, 119, cz + R - 3, cx + 30, 143, cz + R + 2.4f);
        done(r);
        // outlet with its valve at the front, inlet and outlet line out to the right edge of the spot
        float front = cz + R;
        pipeZ(r, c, 66, 16, front - 30, front + 6, 6);
        r.sprite("paint_red").cylinder(1, 66, 28, front + 1, 6, 1.6f, 12).cylinder(1, 66, 24, front + 1, 1.4f, 8, 8);
        pipeX(r, SILVER, cx + R - 4, 240, 24, cz, 5);
        r.sprite("paint_red").cylinder(1, cx + R + 6, 34, cz, 5, 1.6f, 12).cylinder(1, cx + R + 6, 30, cz, 1.4f, 8, 8);
    }

    /** the glowing column in the level gauge */
    private static void level(RenderCtx r, float gx, float z, float y0, float y1, float fill, int c) {
        if (fill > 0.002f) {
            paint(r, c == PRODUCT[0] ? 0xFF6B5A48 : c);
            r.glow(true).box(gx - 2, y0, z - 1, gx + 2, y0 + (y1 - y0) * Math.min(1, fill), z + 1.8f, 8);
            r.glow(false);
            done(r);
        }
    }

    // ------------------------------------------------------------------ for tools/looks: running, as seen in the game

    public static void showCrude(RenderCtx r) { crude(r, 7, 1); }
    public static void showGasoline(RenderCtx r) { gasoline(r, 7, 1); }
    public static void showDiesel(RenderCtx r) { diesel(r, 7, 1); }
    public static void showJet(RenderCtx r) { jet(r, 7, 1); }
    public static void showFiller(RenderCtx r) { filler(r, 30, 1); }
    public static void showTank(RenderCtx r) { tank(r, 0.65f, 4, "steelworks"); }
}
