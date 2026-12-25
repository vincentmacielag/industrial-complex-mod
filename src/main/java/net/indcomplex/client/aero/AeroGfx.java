/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.aero;

import net.indcomplex.aero.AeroJobs;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.util.Mth;

/** Shared drawing for the aerospace machines: jet engine, rocket engine, airframe (built piece by piece), crane, text readouts. All in model pixels (16 = 1 block). */
final class AeroGfx {
    private AeroGfx() {}

    static final float[][] JET_BOUNDS = {{0, 0}, {0, 1.6f}, {1.6f, 3.6f}, {3.6f, 5.0f}};
    static final float[][] ROCKET_BOUNDS = {{0, 0}, {0, 1.5f}, {1.5f, 2.7f}, {2.7f, 4.0f}};
    static final float[][] AIR_BOUNDS = {{0, 0}, {0, 2.0f}, {2.0f, 3.5f}, {3.5f, 5.0f}};

    static Job job(MultiblockBlockEntity be) { return be instanceof ProductionMachineBlockEntity pm ? pm.job() : null; }
    static AeroJobs.Stage stage(MultiblockBlockEntity be) { Job j = job(be); return j == null ? null : AeroJobs.STAGES.get(j.id()); }

    /** Build level of the thing on the stand: the selected job's stage start while idle, climbing to the stage end as the job progresses. */
    static float level(MultiblockBlockEntity be, float pt, String group, float[][] bounds) {
        AeroJobs.Stage st = stage(be);
        if (st == null || !st.group().equals(group)) return 0;
        float p = be.animActive() ? be.animProgress(pt) : 0;
        return Mth.lerp(p, bounds[st.stage()][0], bounds[st.stage()][1]);
    }
    static String variant(MultiblockBlockEntity be, String dflt) { var st = stage(be); return st == null ? dflt : st.variant(); }

    /** 0..1 how far a piece is installed between levels a and b. */
    static float ins(float lvl, float a, float b) { return Mth.clamp((lvl - a) / (b - a), 0f, 1f); }

    /** Thrust fraction of a test run at progress p: spool up, hold, spool down. */
    static float thrust(float p) {
        if (p < 0.25f) { float x = p / 0.25f; return x * x * (3 - 2 * x); }
        if (p > 0.92f) return Math.max(0, (1 - p) / 0.08f);
        return 1f;
    }

    /** Width (model px) of the screen the next text() calls are drawn on; set by AeroModels.screen so a line never runs off its screen. */
    static float fitW = 1e9f;

    static void text(RenderCtx r, String s, float x, float y, float z, float k, int argb) {
        Font f = Minecraft.getInstance().font;
        float sc = Math.min(k * 0.5f, fitW / Math.max(1, f.width(s)));
        r.push().translate(x, y, z);
        r.pose.scale(sc / 16f, -sc / 16f, sc / 16f);
        f.drawInBatch(s, 0, 0, argb, false, r.pose.last().pose(), r.buffers(), Font.DisplayMode.NORMAL, 0, 0xF000F0);
        r.pop();
    }

    static void fan(RenderCtx r, float x, float y, float z, float radius, int n, float spin, String sprite, int tint) {
        r.sprite("steel_bare").noTint().cone(0, x, y, z, 3.5f, 5.5f, 5, 10);
        r.sprite(sprite).tint(tint);
        for (int k = 0; k < n; k++) {
            r.push().rotate(0, spin + k * 360f / n, x, y, z);
            r.box(x - 1.4f, y + 4.5f, z - 0.6f, x + 1.4f, y + radius, z + 0.9f);
            r.pop();
        }
        r.noTint();
    }

