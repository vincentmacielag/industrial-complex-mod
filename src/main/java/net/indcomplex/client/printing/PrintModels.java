/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.printing;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.printing.Printing;
import net.minecraft.sounds.SoundEvent;

import static net.indcomplex.client.printing.Pm.*;

/** Desktop printer and print farm. Model space: pixels, x right, y up, z toward the front. */
final class PrintModels {
    private PrintModels() {}

    /**
     * One enclosed CoreXY desktop printer in a 16x16x16 cell: base with touch screen, aluminium frame, glass door, LED strip,
     * gantry + print head moving over the part, heated bed stepping down per layer, side spool, and the part growing layer by layer.
     */
    static void desktop(RenderCtx r, St s, float time, float prog, boolean showPart, float spoolR, int led) {
        boolean act = s.active;
        Shapes.Shape sh = s.shape;
        float partH = showPart ? sh.height * prog : 0;
        float bedTop = 9.1f - partH;
        int fil = s.color();
        Mesh mm = MeshDraw.pick("shops");
        if (mm != null) { mesh(r, mm, s, time, prog, showPart, spoolR, led, partH, bedTop); return; }
        // ---- base
        r.noTint(); spr(r, "printer_shell").box(1, 0.5f, 1, 11.5f, 3, 15);
        r.sprite("rubber_black").box(1.2f, 0, 1.2f, 2.6f, .5f, 2.6f).box(9.9f, 0, 1.2f, 11.3f, .5f, 2.6f).box(1.2f, 0, 13.4f, 2.6f, .5f, 14.8f).box(9.9f, 0, 13.4f, 11.3f, .5f, 14.8f);
        spr(r, "logo_layerline").box(2.2f, .9f, 14.95f, 4.6f, 2.5f, 15.2f, 8);
        r.sprite("paint_dark").box(5.4f, .7f, 14.95f, 10.6f, 2.6f, 15.2f, 8);
        spr(r, "screen_print").glow(true).box(5.6f, .9f, 15.2f, 10.4f, 2.4f, 15.35f, 8).glow(false);
        r.sprite("paint_dark").box(5.7f, 1.0f, 15.35f, 10.3f, 1.35f, 15.45f, 8);
        spr(r, "bar_green").glow(true).box(5.7f, 1.0f, 15.45f, 5.7f + 4.6f * Math.max(.02f, showPart ? prog : 0), 1.35f, 15.55f, 8).glow(false);
        // ---- frame, back, lid
        for (float x : new float[]{1, 10.5f}) for (float z : new float[]{1, 14}) spr(r, "aluminum_extrusion").box(x, 3, z, x + 1, 14.2f, z + 1);
        spr(r, "printer_shell").box(2, 3, 1, 10.5f, 14.2f, 1.6f).box(1, 14.2f, 1, 11.5f, 15.2f, 15);
        r.sprite("vent_grille").box(3, 15.2f, 3, 6.5f, 15.25f, 6.5f, 2);
        // extruder motor on the lid + PTFE tube from the spool
        r.sprite("paint_dark").box(7.8f, 15.2f, 6.7f, 10.4f, 16f, 9.3f); r.sprite("paint_yellow").tint(0xFFE8802A).box(8.2f, 15.4f, 9.3f, 10f, 15.8f, 9.5f).noTint();
        if (spoolR > 0) r.sprite("paint_white").box(10.4f, 15.5f, 7.75f, 12.9f, 15.9f, 8.25f).box(12.5f, 12.6f, 7.75f, 12.9f, 15.9f, 8.25f);
        // ---- interior: Y rods + beam + head
        float[] pp = act ? path(sh, time, 0) : new float[]{2.4f, 2.6f};
        float cx = 6.25f, cz = 8f;
        float hx = act ? cx + Math.max(-2.8f, Math.min(2.8f, pp[0])) : 8.2f, hz = act ? cz + pp[1] : 3.8f;
        r.sprite("chrome").cylinder(2, 2.4f, 13.2f, 8, .38f, 12.4f, 6).cylinder(2, 10.1f, 13.2f, 8, .38f, 12.4f, 6);
        r.sprite("paint_dark").box(1.9f, 12.6f, hz - .8f, 3.2f, 13.9f, hz + .8f).box(9.3f, 12.6f, hz - .8f, 10.6f, 13.9f, hz + .8f);
        spr(r, "aluminum_extrusion").box(2.4f, 12.9f, hz - .5f, 10.1f, 13.7f, hz + .5f);
        r.sprite("chrome").box(3.2f, 12.45f, hz - .5f, 9.3f, 12.9f, hz - .3f);
        // head
        r.sprite("paint_dark").box(hx - 1.4f, 10.4f, hz - 1.2f, hx + 1.4f, 13.2f, hz + 1.2f);
        r.sprite("paint_red").tint(0xFFE8802A).box(hx - 1.0f, 10.4f, hz + 1.2f, hx + 1.0f, 12.2f, hz + 1.8f).noTint();
        r.sprite("vent_grille").box(hx - .8f, 10.7f, hz + 1.8f, hx + .8f, 11.9f, hz + 1.85f, 8);
        spr(r, "brass").glow(act).tint(act ? 0xFFFFB070 : 0xFFFFFFFF).box(hx - .55f, 9.8f, hz - .55f, hx + .55f, 10.4f, hz + .55f).glow(false).noTint();
        spr(r, "brass").cone(1, hx, 9.5f, hz, .12f, .55f, .6f, 8);
        if (act) spr(r, "plastic_hot").glow(true).tint(0xFFFFA050).box(hx - .18f, 9.02f, hz - .18f, hx + .18f, 9.3f, hz + .18f).glow(false).noTint();
        r.sprite("rubber_black").box(hx - .5f, 12.4f, 2.0f, hx + .5f, 12.8f, hz - 1.2f);   // ribbon cable
        // ---- bed + z carriage
        r.sprite("chrome").cylinder(1, 3.0f, 8.2f, 2.6f, .35f, 10.4f, 6).cylinder(1, 9.5f, 8.2f, 2.6f, .35f, 10.4f, 6);
        spr(r, "brass").cylinder(1, 6.25f, 8.2f, 2.6f, .4f, 10.4f, 6);
        r.sprite("cast_iron").box(2.8f, bedTop - 2.4f, 2f, 9.7f, bedTop - 1.5f, 3.9f).box(4.6f, bedTop - 2f, 3.9f, 7.9f, bedTop - 1.2f, 6f);
        r.sprite("carbon").box(2.6f, bedTop - 1.4f, 3.8f, 9.9f, bedTop - .6f, 12.2f);
        spr(r, "pei_plate").box(2.9f, bedTop - .6f, 4.1f, 9.6f, bedTop, 11.9f);
        // ---- the part
        if (showPart && partH > 0.05f) {
            r.push().translate(cx, bedTop, cz); Shapes.draw(r, sh, partH, act, fil); r.pop();
        }
        // ---- LED strip
        spr(r, "led_white").glow(true).tint(act ? 0xFFFFFFFF : 0xFF7C8494).box(2, 13.85f, 14.3f, 10.5f, 14.15f, 14.7f).glow(false).noTint();
        // ---- status lamp
        r.sprite("paint_white").tint(led).glow(true).box(9.2f, 15.2f, 12.6f, 10.6f, 15.6f, 14.2f).noTint().glow(false);
        // ---- side spool tower (turning)
        if (spoolR > 0) {
            float sy = 9.2f, sz = 8f, a = act ? time * 55 : 0;
            r.sprite("paint_dark").box(11.5f, 3, 7.3f, 12.1f, 14.8f, 8.7f);
            r.sprite("chrome").cylinder(0, 13.6f, sy, sz, .6f, 4.4f, 6);
            r.push().rotate(0, a, 0, sy, sz);
            r.sprite("paint_dark").tint(0xFF50565F).cylinder(0, 12.4f, sy, sz, spoolR + 1f, .45f, 14).cylinder(0, 15.1f, sy, sz, spoolR + 1f, .45f, 14).noTint();
            spr(r, "plastic_layers").tint(fil).cylinder(0, 13.75f, sy, sz, spoolR - .4f, 2.4f, 14).noTint();
            r.sprite("paint_white").box(15.3f, sy - spoolR * .8f, sz - .5f, 15.5f, sy - spoolR * .5f, sz + .5f);
            r.sprite("paint_dark");
            for (int k = 0; k < 3; k++) { r.push().rotate(0, k * 120, 0, sy, sz); r.box(15.3f, sy + .8f, sz - .55f, 15.55f, sy + spoolR, sz + .55f); r.pop(); }
            r.pop();
            r.sprite("chrome").cylinder(0, 15.6f, sy, sz, .7f, .3f, 8);
        }
        // ---- glass last (translucent)
        r.sprite("glass").box(2, 3.2f, 15, 10.5f, 14.2f, 15.3f).box(1, 3.2f, 2, 1.3f, 14.2f, 14).box(11.2f, 3.2f, 2, 11.5f, 14.2f, 14);
        r.sprite("chrome").box(9.7f, 6.5f, 15.3f, 10.2f, 11f, 15.7f).box(2, 14f, 15, 10.5f, 14.35f, 15.35f);
        r.sprite("paint_dark").box(2, 3, 15, 10.5f, 3.2f, 15.35f);
    }

