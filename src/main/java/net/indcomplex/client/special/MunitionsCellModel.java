/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.special;

import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.util.Mth;

/**
 * Munitions assembly cell, 96 x 64 x 64 px, front = +z: thick walls at the back and sides, safety glass in front, a cradle on
 * rails where the body is built up from sections with the job's progress (grenades and shells fill a tray instead), a gantry
 * with a small arm that works along it, a rack of finished pieces, a thick storage cabinet, screen and light stack.
 */
public final class MunitionsCellModel implements MachineModel {
    private static final float AXIS_Y = 19, AXIS_Z = 34, LIFT = 9;
    /** The section the arm is carrying this frame: centre x, top y, radius, lift (render thread only; radius 0 = none). */
    private static final float[] held = new float[4];

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive(); float t = be.animTime(pt);
        Job j = be instanceof ProductionMachineBlockEntity pm ? pm.job() : null;
        String id = j == null ? "" : j.id();
        boolean tray = id.equals("frag_grenade") || id.equals("grenade_40mm") || id.equals("cannon_shell");
        float p = on ? Mth.clamp(be.animProgress(pt), 0, 1) : 0;

        held[2] = 0;
        Mesh mesh = MeshDraw.pick("munitions_assembly_cell");                // tools/mesh/cells.py: the cell itself
        boolean far = mesh != null && MeshDraw.far(be.getBlockPos());
        long start = System.nanoTime();
        if (mesh != null) MeshDraw.part(r, mesh, far, "body");
        else { shell(r); rails(r); }
        if (tray) tray(r, id, p, on);
        else body(r, id, p, on);
        gantry(r, mesh, far, t, p, on, tray, id.equals("cannon_shell") ? 36 : 29);
        if (mesh == null) { rackFrame(r); cabinet(r); front(r); }
        rackStock(r);
        console(r, mesh, far, id, p, on);
        if (mesh != null) { MeshDraw.part(r, mesh, far, "glass"); r.noTint(); MeshDebug.drawn(start); }
    }

    // ---------------------------------------------------------------------------------------------- the cell
    private static void shell(RenderCtx r) {
        r.sprite("concrete").noTint().box(1, 0, 1, 95, 2, 63);
        r.sprite("grating").noTint().box(12, 2, 24, 82, 2.6f, 48);
        // blast walls: back full height, sides step down toward the glass
        r.sprite("concrete").tint(0xFFB4B8B0).box(1, 2, 1, 95, 50, 7);
        for (float x : new float[]{1, 89}) {
            r.box(x, 2, 7, x + 6, 50, 26).box(x, 2, 26, x + 6, 40, 44);
            r.sprite("steel_bare").tint(0xFF70767C).box(x - 0.4f, 50, 7, x + 6.4f, 52, 26).box(x - 0.4f, 40, 26, x + 6.4f, 42, 44);
            r.sprite("concrete").tint(0xFFB4B8B0);
        }
        r.sprite("steel_bare").tint(0xFF70767C).box(0.6f, 50, 0.6f, 95.4f, 52.4f, 7.4f);
        // ribs and anchor plates on the back wall
        r.sprite("paint_dark").noTint();
        for (float x : new float[]{30, 62}) r.box(x - 2, 2, 7, x + 2, 50, 9);
        r.sprite("steel_bare").tint(0xFF9AA0A8);
        for (float x : new float[]{30, 62}) for (float y : new float[]{6, 24, 42}) r.box(x - 1, y, 9, x + 1, y + 2, 9.6f);
        r.sprite("warning_stripes").noTint().box(7.2f, 2, 44, 89, 2.5f, 48);
    }

    private static void rails(RenderCtx r) {
        for (float z : new float[]{27, 39}) {
            r.sprite("paint_dark").noTint().box(12, 2.6f, z, 82, 4, z + 2);
            r.sprite("chrome").noTint().box(12, 4, z + 0.4f, 82, 5, z + 1.6f);
            r.sprite("paint_red").noTint().box(10.5f, 2.6f, z - 0.3f, 12, 7, z + 2.3f).box(82, 2.6f, z - 0.3f, 83.5f, 7, z + 2.3f);
        }
    }

    /** A carriage on the rails with a saddle that holds something of radius rad lying on the axis. */
    private static void saddle(RenderCtx r, float x, float rad) {
        r.sprite("paint_dark").noTint().box(x - 4, 5, 25.5f, x + 4, 8, 42.5f);
        r.sprite("rubber_black").noTint();
        for (float z : new float[]{27.9f, 39.9f}) for (float dx : new float[]{-2.6f, 2.6f}) r.cylinder(2, x + dx, 6.4f, z, 1.5f, 1.6f + 1.4f, 8);
        float top = AXIS_Y - rad * 0.92f;
        r.sprite("paint_yellow").noTint().box(x - 2, 8, AXIS_Z - 2.5f, x + 2, top, AXIS_Z + 2.5f);
        r.box(x - 2.2f, top - 1.4f, AXIS_Z - rad, x + 2.2f, top, AXIS_Z + rad);
        for (float s : new float[]{-1, 1})
            r.box(x - 2.1f, top, AXIS_Z + s * (rad * 0.55f), x + 2.1f, AXIS_Y - rad * 0.45f, AXIS_Z + s * (rad + 1.2f));
    }

    // ---------------------------------------------------------------------------------------------- the long body
    /** 0..1: how far the section that starts at a and is seated at b has come down from the arm. */
    private static float in(float p, float a, float b) { return Mth.clamp((p - a) / (b - a), 0, 1); }

    private static void hold(float f, float x0, float x1, float rad) {
        if (f >= 1) return;
        held[0] = (x0 + x1) / 2; held[1] = AXIS_Y + rad + (1 - f) * LIFT; held[2] = rad; held[3] = (1 - f) * LIFT;
    }

    /** A section along x from x0 to x1; comes down onto the cradle while it is being fitted. */
    private static void tube(RenderCtx r, float f, float x0, float x1, float rad, String sprite, int tint) {
        if (f <= 0) return;
        hold(f, x0, x1, rad);
        r.sprite(sprite).tint(tint).cylinder(0, (x0 + x1) / 2, AXIS_Y + (1 - f) * LIFT, AXIS_Z, rad, x1 - x0, 14);
        r.noTint();
    }
    private static void taper(RenderCtx r, float f, float x0, float x1, float r0, float r1, String sprite, int tint) {
        if (f <= 0) return;
        hold(f, x0, x1, Math.max(r0, r1));
        r.sprite(sprite).tint(tint).cone(0, (x0 + x1) / 2, AXIS_Y + (1 - f) * LIFT, AXIS_Z, r0, r1, x1 - x0, 14);
        r.noTint();
    }
    private static void fins(RenderCtx r, float f, float x0, float x1, float rad, float span, String sprite, int tint) {
        if (f <= 0) return;
        hold(f, x0, x1, rad + span);
        r.sprite(sprite).tint(tint);
        for (int k = 0; k < 4; k++) {
            r.push().translate(0, (1 - f) * LIFT, 0).rotate(0, 45 + 90 * k, 0, AXIS_Y, AXIS_Z);
            r.box(x0, AXIS_Y + rad - 0.3f, AXIS_Z - 0.4f, x1, AXIS_Y + rad + span * 0.6f, AXIS_Z + 0.4f);
            r.box(x0, AXIS_Y + rad + span * 0.6f, AXIS_Z - 0.4f, x0 + (x1 - x0) * 0.6f, AXIS_Y + rad + span, AXIS_Z + 0.4f);
            r.pop();
        }
        r.noTint();
    }

    private static void body(RenderCtx r, String id, float p, boolean on) {
        float q = on ? Math.max(p, 0.02f) : 0;
        switch (id) {
            case "solid_rocket_motor" -> {
                saddle(r, 28, 6.5f); saddle(r, 62, 6.5f);
                tube(r, 1, 22, 68, 6.5f, "steel_bare", 0xFFB8BEC8);
                for (int i = 0; i < 4; i++) tube(r, in(q, 0.05f + i * 0.14f, 0.19f + i * 0.14f), 25 + i * 11, 34 + i * 11, 6.8f, "carbon", 0xFF707880);
                tube(r, in(q, 0.6f, 0.72f), 68, 71, 7.2f, "paint_dark", 0xFFFFFFFF);
                taper(r, in(q, 0.72f, 0.86f), 14, 22, 6, 3, "carbon", 0xFFFFFFFF);
                tube(r, in(q, 0.86f, 1), 21.6f, 23.4f, 7.3f, "paint_red", 0xFFFFFFFF);
            }
            case "warhead" -> {
                saddle(r, 36, 8); saddle(r, 54, 8);
                tube(r, 1, 30, 56, 8, "paint_olive", 0xFFFFFFFF);
                taper(r, in(q, 0.1f, 0.3f), 24, 30, 5.5f, 8, "copper_coil", 0xFFFFFFFF);
                taper(r, in(q, 0.3f, 0.55f), 56, 68, 8, 3, "paint_olive", 0xFFE0E0D0);
                tube(r, in(q, 0.55f, 0.75f), 68, 72, 2.6f, "chrome", 0xFFFFFFFF);
                tube(r, in(q, 0.75f, 0.9f), 50, 52.5f, 8.3f, "paint_yellow", 0xFFFFFFFF);
                tube(r, in(q, 0.9f, 1), 19, 24, 3.4f, "steel_bare", 0xFFFFFFFF);
            }
            case "guidance_unit" -> {
                saddle(r, 36, 7); saddle(r, 56, 7);
                tube(r, 1, 32, 35, 7, "steel_bare", 0xFFC8CCD4);
                for (int i = 0; i < 4; i++) {
                    float f = in(q, i * 0.15f, 0.15f + i * 0.15f);
                    tube(r, f, 37 + i * 4.5f, 38 + i * 4.5f, 6.4f, "paint_green", 0xFF9CE0A0);
                    tube(r, f, 38 + i * 4.5f, 41.5f + i * 4.5f, 2.2f, "chrome", 0xFFFFFFFF);
                }
                tube(r, in(q, 0.6f, 0.75f), 55, 58, 7, "steel_bare", 0xFFC8CCD4);
                if (in(q, 0.75f, 0.9f) > 0) {
                    taper(r, in(q, 0.75f, 0.9f), 58, 65, 7, 3.5f, "control_panel", 0xFFFFFFFF);
                    taper(r, in(q, 0.75f, 0.9f), 65, 68, 3.5f, 0.6f, "chrome", 0xFFFFFFFF);
                }
                tube(r, in(q, 0.9f, 1), 27, 32, 5, "paint_dark", 0xFFFFFFFF);
            }
            case "rpg_rocket" -> {
                saddle(r, 34, 2.6f); saddle(r, 58, 6);
                tube(r, 1, 24, 52, 2.6f, "paint_olive", 0xFFFFFFFF);
                taper(r, in(q, 0.15f, 0.4f), 52, 58, 2.6f, 6, "paint_olive", 0xFFD0D0B8);
                tube(r, in(q, 0.4f, 0.55f), 58, 63, 6, "paint_olive", 0xFFFFFFFF);
                taper(r, in(q, 0.55f, 0.75f), 63, 73, 6, 0.8f, "paint_olive", 0xFFD0D0B8);
                taper(r, in(q, 0.75f, 0.85f), 20, 24, 3.4f, 2.6f, "steel_bare", 0xFFFFFFFF);
                fins(r, in(q, 0.85f, 1), 25, 33, 2.6f, 4, "steel_bare", 0xFFA0A8B0);
            }
            case "tactical_missile", "anti_ship_missile", "interceptor_missile" -> missile(r, q);
            case "cruise_missile" -> cruise(r, q);   // 043 navy
            case "sam_launcher" -> {   // 042: four tubes over a base, one after the other
                r.sprite("paint_dark").noTint().box(30, 5, 27, 62, 8, 41);
                for (int i = 0; i < 4; i++) tube(r, in(q, 0.1f + i * 0.2f, 0.28f + i * 0.2f), 24, 68 - i * 5, 2.4f + i * 1.3f, "paint_olive", 0xFFFFFFFF);
                tube(r, in(q, 0.9f, 1), 26, 29, 6.8f, "paint_yellow", 0xFFFFFFFF);
            }
            default -> {   // nothing chosen: an empty casing waits on the cradle
                saddle(r, 30, 5.5f); saddle(r, 62, 5.5f);
                tube(r, 1, 22, 70, 5.5f, "steel_bare", 0xFFA8AEB8);
                tube(r, 1, 70, 71.5f, 4, "paint_dark", 0xFFFFFFFF);
            }
        }
    }

    private static void missile(RenderCtx r, float q) {
        saddle(r, 30, 5); saddle(r, 58, 5);
        tube(r, 1, 18, 42, 5, "paint_light", 0xFFE4E8EC);                                  // motor
        taper(r, in(q, 0.02f, 0.12f), 14, 18, 3.4f, 4.4f, "carbon", 0xFFFFFFFF);           // nozzle
        tube(r, in(q, 0.15f, 0.35f), 42.3f, 53, 5, "paint_olive", 0xFFFFFFFF);             // warhead
        tube(r, in(q, 0.4f, 0.55f), 53.3f, 64, 5, "paint_light", 0xFFD0D6DC);              // guidance
        taper(r, in(q, 0.58f, 0.72f), 64.3f, 74, 5, 1.4f, "paint_white", 0xFFFFFFFF);      // nose
        taper(r, in(q, 0.58f, 0.72f), 74, 77, 1.4f, 0.2f, "chrome", 0xFFFFFFFF);
        fins(r, in(q, 0.74f, 0.84f), 19, 29, 5, 6, "paint_dark", 0xFFFFFFFF);
        fins(r, in(q, 0.84f, 0.93f), 56, 61, 5, 3.4f, "paint_dark", 0xFFFFFFFF);
        tube(r, in(q, 0.93f, 1), 45, 47, 5.3f, "paint_yellow", 0xFFFFFFFF);                // live-round band
    }

    /** Longer and plain grey, with folded wings along the body and a round nose. */
    private static void cruise(RenderCtx r, float q) {
        saddle(r, 28, 5); saddle(r, 60, 5);
        tube(r, 1, 17, 30, 4.4f, "paint_dark", 0xFFB0B4B8);                                // booster
        taper(r, in(q, 0.02f, 0.1f), 13, 17, 3f, 4f, "carbon", 0xFFFFFFFF);                // nozzle
        tube(r, in(q, 0.12f, 0.28f), 30.3f, 48, 5, "paint_light", 0xFFC8CED4);             // engine
        tube(r, in(q, 0.32f, 0.5f), 48.3f, 62, 5, "paint_light", 0xFFD8DCE0);              // warhead
        tube(r, in(q, 0.54f, 0.66f), 62.3f, 71, 5, "paint_light", 0xFFC8CED4);             // guidance
        taper(r, in(q, 0.68f, 0.78f), 71.3f, 76, 5, 2.6f, "paint_light", 0xFFE8ECEE);      // nose
        taper(r, in(q, 0.68f, 0.78f), 76, 77.5f, 2.6f, 0.4f, "paint_dark", 0xFFFFFFFF);
        fins(r, in(q, 0.8f, 0.88f), 18, 25, 4.4f, 5, "paint_dark", 0xFFFFFFFF);
        fins(r, in(q, 0.88f, 0.95f), 36, 56, 5, 1.2f, "paint_dark", 0xFFFFFFFF);           // folded wings
        tube(r, in(q, 0.95f, 1), 50, 51.6f, 5.3f, "paint_red", 0xFFFFFFFF);
    }

    // ---------------------------------------------------------------------------------------------- small pieces
    private static void tray(RenderCtx r, String id, float p, boolean on) {
        r.sprite("paint_dark").noTint().box(22, 5, 27.5f, 70, 8, 40.5f);
        r.sprite("steel_bare").noTint();
        for (float x : new float[]{24, 68}) r.box(x - 1, 8, 29, x + 1, 13, 39);
        r.sprite("steel_bare").tint(0xFFC0A070).box(17, 13, 25, 75, 15, 43);       // tan carrier tray
        r.box(17, 15, 25, 75, 16.6f, 26).box(17, 15, 42, 75, 16.6f, 43).box(17, 15, 26, 18, 16.6f, 42).box(74, 15, 26, 75, 16.6f, 42);
        int n = 12;
        float done = on ? p * n * 3 : 0;   // three operations a piece: body, head, fuse
        for (int i = 0; i < n; i++) {
            float x = 22 + (i % 6) * 9.6f, z = 38.5f - (i / 6) * 9;       // front row is filled first
            r.sprite("rubber_black").noTint().cylinder(1, x, 15.3f, z, 3.4f, 0.6f, 10);
            int st = Mth.clamp(Mth.floor(done) - i * 3, 0, 3);
            if (!on) st = i < 2 ? 1 : 0;
            float k = id.equals("cannon_shell") ? 1 : 1.2f;
            r.push().translate(x, 15.6f, z).scale(k);
            piece(r, id, 0, 0, 0, st);
            r.pop();
        }
    }

    /** One grenade or shell standing at (x, y, z); st 1..3 = how far it is. */
    private static void piece(RenderCtx r, String id, float x, float y, float z, int st) {
        if (st <= 0) return;
        switch (id) {
            case "frag_grenade" -> {
                r.sprite("paint_green").tint(0xFFD0E090).cone(1, x, y + 1, z, 1.8f, 2.9f, 2, 10).cylinder(1, x, y + 3.5f, z, 2.9f, 3, 10);
                if (st >= 2) r.cone(1, x, y + 6, z, 2.9f, 1.4f, 2, 10);
                if (st >= 3) r.sprite("steel_bare").noTint().cylinder(1, x, y + 8, z, 1.1f, 2, 8).box(x + 1.1f, y + 4, z - 0.6f, x + 3.4f, y + 8.6f, z + 0.6f);
            }
            case "grenade_40mm" -> {
                r.sprite("copper_coil").noTint().cylinder(1, x, y + 2.5f, z, 2.4f, 5, 10);
                if (st >= 2) r.sprite("paint_olive").noTint().cylinder(1, x, y + 6.5f, z, 2.3f, 3, 10);
                if (st >= 3) r.sprite("paint_yellow").noTint().cone(1, x, y + 9.3f, z, 2.3f, 0.7f, 2.6f, 10);
            }
            default -> {
                r.sprite("copper_coil").tint(0xFFFFE090).cylinder(1, x, y + 4.5f, z, 2.2f, 9, 10);
                if (st >= 2) r.sprite("paint_dark").noTint().cylinder(1, x, y + 11, z, 2, 4, 10);
                if (st >= 3) r.sprite("chrome").noTint().cone(1, x, y + 15.5f, z, 2, 0.3f, 5, 10);
                r.noTint();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- gantry + arm
    private static void gantry(RenderCtx r, Mesh mesh, boolean far, float t, float p, boolean on, boolean tray, float trayTip) {
        r.sprite("paint_yellow").noTint();
        if (mesh == null) {
        for (float x : new float[]{9, 84}) {
            r.box(x, 2.6f, 18, x + 3, 45, 21);
            r.sprite("paint_dark").noTint().box(x - 1, 2, 17, x + 4, 3.4f, 22).sprite("paint_yellow");
        }
        r.box(8, 45, 17.5f, 88, 48, 21.5f);
        r.sprite("chrome").noTint().box(10, 43.8f, 19, 86, 45, 20);
        }
        // the carriage carries the section being fitted down onto the body; with tray work it steps along the pieces
        boolean carry = held[2] > 0;
        float reach = on ? 0.5f + 0.5f * Mth.sin(t * 5.2f) : 0;
        float cx = !on ? 22 : carry ? held[0] : (tray ? 24 + p * 40 : 30 + p * 40) + 3.5f * Mth.sin(t * 2.6f);
        float tipY = !on ? 36 : carry ? Math.min(held[1], 37) : (tray ? trayTip : 30) + 1 - reach * 2;
        if (mesh != null) MeshDraw.moved(r, mesh, far, "carriage", cx - 40, 0, 0);
        else {
        r.sprite("paint_dark").noTint().box(cx - 4, 40.5f, 16.8f, cx + 4, 43.8f, 22.5f);
        r.sprite("paint_red").noTint().box(cx - 2.5f, 40.6f, 22.5f, cx + 2.5f, 43.4f, AXIS_Z + 1.5f);       // boom out over the work
        r.sprite("paint_dark").noTint().cylinder(1, cx, 39.4f, AXIS_Z, 2.4f, 2.4f, 10);
        }
        float mid = (38.2f + tipY + 3) / 2;
        r.sprite("paint_yellow").noTint().box(cx - 1.6f, mid, AXIS_Z - 1.6f, cx + 1.6f, 38.2f, AXIS_Z + 1.6f);
        r.sprite("chrome").noTint().box(cx - 0.9f, tipY + 2, AXIS_Z - 0.9f, cx + 0.9f, mid, AXIS_Z + 0.9f);
        // two jaws, open over the work or closed on the section they carry
        float grip = carry ? Math.min(held[2], 8.3f) * 0.8f : on ? 1 + reach : 2.2f;
        r.sprite("paint_dark").noTint().box(cx - 2, tipY + 0.6f, AXIS_Z - grip - 1.2f, cx + 2, tipY + 2, AXIS_Z + grip + 1.2f);
        r.sprite("steel_bare").noTint();
        float jaw = carry ? Math.min(held[2], 4) : 2;
        for (float side : new float[]{-1, 1}) r.box(cx - 1.4f, tipY - jaw, side < 0 ? AXIS_Z - grip - 1 : AXIS_Z + grip, cx + 1.4f, tipY + 0.6f, side < 0 ? AXIS_Z - grip : AXIS_Z + grip + 1);
    }

    // ---------------------------------------------------------------------------------------------- stores
    /** Finished rounds on shelves against the back wall. */
    private static void rackFrame(RenderCtx r) {
        r.sprite("steel_bare").tint(0xFF808890);
        for (float x : new float[]{10, 27.4f}) r.box(x, 2, 9.6f, x + 1.2f, 40, 11).box(x, 2, 15.4f, x + 1.2f, 40, 16.8f);
        for (float y : new float[]{23, 33}) r.sprite("grating").noTint().box(10.2f, y, 9.8f, 28.4f, y + 1, 16.6f);
        r.sprite("paint_dark").noTint().box(34, 40, 7, 36, 41, 14).box(56, 40, 7, 58, 41, 14);
    }

    private static void rackStock(RenderCtx r) {
        for (float y : new float[]{23, 33}) {
            for (int i = 0; i < 3; i++) {
                float x = 13.6f + i * 5.6f;
                r.sprite("paint_olive").noTint().cylinder(1, x, y + 3.6f, 13.2f, 2.2f, 5.2f, 10);
                r.sprite("paint_yellow").noTint().cylinder(1, x, y + 4.8f, 13.2f, 2.35f, 0.8f, 10);
                r.sprite("paint_light").noTint().cone(1, x, y + 7.6f, 13.2f, 2.2f, 0.3f, 2.8f, 10);
            }
        }
        // missiles lying across the top brackets
        r.sprite("paint_olive").noTint().cylinder(0, 46, 43, 11, 2, 28, 10);
        r.sprite("paint_white").noTint().cone(0, 62.5f, 43, 11, 2, 0.4f, 5, 10);
        r.sprite("paint_dark").noTint().box(33, 40.4f, 10.6f, 36, 45.6f, 11.4f);
    }

    /** Thick walled store for the energetic parts, back right. */
    private static void cabinet(RenderCtx r) {
        r.sprite("paint_dark").noTint().box(66, 2, 9, 88.5f, 36, 17);
        r.sprite("steel_bare").tint(0xFF9098A0).box(68, 4, 17, 86.5f, 34, 18.2f);
        r.sprite("paint_dark").noTint().box(76.9f, 4.2f, 18.2f, 77.6f, 33.8f, 18.5f);
        r.sprite("warning_stripes").noTint().box(68.4f, 27, 18.2f, 76.5f, 31, 18.6f).box(78, 27, 18.2f, 86.1f, 31, 18.6f);
        r.sprite("chrome").noTint().box(75, 16, 18.2f, 76.2f, 23, 19.4f).box(78.3f, 16, 18.2f, 79.5f, 23, 19.4f);
        for (float y : new float[]{7, 30.5f}) r.box(68.6f, y - 2, 18.2f, 70, y, 19).box(84.5f, y - 2, 18.2f, 85.9f, y, 19);
        r.sprite("vent_grille").noTint().box(70, 6, 18.2f, 75, 11, 18.7f);
    }

    // ---------------------------------------------------------------------------------------------- front
    private static void front(RenderCtx r) {
        // kick wall with a yellow and black edge, posts, top rail
        r.sprite("paint_dark").noTint().box(2, 2, 56, 70, 8, 60);
        r.sprite("warning_stripes").noTint().box(2, 8, 55.8f, 70, 11, 60.2f);
        for (float x : new float[]{2, 24.5f, 46.5f, 68}) {
            r.sprite("paint_yellow").noTint().box(x, 11, 56, x + 2, 36, 60);
        }
        r.sprite("warning_stripes").noTint().box(2, 36, 55.8f, 70, 38, 60.2f);
        // glazed returns from the side walls to the front
        for (float x : new float[]{2, 92}) {
            r.sprite("warning_stripes").noTint().box(x - 0.2f, 2, 44, x + 2.2f, 6, x < 50 ? 56 : 58);
            r.sprite("paint_yellow").noTint().box(x, 36, 44, x + 2, 38, x < 50 ? 56 : 58);
            r.sprite("glass").tint(0xC0A8E0E8).box(x + 0.6f, 6, 44, x + 1.4f, 36, x < 50 ? 56 : 58, 48);
        }
        r.sprite("paint_yellow").noTint().box(92, 2, 58, 94, 38, 60);
        r.sprite("glass").tint(0xC0A8E0E8);
        r.box(4, 11, 57.6f, 24.5f, 36, 58.4f, 12).box(26.5f, 11, 57.6f, 46.5f, 36, 58.4f, 12).box(48.5f, 11, 57.6f, 68, 36, 58.4f, 12);
        r.noTint();
    }

    private void console(RenderCtx r, Mesh mesh, boolean far, String id, float p, boolean on) {
        if (mesh == null) {
            r.sprite("paint_light").noTint().box(71, 2, 55, 91.5f, 14, 61);
            r.box(70.5f, 14, 55, 92, 32, 61);
            r.sprite("control_panel").noTint().box(73, 7, 61, 89, 12, 61.8f);
            r.sprite("red_button").noTint().box(83, 3.5f, 61, 87, 6, 62.4f);
        }
        r.sprite("control_screen").glow(true).noTint().box(72, 16, 61, 90.5f, 30, 61.6f, 8);
        if (on) { r.sprite("paint_green").tint(0xFF80FF90).box(73.5f, 17.5f, 61.6f, 73.5f + Math.max(0.3f, 15.5f * p), 19.5f, 61.9f, 8); r.noTint(); }
        r.sprite("paint_dark").tint(0xFF182028).box(73, 21.2f, 61.6f, 89.5f, 29.8f, 61.8f, 8);
        r.glow(false).noTint();
        String name = switch (id) {
            case "tactical_missile" -> "MISSILE";
            case "anti_ship_missile" -> "ANTI-SHIP";
            case "cruise_missile" -> "CRUISE";
            case "interceptor_missile" -> "INTERCEPT";
            case "sam_launcher" -> "SAM";
            case "solid_rocket_motor" -> "MOTOR";
            case "guidance_unit" -> "GUIDANCE";
            case "warhead" -> "WARHEAD";
            case "rpg_rocket" -> "ROCKET";
            case "frag_grenade" -> "GRENADES";
            case "grenade_40mm" -> "40MM";
            case "cannon_shell", "ammo_5in_shell" -> "SHELLS";
            case "sentry_5in" -> "TURRET";
            default -> "SELECT JOB";
        };
        text(r, name, 73, 29.4f, 0xFF66FF99);
        text(r, on ? (int) (p * 100) + "%" : "IDLE", 73, 25.4f, on ? 0xFFFFC040 : 0xFFAAAAAA);
        // light stack on the console: red, amber, green
        if (mesh != null) {
            MeshDraw.part(r, mesh, far, "lamp_g", on ? 0xFF40FF60 : 0xFF103F18, on);
            MeshDraw.part(r, mesh, far, "lamp_a", !on && !id.isEmpty() ? 0xFFFFC020 : 0xFF3F3008, !on && !id.isEmpty());
            MeshDraw.part(r, mesh, far, "lamp_r", id.isEmpty() ? 0xFFFF3030 : 0xFF3F0C0C, id.isEmpty());
            return;
        }
        r.sprite("steel_bare").noTint().cylinder(1, 87, 35, 58, 0.8f, 6, 8);
        lamp(r, 38, 0xFF40FF60, on);
        lamp(r, 41.2f, 0xFFFFC020, !on && !id.isEmpty());
        lamp(r, 44.4f, 0xFFFF3030, id.isEmpty());
        r.sprite("paint_dark").noTint().cylinder(1, 87, 47.9f, 58, 1.6f, 0.8f, 10);
    }
    private static void lamp(RenderCtx r, float y, int argb, boolean lit) {
        int dim = 0xFF000000 | (argb >> 2 & 0x3F3F3F);
        r.sprite("paint_white").glow(lit).tint(lit ? argb : dim).cylinder(1, 87, y + 1.5f, 58, 2, 3, 10);
        r.glow(false).noTint();
    }

    private static void text(RenderCtx r, String s, float x, float y, int argb) {
        Font f = Minecraft.getInstance().font;
        float sc = Math.min(0.45f, 16f / Math.max(1, f.width(s)));
        r.push().translate(x, y, 62.1f);
        r.pose.scale(sc / 16f, -sc / 16f, sc / 16f);
        f.drawInBatch(s, 0, 0, argb, false, r.pose.last().pose(), r.buffers(), Font.DisplayMode.NORMAL, 0, 0xF000F0);
        r.pop();
    }

    @Override public int effect() { return 2; }
}
