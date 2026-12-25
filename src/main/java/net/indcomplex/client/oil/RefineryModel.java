/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.oil;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.RefineryBlockEntity;

/**
 * Real-size crude refinery on a 7 x 6 m pad (112 x 96 px, front at z = 96, 12 m tall): atmospheric distillation column with platforms, ladder and
 * overhead line, a stripper, a fired heater with stack and glowing sight window, two horizontal bullet tanks, an air-cooled condenser with spinning
 * fans, a pipe rack, a control cabin and a tall flare stack that burns a flame (bigger and brighter while the plant runs).
 */
public final class RefineryModel implements MachineModel {
    @Override public net.minecraft.sounds.SoundEvent loopSound() { return Oil.REFINERY_LOOP.get(); }
    @Override public int effect() { return 2; }

    static void railing(RenderCtx r, float cx, float y, float cz, float rad, int n) {
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, am = (a0 + a1) / 2;
            float x = cx + (float) Math.cos(a0) * rad, z = cz + (float) Math.sin(a0) * rad;
            r.sprite("paint_yellow").box(x - 0.4f, y, z - 0.4f, x + 0.4f, y + 6.5f, z + 0.4f);
            float mx = cx + (float) Math.cos(am) * rad, mz = cz + (float) Math.sin(am) * rad;
            float len = (float) (2 * rad * Math.sin(Math.PI / n));
            r.push().rotate(1, (float) -Math.toDegrees(am) - 90 + 180, mx, y, mz).sprite("paint_yellow")
                    .box(mx - len / 2 - 0.2f, y + 6, mz - 0.3f, mx + len / 2 + 0.2f, y + 6.6f, mz + 0.3f).pop();
        }
    }
    static void platform(RenderCtx r, float cx, float y, float cz, float rad) {
        r.sprite("grating").cylinder(1, cx, y, cz, rad, 1.4f, 16);
        r.sprite("paint_dark").cylinder(1, cx, y - 1.2f, cz, rad - 0.5f, 1, 16);
        railing(r, cx, y + 0.7f, cz, rad - 0.4f, 12);
    }
    static void ladder(RenderCtx r, float x, float z, float y0, float y1) {
        r.sprite("steel_bare").box(x - 1.6f, y0, z - 0.3f, x - 1.2f, y1, z + 0.3f).box(x + 1.2f, y0, z - 0.3f, x + 1.6f, y1, z + 0.3f);
        for (float y = y0 + 3; y < y1; y += 3) r.sprite("steel_bare").box(x - 1.4f, y, z - 0.3f, x + 1.4f, y + 0.5f, z + 0.3f);
        for (float y = y0 + 18; y < y1; y += 16) r.sprite("steel_bare").box(x - 2.4f, y, z - 0.4f, x + 2.4f, y + 0.4f, z + 0.4f);
    }
    static void pipeH(RenderCtx r, String spr, float x0, float y, float z0, float x1, float z1, float rad) {
        if (Math.abs(x1 - x0) > 0.01f) r.sprite(spr).cylinder(0, (x0 + x1) / 2, y, z0, rad, Math.abs(x1 - x0) + rad, 8);
        if (Math.abs(z1 - z0) > 0.01f) r.sprite(spr).cylinder(2, x1, y, (z0 + z1) / 2, rad, Math.abs(z1 - z0) + rad, 8);
    }
    static void pipeV(RenderCtx r, String spr, float x, float z, float y0, float y1, float rad) { r.sprite(spr).cylinder(1, x, (y0 + y1) / 2, z, rad, y1 - y0, 8); }

    static void bullet(RenderCtx r, String spr, float x0, float x1, float y, float z, float rad) {
        float len = x1 - x0, cx = (x0 + x1) / 2;
        r.sprite(spr).cylinder(0, cx, y, z, rad, len - 6, 18);
        r.sprite(spr).cone(0, x0 + 2, y, z, rad * 0.45f, rad, 4, 18).cone(0, x1 - 2, y, z, rad, rad * 0.45f, 4, 18);
        r.sprite("steel_bare").cylinder(0, x0 + 0.4f, y, z, rad * 0.45f, 1, 12).cylinder(0, x1 - 0.4f, y, z, rad * 0.45f, 1, 12);
        for (float sx : new float[]{x0 + len * 0.22f, x1 - len * 0.22f}) {
            r.sprite("concrete").box(sx - 2.5f, 2, z - rad * 0.9f, sx + 2.5f, y - rad * 0.55f, z + rad * 0.9f);
            r.sprite("steel_bare").box(sx - 1.2f, y - rad - 0.3f, z - rad * 0.8f, sx + 1.2f, y - rad * 0.4f, z + rad * 0.8f);
        }
        r.sprite("paint_red").box(cx - 2, y + rad - 0.3f, z - 2, cx + 2, y + rad + 2.4f, z + 2);              // manway
        r.sprite("steel_bare").box(cx - 0.5f, y + rad + 2.4f, z - 0.5f, cx + 0.5f, y + rad + 6, z + 0.5f);       // vent
    }

    private static void flare(RenderCtx r, float time, boolean on) {
        float fx0 = 8, fz0 = 9;
        // the flare flame: crossed quads, flickering height; bigger and glowing while the plant runs
        float flick = 0.75f + 0.25f * (float) Math.sin(time * 0.9f) + 0.15f * (float) Math.sin(time * 2.3f + 1);
        float big = (on ? 15f : 6.5f) * flick;
        r.glow(true).sprite("flame");
        for (int k = 0; k < 3; k++) r.push().rotate(1, k * 60 + (float) Math.sin(time * 0.2f) * 6, fx0, 196, fz0).box(fx0 - 5, 196, fz0 - 0.05f, fx0 + 5, 196 + big, fz0 + 0.05f, 4 | 8).pop();
        r.glow(false);
    }

    @Override
    public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
        if (!(be0 instanceof RefineryBlockEntity be)) return;
        float sp = be.speed;
        float ph = be.phase + sp * pt;
        float time = (be.clientTicks + pt);
        boolean on = sp > 0.3f;
        Mesh m = MeshDraw.pick("oil");
        if (m != null) {
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, m, far, "ref");
            for (int k = 0; k < 2; k++) {
                r.push().translate(80 + k * 16, 43, 61.5f).rotate(1, ph * (k == 0 ? 36 : -31), 0, 0, 0).scale(0.66f);
                MeshDraw.part(r, m, far, "fan");
                r.pop();
            }
            r.sprite(on ? "flame" : "carbon").glow(on).box(90, 13, 40.5f, 98, 23, 40.8f).glow(false);
            r.sprite("control_screen").glow(true).box(93, 11, 94.4f, 99, 20, 94.7f, 8).box(101, 11, 94.4f, 107, 20, 94.7f, 8).glow(false);
            flare(r, time, on);
            return;
        }
        // ------------------------------------------------------------ pad with containment curb
        r.sprite("concrete").box(0, 0, 0, 112, 2, 96, 0b111110);
        r.sprite("warning_stripes").box(0, 2, 0, 112, 2.1f, 1.2f, 2).box(0, 2, 94.8f, 112, 2.1f, 96, 2).box(0, 2, 1.2f, 1.2f, 2.1f, 94.8f, 2).box(110.8f, 2, 1.2f, 112, 2.1f, 94.8f, 2);
        r.sprite("concrete").box(0, 2, 0, 112, 5, 1.5f).box(0, 2, 0, 1.5f, 5, 96).box(110.5f, 2, 0, 112, 5, 96);
        // ------------------------------------------------------------ main distillation column (r 11, to y 150)
        float cx = 28, cz = 32, cr = 11;
        r.sprite("concrete").cylinder(1, cx, 4, cz, 13.5f, 4, 18);
        r.sprite("oil_tank_grey").cylinder(1, cx, 80, cz, cr, 148, 20);
        for (float y : new float[]{26, 52, 78, 104, 130}) r.sprite("steel_bare").cylinder(1, cx, y, cz, cr + 0.5f, 1.5f, 20);       // weld bands
        r.sprite("oil_tank_grey").cone(1, cx, 156, cz, cr, 4, 12, 20);                                                         // dished head
        r.sprite("steel_bare").cylinder(1, cx, 165, cz, 3.2f, 6, 10).cylinder(1, cx, 169, cz, 4, 2, 10);
        for (float y : new float[]{34, 76, 118}) platform(r, cx, y, cz, cr + 5);
        platform(r, cx, 156, cz, 7);
        ladder(r, cx + cr + 3, cz + 8, 6, 156);
        for (float y : new float[]{34, 76, 118}) r.sprite("steel_bare").box(cx + cr + 1, y - 1, cz + 6, cx + cr + 6, y, cz + 10);
        // side draws (naphtha, kerosene, diesel) to the stripper, overhead vapor line to the condensers, bottoms line to the pumps
        pipeH(r, "pipe_steel", cx + cr, 62, cz - 4, 56, cz - 4, 1.8f); pipeH(r, "pipe_yellow", cx + cr, 96, cz, 56, cz, 1.8f); pipeH(r, "pipe_red", cx + cr, 126, cz + 4, 56, cz + 4, 1.8f);
        pipeV(r, "pipe_steel", cx, cz, 168, 186, 1.6f); pipeH(r, "pipe_steel", cx, 186, cz, 62, cz, 2.2f); pipeV(r, "pipe_steel", 62, cz, 150, 186, 2.2f);
        pipeV(r, "pipe_steel", cx - 6, cz + 12, 6, 12, 2f); pipeH(r, "pipe_red", cx - 6, 8, cz + 12, cx - 6, 74, 2f);
        // ------------------------------------------------------------ stripper column
        float sx = 56, sz = 20;
        r.sprite("oil_tank_white").cylinder(1, sx, 58, sz, 6, 112, 16);
        r.sprite("steel_bare").cylinder(1, sx, 40, sz, 6.5f, 1.2f, 16).cylinder(1, sx, 80, sz, 6.5f, 1.2f, 16);
        r.sprite("oil_tank_white").cone(1, sx, 117, sz, 6, 2.5f, 8, 16);
        platform(r, sx, 70, sz, 9);
        ladder(r, sx, sz + 6.5f, 4, 70);
        r.sprite("concrete").cylinder(1, sx, 3, sz, 8, 2, 14);
        // ------------------------------------------------------------ fired heater with stack, sight window and flame
        float hx = 94, hz = 28;
        r.sprite("firebrick").cylinder(1, hx, 30, hz, 12, 56, 20);
        r.sprite("rust").cylinder(1, hx, 6, hz, 13, 4, 20);
        for (float y : new float[]{14, 30, 46}) r.sprite("steel_bare").cylinder(1, hx, y, hz, 12.4f, 1.2f, 20);
        r.sprite("firebrick").cone(1, hx, 62, hz, 12, 4.5f, 12, 20);
        r.sprite("firebrick").cylinder(1, hx, 100, hz, 4.4f, 70, 14);
        r.sprite("steel_bare").cylinder(1, hx, 136, hz, 4.8f, 2, 14);
        r.sprite("rust").cylinder(1, hx, 70, hz, 5, 2, 14).cylinder(1, hx, 120, hz, 5, 2, 14);
        r.sprite("paint_dark").box(hx - 5, 12, hz + 11.2f, hx + 5, 24, hz + 12.6f);
        r.sprite(on ? "flame" : "carbon").glow(on).box(hx - 3.4f, 14, hz + 12.5f, hx + 3.4f, 22, hz + 12.9f).glow(false);
        r.sprite("glass").box(hx - 3.4f, 14, hz + 12.9f, hx + 3.4f, 22, hz + 13.1f);
        r.sprite("pipe_red").box(hx - 14, 18, hz - 3, hx - 11, 21, hz + 3);
        pipeH(r, "pipe_red", 62, 18, 38, hx - 12, 38, 1.8f);
        // ------------------------------------------------------------ pipe rack along z with pipes and a pump skid
        for (float z : new float[]{44, 60, 76}) {
            r.sprite("paint_blue").box(46, 2, z - 1, 48, 30, z + 1).box(66, 2, z - 1, 68, 30, z + 1).box(45, 28, z - 1, 69, 30, z + 1);
        }
        for (int i = 0; i < 4; i++) {
            String spr = i == 0 ? "pipe_steel" : i == 1 ? "pipe_yellow" : i == 2 ? "pipe_red" : "pipe_steel";
            r.sprite(spr).cylinder(2, 49 + i * 5.2f, 31.6f, 60, 1.7f, 36, 8);
        }
        pipeV(r, "pipe_yellow", 54.4f, 40, 2, 31, 1.7f);
        r.sprite("paint_red").box(36, 2, 52, 43, 7, 61).cylinder(0, 39.5f, 5, 48.5f, 3.2f, 8, 10);                     // transfer pump + motor
        r.sprite("paint_navy").cylinder(2, 39.5f, 7.5f, 66, 3.2f, 12, 10).box(36, 2, 59, 43, 4, 74);
        // ------------------------------------------------------------ horizontal bullet tanks (crude feed + fuel storage)
        bullet(r, "oil_tank_white", 6, 52, 12, 84, 9);
        bullet(r, "oil_tank_red", 60, 100, 12, 84, 8.2f);
        pipeH(r, "pipe_steel", 40, 6, 90, 70, 90, 1.5f);
        pipeV(r, "pipe_steel", 40, 90, 6, 20, 1.5f); pipeV(r, "pipe_steel", 70, 90, 6, 20, 1.5f);
        // ------------------------------------------------------------ air-cooled condenser with spinning fans
        r.sprite("paint_dark").box(72, 2, 54, 75, 36, 57).box(100, 2, 54, 103, 36, 57).box(72, 2, 66, 75, 36, 69).box(100, 2, 66, 103, 36, 69);
        r.sprite("steel_bare").box(70, 36, 52, 105, 41, 71);
        r.sprite("grating").box(71, 41, 53, 104, 41.6f, 70);
        for (int k = 0; k < 2; k++) {
            float fx = 80 + k * 16, fz = 61.5f;
            r.sprite("steel_bare").cylinder(1, fx, 42.4f, fz, 7.3f, 1.2f, 14).sprite("carbon").cylinder(1, fx, 42, fz, 6.2f, 0.4f, 14);
            r.push().rotate(1, ph * (k == 0 ? 36 : -31), fx, 43, fz);
            for (int b = 0; b < 4; b++) r.push().rotate(1, b * 90, fx, 43, fz).sprite("paint_dark").box(fx - 0.9f, 43, fz, fx + 0.9f, 43.5f, fz + 6.2f).pop();
            r.pop();
            r.sprite("steel_bare").cylinder(1, fx, 43.4f, fz, 1.3f, 1.4f, 8);
        }
        pipeH(r, "pipe_steel", 62, 186, cz, 62, 52, 2.2f);
        // ------------------------------------------------------------ control cabin
        r.sprite("paint_white").box(90, 2, 74, 110, 26, 94);
        r.sprite("paint_dark").box(89, 26, 73, 111, 28, 95);
        r.sprite("glass").box(93, 11, 94, 99, 20, 94.2f).box(101, 11, 94, 107, 20, 94.2f);
        r.sprite("paint_dark").box(90, 2, 74, 110, 6, 94.1f);
        r.sprite("control_screen").glow(true).box(94, 14, 94.1f, 98, 18, 94.3f).box(102, 14, 94.1f, 106, 18, 94.3f).glow(false);
        r.sprite("deck_wood").box(88, 2, 94, 92, 6, 96);
        r.sprite("paint_dark").box(110, 12, 82, 112, 24, 88);
        r.sprite("steel_bare").box(100.5f, 28, 82, 104, 31, 86).cylinder(1, 102, 33, 84, 2, 4, 8);
        // ------------------------------------------------------------ flare stack (burns the off-gas), guyed
        float fx0 = 8, fz0 = 9;
        r.sprite("concrete").box(fx0 - 6, 2, fz0 - 6, fx0 + 6, 4, fz0 + 6);
        r.sprite("steel_bare").cylinder(1, fx0, 100, fz0, 2.4f, 192, 12);
        for (float y : new float[]{40, 90, 140}) r.sprite("paint_red").cylinder(1, fx0, y, fz0, 2.9f, 6, 12);
        r.sprite("steel_bare").cone(1, fx0, 194, fz0, 2.4f, 4.2f, 5, 12);
        r.sprite("pipe_red").cylinder(0, 19, 8, 14, 1.6f, 22, 8);
        for (int g = 0; g < 2; g++) {
            double a = g == 0 ? 0.15 : 1.45;
            float gx = fx0 + (float) Math.cos(a) * 24, gz = fz0 + (float) Math.sin(a) * 24;
            float dx = gx - fx0, dz = gz - fz0, hh = 146;
            int steps = 26;
            for (int s2 = 0; s2 < steps; s2++) {
                float t = (s2 + 0.5f) / steps, y = 150 - hh * t;
                float mx = fx0 + dx * t, mz = fz0 + dz * t;
                r.sprite("steel_bare").box(mx - 0.3f, y - 3.4f, mz - 0.3f, mx + 0.3f, y + 3.4f, mz + 0.3f);
            }
            r.sprite("concrete").box(gx - 1.5f, 2, gz - 1.5f, gx + 1.5f, 5, gz + 1.5f);
        }
        flare(r, time, on);
    }
}