    /** The same printer from tools/mesh/shops.py; places and moves as in the boxes above. */
    private static void mesh(RenderCtx r, Mesh m, St s, float time, float prog, boolean showPart, float spoolR, int led, float partH, float bedTop) {
        boolean act = s.active, far = MeshDraw.far(r, 26);
        MeshDraw.part(r, m, far, "dp");
        spr(r.noTint(), "screen_print").glow(true).box(5.6f, .9f, 15.02f, 10.4f, 2.4f, 15.1f, 8);
        spr(r, "bar_green").box(5.7f, 1.0f, 15.1f, 5.7f + 4.6f * Math.max(.02f, showPart ? prog : 0), 1.35f, 15.16f, 8).glow(false);
        float[] pp = act ? path(s.shape, time, 0) : new float[]{2.4f, 2.6f};
        float hx = act ? 6.25f + Math.max(-2.8f, Math.min(2.8f, pp[0])) : 8.2f, hz = act ? 8 + pp[1] : 3.8f;
        MeshDraw.moved(r, m, far, "dp_beam", 0, 0, hz);
        MeshDraw.moved(r, m, far, "dp_head", hx, 0, hz);
        if (act) spr(r, "plastic_hot").glow(true).tint(0xFFFFA050).box(hx - .18f, 9.02f, hz - .18f, hx + .18f, 9.3f, hz + .18f).glow(false).noTint();
        MeshDraw.moved(r, m, far, "dp_bed", 0, bedTop, 0);
        if (showPart && partH > 0.05f) { r.push().translate(6.25f, bedTop, 8); Shapes.draw(r, s.shape, partH, act, s.color()); r.pop(); }
        spr(r, "led_white").glow(true).tint(act ? 0xFFFFFFFF : 0xFF7C8494).box(2, 13.85f, 14, 10.5f, 14.15f, 14.4f);
        r.sprite("paint_white").tint(led).box(9.2f, 15.2f, 12.6f, 10.6f, 15.5f, 14).noTint().glow(false);
        if (spoolR > 0) {
            MeshDraw.part(r, m, far, "dp_arm");
            r.push().translate(0, 9.2f, 8).rotate(0, act ? time * 55 : 0, 0, 0, 0);
            r.pose.scale(1, spoolR / 5.2f, spoolR / 5.2f);
            MeshDraw.part(r, m, far, "dp_spool");
            MeshDraw.part(r, m, far, "dp_fil", s.color(), false);
            r.pop();
        }
        MeshDraw.part(r, m, far, "dp_glass");
    }