    /** A jet engine along the x axis centred on the origin of the current pose: lvl 0..5 builds it (shaft, bearings, disks, blades, compressor, liner, case, fan, nacelle). */
    static void jet(RenderCtx r, float lvl, String var, float spin, boolean showCase) {
        Mesh m = MeshDraw.pick("aero_parts");
        if (m != null) { jetMesh(r, m, lvl, var, spin, showCase); return; }
        boolean jetOnly = var.equals("turbojet"), cf = var.equals("turbofan_cf");
        // shaft
        float f = ins(lvl, 0, 0.6f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("chrome").noTint().cylinder(0, 8, 0, 0, 2.2f, 80, 8); r.pop(); }
        f = ins(lvl, 0.6f, 1.0f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("steel_bare").tint(0xFFB0B8C8); for (float x : new float[]{-26, 10, 40}) r.cylinder(0, x, 0, 0, 3.6f, 3, 8); r.noTint(); r.pop(); }
        f = ins(lvl, 1.0f, 1.6f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("rust").tint(0xFF6A5C4C); for (float x : new float[]{20, 28, 36}) r.cylinder(0, x, 0, 0, 8f, 3.2f, 14); r.noTint(); r.pop(); }
        f = ins(lvl, 1.6f, 2.0f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("carbon").tint(0xFF9AA0AA); for (float x : new float[]{20, 28, 36}) r.cylinder(0, x, 0, 0, 9.6f, 2.2f, 16); r.noTint(); r.pop(); }
        f = ins(lvl, 2.0f, 2.6f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("chrome").noTint(); for (float x : new float[]{-22, -16, -10, -4}) r.cylinder(0, x, 0, 0, 7.5f, 2.6f, 14); r.pop(); }
        f = ins(lvl, 2.6f, 3.0f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("steel_bare").tint(0xFFD0D8E4); r.cone(0, -13, 0, 0, 6.5f, 9.8f, 22, 12); r.noTint(); r.pop(); }
        f = ins(lvl, 3.0f, 3.4f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("firebrick").tint(0xFFB06040); r.cylinder(0, 8, 0, 0, 12.5f, 14, 14); r.noTint(); r.pop(); }
        f = ins(lvl, 3.4f, 3.6f);
        if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("pipe_steel").noTint(); for (int k = 0; k < 6; k++) { r.push().rotate(0, k * 60f, 8, 0, 0); r.box(6, 9.5f, -0.8f, 10, 14, 0.8f); r.pop(); } r.pop(); }
        // rear nozzle (turbojet: afterburner tube)
        f = ins(lvl, 3.6f, 4.2f);
        if (f > 0) {
            r.push().translate(0, (1 - f) * 26, 0); r.sprite("pipe_steel").tint(jetOnly ? 0xFF8A8076 : 0xFFA0A8B4);
            r.cone(0, 54, 0, 0, 12.5f, jetOnly ? 10f : 8.5f, jetOnly ? 28 : 18, 14); r.noTint(); r.pop();
        }
        // case
        if (showCase) {
            f = ins(lvl, 3.6f, 4.2f);
            if (f > 0) { r.push().translate(0, (1 - f) * 26, 0); r.sprite("glass").tint(0x70C8D8E8); r.cylinder(0, 4, 0, 0, 14.5f, 74, 16); r.noTint();
                r.sprite("chrome").noTint(); r.cylinder(0, -33, 0, 0, 15.2f, 2.2f, 16); r.cylinder(0, 41, 0, 0, 15.2f, 2.2f, 16); r.pop(); }
        }
        // fan
        f = ins(lvl, 4.2f, 4.6f);
        if (f > 0) {
            r.push().translate(0, (1 - f) * 26, 0);
            if (jetOnly) { r.sprite("chrome").noTint().cone(0, -44, 0, 0, 2.5f, 12f, 16, 12); }
            else fan(r, -40, 0, 0, 22, cf ? 12 : 16, spin, cf ? "carbon" : "chrome", cf ? 0xFFB0B0C0 : 0xFFFFFFFF);
            r.pop();
        }
        // nacelle panels + FADEC
        if (!jetOnly) {
            f = ins(lvl, 4.6f, 5.0f);
            int panels = (int) Math.ceil(f * 8);
            r.sprite("paint_light").tint(0xFFE8ECF0);
            for (int k = 0; k < panels; k++) {
                float open = (k == panels - 1 && f < 1f) ? (1 - (f * 8 - k)) * 14 : 0;
                r.push().rotate(0, k * 45f, 0, 0, 0).translate(0, open, 0);
                r.box(-50, 22.5f, -9.4f, 8, 25.5f, 9.4f);
                r.pop();
            }
            r.noTint();
        } else if (lvl > 4.8f) { r.sprite("paint_dark").noTint().box(-8, 12.5f, -4, 4, 16.5f, 4); }
        if (lvl > 4.9f) { r.sprite("control_panel").noTint().box(-4, -19f, 9f, 6, -15f, 15f); }
    }

    /** A rocket engine along the y axis: origin = centre of the combustion chamber, nozzle pointing down. lvl 0..4. */
    static void rocket(RenderCtx r, float lvl, String var, float spin) {
        boolean vac = var.equals("vacuum");
        Mesh m = MeshDraw.pick("aero_parts");
        if (m != null) { rocketMesh(r, m, lvl, vac); return; }
        float f = ins(lvl, 0, 0.5f);
        if (f > 0) { r.push().translate(0, (1 - f) * 30, 0); r.sprite("steel_bare").noTint().cylinder(1, 0, 15, 0, 9.5f, 4, 12); r.pop(); }
        f = ins(lvl, 0.5f, 0.7f);
        if (f > 0) { r.push().translate(0, (1 - f) * 30, 0); r.sprite("red_button").noTint().cylinder(1, 7, 14, 4, 1.6f, 6, 6); r.pop(); }
        f = ins(lvl, 0.7f, 1.5f);
        if (f > 0) { r.push().translate(0, (1 - f) * 30, 0); r.sprite("copper_coil").noTint().cylinder(1, 0, 0, 0, 12f, 24, 14); r.sprite("pipe_steel").noTint().cylinder(1, 0, 11, 0, 12.8f, 2, 14); r.cylinder(1, 0, -11, 0, 12.8f, 2, 14); r.pop(); }
        f = ins(lvl, 1.5f, 2.1f);
        if (f > 0) {
            r.push().translate((1 - f) * 40, 0, 0);
            r.sprite("steel_bare").noTint().cylinder(1, 22, 2, 0, 7.5f, 22, 10); r.sprite("pipe_steel").cylinder(1, 22, 15, 0, 3f, 8, 8);
            r.sprite("rust").tint(0xFF807870).cylinder(1, 22, -10, 0, 5f, 6, 8); r.noTint();
            r.sprite("pipe_yellow").box(10, 8, -1.2f, 16, 10.4f, 1.2f); r.box(10, -6, -1.2f, 16, -3.6f, 1.2f); r.noTint();
            r.pop();
        }
        f = ins(lvl, 2.1f, 2.7f);
        if (f > 0) {
            r.push().translate(0, (1 - f) * 30, 0);
            r.sprite("paint_yellow").noTint().cylinder(1, 0, 20, 0, 14.5f, 3, 14);
            for (int s = -1; s <= 1; s += 2) { r.sprite("chrome").box(s * 12 - 1, 8, -1, s * 12 + 1, 20, 1); }
            r.pop();
        }
        f = ins(lvl, 2.7f, 4.0f);
        if (f > 0) {
            float len = (vac ? 56 : 38) * f, rEnd = (vac ? 34 : 22) * (0.4f + 0.6f * f);
            r.sprite("copper_coil").noTint().cone(1, 0, -12 - len / 2, 0, rEnd, 11.5f, len, 18);
            r.sprite("pipe_steel").noTint();
            for (int k = 1; k <= 3; k++) { float y = -12 - len * k / 4f; float rr = Mth.lerp(k / 4f, 11.5f, rEnd); r.cylinder(1, 0, y, 0, rr + 0.5f, 1.4f, 18); }
        }
    }

    /** Set by the model being drawn: far away from the camera, so the shared mesh pieces use their far version. */
    static boolean farNow;

    /** One build step of an engine: the piece drops in from (dx, dy) as f goes 0..1. */
    private static void drop(RenderCtx r, Mesh m, float f, float dx, float dy, String part) {
        if (f <= 0) return;
        MeshDraw.moved(r, m, farNow, part, (1 - f) * dx, (1 - f) * dy, 0);
    }

    private static void jetMesh(RenderCtx r, Mesh m, float lvl, String var, float spin, boolean showCase) {
        boolean jetOnly = var.equals("turbojet"), cf = var.equals("turbofan_cf");
        drop(r, m, ins(lvl, 0, 0.6f), 0, 26, "j_shaft");
        drop(r, m, ins(lvl, 0.6f, 1.0f), 0, 26, "j_bear");
        drop(r, m, ins(lvl, 1.0f, 1.6f), 0, 26, "j_disks");
        drop(r, m, ins(lvl, 1.6f, 2.0f), 0, 26, "j_blades");
        drop(r, m, ins(lvl, 2.0f, 2.6f), 0, 26, "j_comp");
        drop(r, m, ins(lvl, 2.6f, 3.0f), 0, 26, "j_front");
        drop(r, m, ins(lvl, 3.0f, 3.4f), 0, 26, "j_burner");
        drop(r, m, ins(lvl, 3.4f, 3.6f), 0, 26, "j_fuel");
        float f = ins(lvl, 3.6f, 4.2f);
        drop(r, m, f, 0, 26, jetOnly ? "j_nozzle_ab" : "j_nozzle");
        if (showCase) drop(r, m, f, 0, 26, "j_case");
        f = ins(lvl, 4.2f, 4.6f);
        if (f > 0) {
            r.push().translate(0, (1 - f) * 26, 0);
            if (jetOnly) MeshDraw.part(r, m, farNow, "j_inlet");
            else MeshDraw.spun(r, m, farNow, cf ? "j_fan_cf" : "j_fan", 0, spin, 0, 0, 0);
            r.pop();
        }
        if (!jetOnly) {
            f = ins(lvl, 4.6f, 5.0f);
            int panels = (int) Math.ceil(f * 8);
            for (int k = 0; k < panels; k++) {
                float open = (k == panels - 1 && f < 1f) ? (1 - (f * 8 - k)) * 14 : 0;
                r.push().rotate(0, k * 45f, 0, 0, 0).translate(0, open, 0);
                MeshDraw.part(r, m, farNow, "j_cowl");
                r.pop();
            }
        }
        if (lvl > 4.9f) MeshDraw.part(r, m, farNow, "j_fadec");
    }

    private static void rocketMesh(RenderCtx r, Mesh m, float lvl, boolean vac) {
        drop(r, m, ins(lvl, 0, 0.5f), 0, 30, "r_inj");
        drop(r, m, ins(lvl, 0.5f, 0.7f), 0, 30, "r_ign");
        drop(r, m, ins(lvl, 0.7f, 1.5f), 0, 30, "r_chamber");
        drop(r, m, ins(lvl, 1.5f, 2.1f), 40, 0, "r_pump");
        drop(r, m, ins(lvl, 2.1f, 2.7f), 0, 30, "r_man");
        float f = ins(lvl, 2.7f, 4.0f);
        if (f > 0) {
            float wide = 0.55f + 0.45f * f;
            r.push().translate(0, -12, 0);
            r.pose.scale(wide, f, wide);
            r.push().translate(0, 12, 0);
            MeshDraw.part(r, m, farNow, vac ? "r_noz_vac" : "r_noz");
            r.pop().pop();
        }
    }

    static void flame(RenderCtx r, int axis, float x, float y, float z, float r0, float r1, float len, float t, float seed) {
        if (t <= 0.02f) return;
        float fl = 1f + 0.12f * Mth.sin(seed * 1.7f) + 0.08f * Mth.sin(seed * 3.1f);
        float l = len * t * fl;
        r.sprite("flame").glow(true).tint(0xFFFFE0A0);
        if (axis == 0) r.cone(0, x + l / 2, y, z, r0 * (0.6f + 0.4f * t), r1, l, 10); else r.cone(1, x, y - l / 2, z, r1, r0 * (0.6f + 0.4f * t), l, 10);
        r.tint(0xFFFF8030); l *= 0.55f;
        if (axis == 0) r.cone(0, x + l / 2, y, z, r0 * 0.5f, 0.5f, l, 8); else r.cone(1, x, y - l / 2, z, 0.5f, r0 * 0.5f, l, 8);
        r.glow(false).noTint();
    }
}
