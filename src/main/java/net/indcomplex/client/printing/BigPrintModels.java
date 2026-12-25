/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.printing;

import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.printing.Printing;
import net.minecraft.sounds.SoundEvent;

import static net.indcomplex.client.printing.Pm.*;

/** Large-format industrial printer (2x2x3) and metal powder-bed printer (4x2x3). */
final class BigPrintModels {
    private BigPrintModels() {}

    // ------------------------------------------------------------------ large format 32 x 32 x 48
    static final class Large implements MachineModel {
        /** tools/mesh/shops.py: stands inside its own 2 x 2 x 3 blocks (the boxes below reach a block out in front). */
        private static void mesh(MultiblockBlockEntity be, RenderCtx r, Mesh m, St s, float partH) {
            boolean act = s.active, far = MeshDraw.far(be.getBlockPos());
            float prog = s.shown(), bed = 33 - partH;
            r.noTint();
            MeshDraw.part(r, m, far, "lp");
            r.sprite("control_screen").glow(true).box(2, 4, 31.72f, 13, 9.4f, 31.85f, 8);
            spr(r, "bar_green").box(2.6f, 4.4f, 31.85f, 2.6f + 9.8f * Math.max(.02f, prog), 5.2f, 31.95f, 8);
            spr(r, "heater_glow").tint(act ? 0xFFFFFFFF : 0xFF6A6A70).box(3, 13, 1.4f, 29, 34, 1.6f, 8);
            spr(r, "led_white").tint(act ? 0xFFFFFFFF : 0xFF7C8494).box(3, 37.5f, 28.6f, 29, 38, 29.2f).glow(false).noTint();
            float[] pp = act ? path(s.shape, s.time, 0) : new float[]{-3.6f, -3};
            float hx = Math.max(6, Math.min(26, 16 + pp[0] * 2.2f)), hz = Math.max(6, Math.min(26, 16 + pp[1] * 2.2f));
            MeshDraw.moved(r, m, far, "lp_beam", 0, 0, hz);
            MeshDraw.moved(r, m, far, "lp_head", hx, 0, hz);
            MeshDraw.moved(r, m, far, "lp_bed", 0, bed, 0);
            if (s.hasJob && partH > .05f) { r.push().translate(16, bed, 16).scale(2.2f); Shapes.draw(r, s.shape, partH / 2.2f, act, s.color()); r.pop(); }
            for (int i = 0; i < 2; i++) {
                r.push().translate(9 + i * 14, 44, 0).rotate(2, act ? s.time * (i == 0 ? 50 : -44) : 0, 0, 0, 0);
                MeshDraw.part(r, m, far, "lp_spool");
                MeshDraw.part(r, m, far, "lp_fil", i == 0 ? s.color() : 0xFF2AA3A0, false);
                r.pop();
            }
            boolean bad = !act && !s.hasJob;
            r.sprite("paint_green").tint(act ? 0xFF40FF60 : 0xFF204020).glow(act).cylinder(1, 6, 42.8f, 7, 1.2f, 1.5f, 10);
            r.sprite("paint_red").tint(bad ? 0xFFFF3030 : 0xFF401010).glow(bad).cylinder(1, 6, 44.4f, 7, 1.2f, 1.5f, 10).glow(false).noTint();
            MeshDraw.part(r, m, far, "lp_glass");
        }

        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            St s = state(be, pt);
            boolean act = s.active; float prog = s.shown();
            Shapes.Shape sh = s.shape;
            float partH = s.hasJob ? sh.height * 2.2f * prog : 0;      // large bed: part drawn at 2.2x
            Mesh mm = MeshDraw.pick("shops");
            if (mm != null) { mesh(be, r, mm, s, partH); return; }
            // ---- base cabinet
            r.noTint(); spr(r, "printer_shell_white").box(0, 0, 0, 32, 10, 48);
            r.sprite("paint_dark").box(0, 0, 0, 32, 1.2f, 48);
            spr(r, "hazard").box(0, 9.2f, 47.9f, 32, 10, 48.3f, 8);
            r.sprite("control_panel").box(1.5f, 2f, 47.9f, 12.5f, 8f, 48.5f, 8);
            r.sprite("control_screen").glow(true).box(2.2f, 3.4f, 48.5f, 11.8f, 7.4f, 48.7f, 8).glow(false);
            spr(r, "bar_green").glow(true).box(2.6f, 3.8f, 48.7f, 2.6f + 8.8f * Math.max(.02f, prog), 4.6f, 48.85f, 8).glow(false);
            r.sprite("red_button").box(14, 5.2f, 48, 16.4f, 7.6f, 48.8f, 8);
            r.sprite("vent_grille").box(18, 2.5f, 47.9f, 30.5f, 8f, 48.2f, 8);
            spr(r, "logo_layerline").box(18, 8.2f, 48.2f, 30.5f, 9f, 48.3f, 8);
            // ---- chamber frame
            for (float x : new float[]{0, 30.4f}) for (float z : new float[]{0, 46.4f}) spr(r, "aluminum_extrusion").box(x, 10, z, x + 1.6f, 31.2f, z + 1.6f);
            spr(r, "printer_shell_white").box(0, 31.2f, 0, 32, 32, 48);
            r.sprite("paint_dark").box(1.6f, 10, 0, 30.4f, 11, 1.2f);
            // heated back wall glow (heater)
            spr(r, "heater_glow").glow(true).tint(act ? 0xFFFFFFFF : 0xFF9A9AA0).box(1.8f, 11.2f, 1.2f, 30.2f, 30.6f, 1.8f).glow(false).noTint();
            spr(r, "printer_shell_white").box(1.6f, 10, 1.8f, 2.2f, 31.2f, 46.4f).box(29.8f, 10, 1.8f, 30.4f, 31.2f, 46.4f);
            float bedY = 25.6f - partH;
            r.sprite("chrome");
            for (float x : new float[]{4.5f, 27.5f}) for (float z : new float[]{6f, 40f}) r.cylinder(1, x, 17.8f, z, .6f, 15.4f, 6);
            spr(r, "brass").cylinder(1, 16, 17.8f, 23, .7f, 15.4f, 6);
            r.sprite("cast_iron").box(3.5f, bedY - 3.4f, 4.8f, 28.5f, bedY - 2.2f, 41.2f);
            r.sprite("paint_dark").box(2.8f, bedY - 2.2f, 5.2f, 5.8f, bedY - .8f, 6.8f).box(26.2f, bedY - 2.2f, 5.2f, 29.2f, bedY - .8f, 6.8f).box(2.8f, bedY - 2.2f, 39.2f, 5.8f, bedY - .8f, 40.8f).box(26.2f, bedY - 2.2f, 39.2f, 29.2f, bedY - .8f, 40.8f);
            r.sprite("carbon").box(4f, bedY - 2.2f, 5.5f, 28f, bedY - 1.2f, 40.5f);
            spr(r, "pei_plate").box(4.4f, bedY - 1.2f, 6f, 27.6f, bedY, 40f);
            // ---- part
            float pcx = 16, pcz = 23;
            if (s.hasJob && partH > .05f) { r.push().translate(pcx, bedY, pcz).scale(2.2f); Shapes.draw(r, sh, partH / 2.2f, act, s.color()); r.pop(); }
            // ---- gantry: Y rails, X beam, head
            float[] pp = act ? path(sh, s.time, 0) : new float[]{-8, -3};
            float hx = pcx + (act ? pp[0] * 2.2f : -8), hz = pcz + (act ? pp[1] * 2.2f : -3);
            hx = Math.max(5.5f, Math.min(26.5f, hx)); hz = Math.max(7f, Math.min(41f, hz));
            float topY = bedY + partH * 0 + Math.min(30f, 25.6f + 3.5f);   // head sits at the nozzle height (fixed)
            float nozY = 25.6f;
            r.sprite("chrome").cylinder(2, 3.2f, 29, 23, .7f, 41, 6).cylinder(2, 28.8f, 29, 23, .7f, 41, 6);
            r.sprite("paint_dark").box(1.8f, 27.8f, hz - 1.6f, 5.2f, 30.6f, hz + 1.6f).box(26.8f, 27.8f, hz - 1.6f, 30.2f, 30.6f, hz + 1.6f);
            spr(r, "aluminum_extrusion").box(3.5f, 27.9f, hz - 1f, 28.5f, 30.1f, hz + 1f);
            r.sprite("chrome").cylinder(0, 16, 30.6f, hz - 1.2f, .45f, 25, 6);
            r.sprite("rubber_black").box(hx - 1, 31.2f - 0.2f, 2f, hx + 1, 31.4f, hz - 1.4f);
            r.sprite("paint_dark").box(hx - 2.6f, nozY + 1.6f, hz - 2.4f, hx + 2.6f, 30.4f, hz + 2.4f);
            r.sprite("paint_yellow").tint(0xFFE8802A).box(hx - 2f, nozY + 1.6f, hz + 2.4f, hx + 2f, 29f, hz + 3f).noTint();
            r.sprite("vent_grille").box(hx - 1.6f, nozY + 2.2f, hz + 3f, hx + 1.6f, 28.6f, hz + 3.05f, 8);
            spr(r, "brass").glow(act).cylinder(1, hx, nozY + .9f, hz, 1.1f, 1.4f, 8).glow(false);
            spr(r, "brass").cone(1, hx, nozY - .2f, hz, .25f, 1.0f, 1.2f, 8);
            // ---- top dry-box with two spools
            r.sprite("paint_dark").box(2, 32, 4, 30, 33.2f, 20);
            r.sprite("glass").box(2, 33.2f, 4, 30, 34.4f, 20).box(2, 33.2f, 4, 2.3f, 41, 20).box(29.7f, 33.2f, 4, 30, 41, 20).box(2, 33.2f, 19.7f, 30, 41, 20);
            r.sprite("paint_dark").box(2, 40.7f, 4, 30, 41, 20);
            for (int i = 0; i < 2; i++) {
                float sx = 9 + i * 14, a = act ? s.time * (i == 0 ? 50 : -44) : 0;
                r.sprite("chrome").cylinder(2, sx, 37, 12, .5f, 15, 6);
                r.push().rotate(2, a, sx, 37, 12);
                r.sprite("paint_dark").tint(0xFF50565F).cylinder(2, sx, 37, 5.0f, 5.6f, .5f, 16).cylinder(2, sx, 37, 19.0f, 5.6f, .5f, 16).noTint();
                spr(r, "plastic_layers").tint(i == 0 ? s.color() : 0xFF2AA3A0).cylinder(2, sx, 37, 12, 4.8f, 13, 16).noTint();
                r.sprite("paint_dark").box(sx - 1.5f, 36.5f, 5, sx + 1.5f, 37.5f, 19);
                r.pop();
            }
            // ---- exhaust / filter + light stack
            r.sprite("paint_dark").cylinder(1, 26, 33.2f + 2, 40, 2.4f, 4, 10);
            spr(r, "filter_can").cylinder(1, 26, 36.5f, 40, 3.2f, 5, 10);
            r.sprite("chrome").cylinder(1, 6, 35f, 40, .6f, 6, 6);
            r.sprite("paint_green").tint(act ? 0xFF40FF60 : 0xFF204020).glow(act).cylinder(1, 6, 36.5f, 40, 1.4f, 1.6f, 8).glow(false).noTint();
            r.sprite("paint_red").tint(!act && !s.hasJob ? 0xFFFF3030 : 0xFF401010).glow(!act && !s.hasJob).cylinder(1, 6, 38.2f, 40, 1.4f, 1.6f, 8).glow(false).noTint();
            // LED strip
            spr(r, "led_white").glow(true).tint(act ? 0xFFFFFFFF : 0xFF7C8494).box(2.2f, 30.8f, 46f, 29.8f, 31.2f, 46.4f).glow(false).noTint();
            // ---- glass door + sides
            r.sprite("glass").box(2.2f, 11f, 46.4f, 29.8f, 31.2f, 46.9f).box(0.2f, 11, 2, .6f, 31.2f, 46.4f).box(31.4f, 11, 2, 31.8f, 31.2f, 46.4f);
            r.sprite("chrome").box(25.4f, 18f, 46.9f, 26.2f, 26f, 47.6f).box(2.2f, 30.5f, 46.4f, 29.8f, 31.2f, 47f);
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return Printing.PRINTER_LOOP.get(); }
    }

    // ------------------------------------------------------------------ metal powder-bed printer 64 x 32 x 48
    static final class Metal implements MachineModel {
        /** tools/mesh/cells.py: build plate at (32, z 17), inside the 64 x 48 x 32 footprint; recoater built at x 19.5. */
        private void meshPrinter(MultiblockBlockEntity be, RenderCtx r, St s, Mesh mesh) {
            long start = System.nanoTime();
            boolean far = MeshDraw.far(be.getBlockPos()), act = s.active;
            float prog = s.shown(), time = s.time, bx = 32, bz = 17, bed = 20.4f;
            Shapes.Shape sh = s.shape;
            float partH = s.hasJob ? sh.height * 1.6f * prog : 0;
            MeshDraw.part(r, mesh, far, "body");
            MeshDraw.part(r, mesh, far, "lamp_green", act ? 0xFF40FF60 : 0xFF204020, act);
            MeshDraw.part(r, mesh, far, "lamp_red", act ? 0xFFFF3030 : 0xFF401010, act && (int) (time * 2) % 2 == 0);
            float rx = 19.5f + (act ? (float) Math.abs(Math.sin(time * 1.6)) : 0.05f) * 25f;
            MeshDraw.moved(r, mesh, far, "recoater", rx - 19.5f, 0, 0);
            r.noTint();
            if (s.hasJob && partH > .05f) { r.push().translate(bx, bed, bz).scale(1.6f); Shapes.draw(r, sh, partH / 1.6f, act, 0xFFFFFFFF); r.pop(); }
            if (act) {
                float lt = time * 2.3f, lr = 6.2f * (0.6f + 0.4f * (float) Math.sin(time * .7));
                float tx = bx + (float) Math.cos(lt) * lr * Math.min(1, .5f + 0.5f * (float) Math.sin(time * 3.1)), tz = bz + (float) Math.sin(lt * 1.3) * lr;
                float ty = bed + partH + .1f;
                r.sprite("indcomplex:block/printing/laser_white").glow(true).tint(0xFFFF2814);
                beam(r, bx, 34, bz, tx, ty, tz, .4f);
                r.tint(0xFFFFFFFF).box(tx - .9f, ty - .05f, tz - .9f, tx + .9f, ty + .12f, tz + .9f);
                r.tint(0xFFFF9060).box(tx - 1.8f, ty - .02f, tz - 1.8f, tx + 1.8f, ty + .05f, tz + 1.8f).noTint().glow(false);
            }
            r.sprite("control_screen").glow(true).box(52, 17.6f, 30.3f, 62, 26, 30.5f, 8).glow(false);
            spr(r, "bar_green").glow(true).box(53, 18.8f, 30.5f, 53 + 8 * Math.max(.02f, prog), 20.1f, 30.65f, 8).glow(false);
            spr(r, "logo_layerline").box(26, 36.3f, 30, 38, 38.7f, 30.2f, 8);
            MeshDraw.part(r, mesh, far, "glass");
            r.noTint();
            MeshDebug.drawn(start);
        }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            St s = state(be, pt);
            boolean act = s.active; float prog = s.shown();
            Shapes.Shape sh = s.shape;
            float partH = s.hasJob ? sh.height * 1.6f * prog : 0;
            float time = s.time;
            Mesh mesh = MeshDraw.pick("metal_3d_printer");
            if (mesh != null) { meshPrinter(be, r, s, mesh); return; }
            // ---- left: argon bottles + chiller
            r.noTint();
            r.sprite("paint_dark").box(0, 0, 0, 14, 1, 48);
            for (int i = 0; i < 3; i++) {
                float bz = 10 + i * 13;
                spr(r, "gas_bottle").cylinder(1, 6, 13, bz, 4, 26, 12);
                spr(r, "gas_bottle").cone(1, 6, 27.5f, bz, 4, 1.4f, 3, 12);
                r.sprite("chrome").cylinder(1, 6, 29.4f, bz, 1.1f, 1.2f, 8);
                r.sprite("paint_red").box(5f, 29.8f, bz - .3f, 7f, 30.4f, bz + 2f);
            }
            r.sprite("chrome").cylinder(0, 7, 30.2f, 10, .35f, 8f, 6).cylinder(2, 14, 30.2f, 10, .35f, 4f, 6);
            r.sprite("paint_yellow").box(0, 1, 2, 1, 4, 46);
            // ---- main machine cabinet (x 14..50)
            spr(r, "printer_shell_white").box(14, 0, 0, 50, 16, 48);
            spr(r, "hazard").box(14, 15f, 47.9f, 50, 16, 48.3f, 8);
            r.sprite("paint_dark").box(14, 0, 0, 50, 1.2f, 48);
            r.sprite("vent_grille").box(15.5f, 2, 47.9f, 27, 12, 48.2f, 8);
            spr(r, "logo_layerline").box(30, 4, 48f, 48, 8.5f, 48.2f, 8);
            // ---- build chamber on top (x 17..47)
            spr(r, "printer_shell_white").box(14, 16, 0, 50, 32, 4).box(14, 16, 4, 17, 32, 48).box(47, 16, 4, 50, 32, 48);
            spr(r, "printer_shell_white").box(17, 31, 4, 47, 32, 9).box(17, 31, 39, 47, 32, 48).box(17, 31, 9, 21, 32, 39).box(43, 31, 9, 47, 32, 39);
            r.sprite("glass").box(21, 31.2f, 9, 43, 31.8f, 39);
            spr(r, "led_white").glow(true).tint(act ? 0xFFFFFFFF : 0xFFA0A8B8).box(21, 30.5f, 10, 22, 31, 38).box(42, 30.5f, 10, 43, 31, 38).glow(false).noTint();
            // inside: dark walls
            r.sprite("paint_light").box(17, 16, 4, 47, 31, 5).box(17, 16.1f, 5, 18, 31, 47).box(46, 16.1f, 5, 47, 31, 47);
            // powder bed (circular, recessed)
            float bx = 32, bz = 25;
            r.sprite("cast_iron").box(18, 16, 6, 46, 18, 44);
            spr(r, "powder_bed").cylinder(1, bx, 18.3f, bz, 10.2f, .6f, 24);
            r.sprite("chrome").cylinder(1, bx, 18.4f, bz, 10.8f, .25f, 24);
            // powder feed bins at both sides
            spr(r, "powder_bed").box(19, 18f, 12, 22, 19.2f, 38).box(42, 18f, 12, 45, 19.2f, 38);
            // part rising: stylised, part grows above the powder surface
            if (s.hasJob && partH > .05f) { r.push().translate(bx, 18.6f, bz).scale(1.6f); Shapes.draw(r, sh, partH / 1.6f, act, 0xFFFFFFFF); r.pop(); }
            // recoater blade sweeps once per layer
            float sweep = act ? (float) Math.abs(Math.sin(time * 1.6)) : 0.05f;
            float rx = 19.5f + sweep * 25f;
            r.sprite("paint_dark").box(rx - .9f, 18.9f, 8, rx + .9f, 21.6f, 42);
            r.sprite("chrome").box(rx - .35f, 18.65f, 8.5f, rx + .35f, 19f, 41.5f);
            r.sprite("chrome").cylinder(2, 32, 20.6f, 7, .4f, 30, 6).cylinder(2, 32, 20.6f, 43, .4f, 30, 6);
            r.sprite("paint_dark").box(rx - 1.4f, 19.8f, 6.3f, rx + 1.4f, 21.8f, 8).box(rx - 1.4f, 19.8f, 42, rx + 1.4f, 21.8f, 43.7f);
            // ---- galvo laser tower + beam
            r.sprite("paint_dark").cylinder(1, bx, 29f, bz, 3.4f, 4f, 12);
            r.sprite("paint_blue").box(bx - 3.2f, 30.6f, bz - 3.2f, bx + 3.2f, 31f, bz + 3.2f);
            r.sprite("chrome").cylinder(1, bx, 27.2f, bz, 1.4f, 2.2f, 10);
            r.sprite("glass").cylinder(1, bx, 26.2f, bz, 1.0f, .5f, 10);
            // laser spot (rastering) and beam
            float tx = bx, tz = bz;
            if (act) {
                float lt = time * 2.3f, lr = 6.2f * (0.6f + 0.4f * (float) Math.sin(time * .7));
                tx = bx + (float) Math.cos(lt) * lr * Math.min(1, .5f + 0.5f * (float) Math.sin(time * 3.1)); tz = bz + (float) Math.sin(lt * 1.3) * lr;
                float ty = 18.9f + partH + .1f;
                r.sprite("indcomplex:block/printing/laser_white").glow(true).tint(0xFFFF2814);
                beam(r, bx, 25.9f, bz, tx, ty, tz, .4f);
                r.tint(0xFFFFFFFF).box(tx - .9f, ty - .05f, tz - .9f, tx + .9f, ty + .12f, tz + .9f);
                r.tint(0xFFFF9060).box(tx - 1.8f, ty - .02f, tz - 1.8f, tx + 1.8f, ty + .05f, tz + 1.8f).noTint().glow(false);
            }
            // ---- large viewing window at front
            spr(r, "printer_shell_white").box(17, 16, 44, 47, 18.4f, 48).box(17, 30.2f, 44, 47, 31.2f, 48).box(17, 18.4f, 44, 18.4f, 30.2f, 48).box(45.6f, 18.4f, 44, 47, 30.2f, 48);
            r.sprite("glass").box(18.4f, 18.4f, 47.2f, 45.6f, 30.2f, 47.6f);
            r.sprite("chrome").box(18.2f, 18.2f, 47.6f, 45.8f, 18.7f, 48.2f).box(18.2f, 29.9f, 47.6f, 45.8f, 30.4f, 48.2f).box(18.2f, 18.4f, 47.6f, 18.7f, 30.2f, 48.2f).box(45.3f, 18.4f, 47.6f, 45.8f, 30.2f, 48.2f);
            r.sprite("chrome").box(31, 12.5f, 47.9f, 41, 13.4f, 48.7f);
// ---- right: filter + control cabinet
            spr(r, "printer_shell_white").box(50, 0, 0, 64, 20, 26);
            r.sprite("paint_dark").box(50, 0, 0, 64, 1.2f, 26);
            spr(r, "filter_can").cylinder(1, 56.5f, 11, 13, 5.5f, 22, 14);
            spr(r, "filter_can").cylinder(1, 56.5f, 22.3f, 13, 3f, 3, 12);
            r.sprite("chrome").cylinder(0, 50, 18f, 13, .6f, 2f, 6);
            r.sprite("paint_dark").box(50, 0, 26, 64, 28, 48);
            spr(r, "printer_shell").box(50.5f, 1, 26.5f, 63.5f, 27.5f, 48);
            r.sprite("control_screen").glow(true).box(52, 15, 48, 62, 24, 48.2f, 8).glow(false);
            spr(r, "bar_green").glow(true).box(53, 16.3f, 48.2f, 53 + 8 * Math.max(.02f, prog), 17.6f, 48.35f, 8).glow(false);
            r.sprite("control_panel").box(52, 6, 47.9f, 62, 13, 48.3f, 8);
            r.sprite("red_button").cylinder(2, 60.5f, 11.2f, 48.4f, 1.2f, 1, 10);
            r.sprite("paint_dark").box(52, 2.5f, 47.9f, 62, 4.5f, 48.2f, 8);
            // warning light stack on top of cabinet
            r.sprite("chrome").cylinder(1, 60, 29.5f, 36, .6f, 3, 6);
            r.sprite("paint_green").tint(act ? 0xFF40FF60 : 0xFF204020).glow(act).cylinder(1, 60, 31.5f, 36, 1.5f, 2, 8).glow(false);
            r.sprite("paint_red").tint(act ? 0xFFFF3030 : 0xFF401010).glow(act && ((int) (time * 2) % 2 == 0)).cylinder(1, 60, 33.5f, 36, 1.5f, 2, 8).glow(false).noTint();
            // conduit links
            r.sprite("rubber_black").box(14, 12, 2, 14.4f, 28, 2.6f);
            r.sprite("chrome").cylinder(0, 14.2f, 22, 4, .5f, 1f, 6);
            // chamber glass window over the top: see-through side panel
            r.sprite("glass").box(14.1f, 17, 6, 14.4f, 30, 44).box(49.6f, 17, 6, 49.9f, 30, 44);
        }
        @Override public int effect() { return 2; }
        @Override public SoundEvent loopSound() { return Printing.PRINTER_LOOP.get(); }
    }
}