    static int ledColor(St s) {
        if (s.active) return 0xFF40FF60;
        return switch (s.status) { case "IDLE", "NO_JOB" -> 0xFFFFB030; default -> 0xFFFF3830; };
    }

    // ------------------------------------------------------------------ desktop printer (1x1x1)
    static final class Desktop implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            St s = state(be, pt);
            desktop(r, s, s.time, s.shown(), s.hasJob, 5.2f, ledColor(s));
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return Printing.PRINTER_LOOP.get(); }
    }

    // ------------------------------------------------------------------ print farm rack (3x1x2)
    static final class Farm implements MachineModel {
        static final int[] SPOOLS = {0xFFE8802A, 0xFF2AA3A0, 0xFFE8ECEF, 0xFF3A3E46, 0xFFD84A3A, 0xFF4AA860};
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            St s = state(be, pt);
            Mesh rack = MeshDraw.pick("shops");
            if (rack != null) { MeshDraw.part(r, rack, MeshDraw.far(be.getBlockPos()), "pf"); r.noTint(); } else {
            // ---- rack frame (blue powder-coated uprights, wire shelves)
            float[] px = {0, 15.6f, 31.1f, 46.8f};
            for (float x : px) for (float z : new float[]{.4f, 14.4f}) spr(r, "rack_blue").box(x, 0.6f, z, x + 1.2f, 32f, z + 1.2f);
            r.sprite("rubber_black");
            for (float x : px) for (float z : new float[]{.5f, 14.5f}) r.cylinder(0, x + .6f, .6f, z + .6f, .6f, 1f, 8);
            for (float y : new float[]{1.4f, 16.1f, 30.9f}) {
                spr(r, "wire_shelf").box(.4f, y, .4f, 47.6f, y + .7f, 15.6f);
                spr(r, "rack_blue").box(.4f, y, 15.2f, 47.6f, y + .7f, 15.6f).box(.4f, y, .4f, 47.6f, y + .7f, .8f);
            }
            }
            // ---- six desktop printers, each out of phase, each its own spool colour
            for (int i = 0; i < 6; i++) {
                int row = i / 3, col = i % 3;
                float ph = frac(s.prog + i / 6f);
                St u = new St(); u.active = s.active; u.hasJob = s.hasJob; u.running = s.running; u.status = s.status; u.shape = s.shape;
                u.time = s.time + i * 0.53f; u.prog = ph;
                float tint = 1f;
                r.push().translate(1.5f + col * 15.5f, row == 0 ? 2.1f : 16.8f, .5f).scale(.9f);
                desktopTinted(r, u, ph, SPOOLS[i], ledColor(u));
                r.pop();
            }
            if (rack == null) {
            // ---- cables, power strips, network
            r.sprite("rubber_black").box(1.3f, 2f, .2f, 2.0f, 31f, .8f).box(16.9f, 2f, .2f, 17.5f, 31f, .8f).box(32.4f, 2f, .2f, 33f, 31f, .8f).box(2f, 15.3f, .2f, 46.4f, 16f, .8f).box(2f, 30f, .2f, 46.4f, 30.5f, .8f);
            r.sprite("paint_blue").box(2f, 9.5f, .2f, 46f, 9.9f, .6f).box(2f, 24.3f, .2f, 46f, 24.7f, .6f);
            for (float x : new float[]{8, 24, 40}) {
                r.sprite("paint_white").box(x, 8, .2f, x + 5, 9.2f, 1.2f).box(x, 22.8f, .2f, x + 5, 24f, 1.2f);
                r.sprite("paint_green").glow(true).box(x + 3.8f, 8.4f, 1.2f, x + 4.4f, 8.8f, 1.35f).box(x + 3.8f, 23.2f, 1.2f, x + 4.4f, 23.6f, 1.35f).glow(false);
            }
            }
            // ---- farm controller + spare spools on top
            if (rack == null) r.sprite("paint_dark").box(17, 31.6f, 3, 31, 35.5f, 11);
            r.sprite("control_screen").glow(true).box(18, 32.3f, 11, 30, 35f, 11.2f, 8).glow(false);
            spr(r, "bar_green").glow(true).box(19, 32.6f, 11.2f, 19 + 10 * (s.active ? Math.max(.05f, s.prog) : 0.0f), 33f, 11.3f, 8).glow(false);
            for (int i = 0; i < 3; i++) {
                spr(r, "plastic_layers").tint(SPOOLS[i]).cylinder(1, 7, 31.6f + 1.3f + i * 2.7f, 7.5f, 3.8f, 2.4f, 14).noTint();
                if (rack == null) r.sprite("paint_dark").cylinder(1, 7, 31.6f + 1.3f + i * 2.7f, 7.5f, 4.2f, .3f, 14);
                spr(r, "plastic_layers").tint(SPOOLS[3 + i]).cylinder(1, 41, 31.6f + 1.3f + i * 2.7f, 7.5f, 3.8f, 2.4f, 14).noTint();
                if (rack == null) r.sprite("paint_dark").cylinder(1, 41, 31.6f + 1.3f + i * 2.7f, 7.5f, 4.2f, .3f, 14);
            }
            spr(r, "logo_layerline").box(18, 17.2f, 15.6f, 30, 18.9f, 15.8f, 8);
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return Printing.PRINTER_LOOP.get(); }
    }

    /** Farm unit: same printer, spool colour overrides the part colour. */
    static void desktopTinted(RenderCtx r, St u, float prog, int col, int led) {
        Shapes.Shape base = u.shape;
        Shapes.Shape tinted = new Shapes.Shape(base.id, base.height, base.fw, base.fd, col, base.metal);
        tinted.pcs.addAll(base.pcs);
        u.shape = tinted;
        desktop(r, u, u.time, u.hasJob ? (u.active ? prog : 1f) : 0f, u.hasJob, 4.3f, led);
    }
}
