/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.power;

import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.Power;

/** The six generator models: real-size machines with moving parts. Model space: x right, y up, z toward the front (pixels, 16 = 1 m). */
public final class GenModels {
    private GenModels() {}

    static float sp(MultiblockBlockEntity be, float pt) { return ((GeneratorBE) be).speed; }
    /** spinning angle in degrees, advancing with the run speed */
    static float ang(MultiblockBlockEntity be, float pt, float mul) { return ((GeneratorBE) be).animProgress(pt) * 360f * mul; }

    /** round fan: n blades on a hub, rotates about the x axis through (cx, cy, cz) */
    static void fanX(RenderCtx r, float cx, float cy, float cz, float rad, float deg, int n, String sprite) {
        r.push().rotate(0, deg, cx, cy, cz).sprite(sprite);
        for (int i = 0; i < n; i++) {
            r.push().rotate(0, i * 360f / n, cx, cy, cz).rotate(1, 18, cx, cy + rad / 2, cz).box(cx - 0.4f, cy + 1.2f, cz - rad * 0.22f, cx + 0.4f, cy + rad, cz + rad * 0.22f).pop();
        }
        r.sprite("chrome").cylinder(0, cx, cy, cz, 1.6f, 1.4f, 8);
        r.pop();
    }
    static void led(RenderCtx r, boolean on, float x, float y, float z, int faces) {
        r.sprite(on ? "paint_green" : "paint_red").glow(on).box(x, y, z, x + 1.4f, y + 1.4f, z + 0.5f, faces).glow(false);
    }

    // ================================================================ portable
    public static final class Portable implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return Power.GEN_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                GeneratorBE g = (GeneratorBE) be0;
                MeshDraw.part(r, mm, far, "gp");
                r.push().translate(0, g.running ? (float) Math.sin(g.animTime(pt) * 55) * 0.12f * g.speed : 0, 0);
                MeshDraw.part(r, mm, far, "gp_core");
                led(r, g.running, 10.7f, 7, 12.55f, 8);
                r.pop();
                return;
            }
            GeneratorBE be = (GeneratorBE) be0;
            float sh = be.running ? (float) Math.sin(be.animTime(pt) * 55) * 0.12f * be.speed : 0;
            // tube frame + feet
            r.sprite("steel_bare");
            r.box(1.2f, 1.5f, 2, 2.4f, 2.7f, 14).box(13.6f, 1.5f, 2, 14.8f, 2.7f, 14);
            r.box(1.2f, 1.5f, 2, 2.4f, 13, 3.2f).box(13.6f, 1.5f, 2, 14.8f, 13, 3.2f).box(1.2f, 1.5f, 12.8f, 2.4f, 13, 14).box(13.6f, 1.5f, 12.8f, 14.8f, 13, 14);
            r.box(1.2f, 11.8f, 2, 14.8f, 13, 3.2f).box(1.2f, 11.8f, 12.8f, 14.8f, 13, 14).box(1.2f, 11.8f, 3.2f, 2.4f, 13, 12.8f).box(13.6f, 11.8f, 3.2f, 14.8f, 13, 12.8f);
            r.sprite("rubber_black").box(1, 0, 2.5f, 3.2f, 1.6f, 4.5f).box(12.8f, 0, 2.5f, 15, 1.6f, 4.5f).box(1, 0, 11.5f, 3.2f, 1.6f, 13.5f).box(12.8f, 0, 11.5f, 15, 1.6f, 13.5f);
            r.push().translate(0, sh, 0);
            // engine + alternator + tank
            r.sprite("paint_dark").box(3.4f, 2.7f, 3.6f, 12.6f, 4, 12.4f);
            r.sprite("paint_red").box(4, 4, 4.2f, 12, 9.4f, 11.8f);
            r.sprite("cast_iron").box(4.4f, 9.4f, 5, 8.6f, 10.4f, 11);                       // head cover
            r.sprite("copper_coil").cylinder(2, 8.2f, 6.4f, 12.6f, 3.6f, 3, 12);               // alternator drum at the front
            r.sprite("paint_dark").cylinder(2, 8.2f, 6.4f, 14.1f, 3.9f, 0.6f, 12);
            r.sprite("paint_yellow").box(4, 9.6f, 4.4f, 12, 12.2f, 11.6f);                    // fuel tank
            r.sprite("paint_dark").cylinder(1, 10.2f, 12.6f, 8, 1f, 1.2f, 8);                   // cap
            r.sprite("chrome").cylinder(1, 6.2f, 8.5f, 6f, 1.1f, 3f, 8);                       // muffler
            // flywheel + recoil starter
            r.push().rotate(0, ang(be, pt, 6), 12.9f, 6.6f, 7f).sprite("steel_bare").cylinder(0, 12.9f, 6.6f, 7f, 2.6f, 0.8f, 10).sprite("paint_dark").box(12.5f, 6f, 6.2f, 13.3f, 7.2f, 7.8f).pop();
            r.sprite("paint_dark").cylinder(0, 13.4f, 6.6f, 7f, 3.1f, 0.5f, 10);
            // control plate at the front: outlet, switch, led
            r.sprite("control_panel").box(10.2f, 5.2f, 12.2f, 12.4f, 8.2f, 12.6f, 8).sprite("rubber_black").box(10.8f, 5.8f, 12.6f, 11.8f, 6.8f, 12.9f, 8);
            led(r, be.running, 10.8f, 7.2f, 12.6f, 8);
            r.pop();
        }
    }

    // ================================================================ diesel
    public static final class Diesel implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return Power.GEN_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                GeneratorBE g = (GeneratorBE) be0;
                MeshDraw.part(r, mm, far, "gd");
                r.push().translate(0, g.running ? (float) Math.sin(g.animTime(pt) * 40) * 0.07f * g.speed : 0, 0);
                MeshDraw.part(r, mm, far, "gd_body");
                r.sprite("control_screen").glow(g.running).box(39.2f, 15, 30.5f, 44, 21, 30.65f, 8).glow(false);
                led(r, g.running, 39.6f, 10.4f, 30.6f, 8); r.sprite("red_button").box(42, 10.4f, 30.6f, 43.4f, 11.8f, 31, 8);
                r.push().translate(47.7f, 15, 16).rotate(0, ang(g, pt, 9), 0, 0, 0);
                MeshDraw.part(r, mm, far, "gd_fan");
                r.pop().pop();
                return;
            }
            GeneratorBE be = (GeneratorBE) be0;
            float sh = be.running ? (float) Math.sin(be.animTime(pt) * 40) * 0.07f * be.speed : 0;
            r.sprite("paint_dark").box(0, 0, 0, 48, 3, 32);                                       // skid
            r.sprite("steel_bare").box(0, 0, 0, 48, 0.6f, 4).box(0, 0, 28, 48, 0.6f, 32);
            r.push().translate(0, sh, 0);
            r.sprite("paint_yellow").box(1, 3, 2, 47, 27, 30);                                    // canopy
            r.sprite("paint_dark").box(0.6f, 26, 1.6f, 47.4f, 27.6f, 30.4f);                        // roof edge
            r.sprite("paint_dark").box(0.6f, 3, 1.6f, 47.4f, 4.4f, 30.4f);
            for (int i = 0; i < 3; i++) {                                                        // doors on the front
                float x = 3 + i * 12;
                r.sprite("paint_yellow").box(x, 6, 30, x + 11, 24, 30.35f, 8);
                r.sprite("vent_grille").box(x + 1.5f, 15, 30.35f, x + 9.5f, 22, 30.6f, 8);
                r.sprite("chrome").box(x + 8.4f, 9, 30.35f, x + 9.2f, 12.5f, 30.9f, 8);
                r.sprite("paint_dark").box(x - 0.4f, 6, 30.2f, x, 24, 30.5f, 8);
            }
            r.sprite("control_panel").box(38, 9, 30.35f, 45.5f, 23, 30.7f, 8);
            r.sprite("control_screen").glow(be.running).box(39, 15, 30.7f, 44.5f, 21, 30.9f, 8).glow(false);
            led(r, be.running, 39.5f, 11, 30.7f, 8); r.sprite("red_button").box(42.5f, 11, 30.7f, 44, 12.5f, 31.1f, 8);
            r.sprite("vent_grille").box(3, 16, 1.6f, 36, 24, 1.9f, 4);                             // back louvres
            // exhaust: silencer and stack through the roof
            r.sprite("paint_dark").cylinder(1, 38, 31, 10, 3.2f, 9, 12);
            r.sprite("steel_bare").cylinder(1, 38, 38, 10, 1.3f, 7, 8);
            r.sprite("rust").cylinder(1, 38, 41.8f, 10, 1.6f, 1, 8);
            r.sprite("chrome").cylinder(1, 12, 28.5f, 24, 1.1f, 1.8f, 8).box(11, 27.6f, 21, 13, 28.6f, 27);       // fuel filler
            r.sprite("steel_bare").box(2, 27.6f, 3, 4, 29.4f, 5).box(44, 27.6f, 3, 46, 29.4f, 5).box(2, 27.6f, 27, 4, 29.4f, 29).box(44, 27.6f, 27, 46, 29.4f, 29);   // lifting eyes
            // radiator end with a spinning fan
            r.sprite("paint_dark").box(47, 5, 5, 48, 25, 27);
            r.sprite("grating").box(47.2f, 7, 7, 47.6f, 23, 25);
            fanX(r, 47.1f, 15, 16, 8.5f, ang(be, pt, 9), 7, "steel_bare");
            r.sprite("chrome").cylinder(0, 47.9f, 15, 16, 9.6f, 0.4f, 16);
            r.pop();
            // fuel tank under the canopy's front edge
            r.sprite("paint_dark").box(4, 0.6f, 8, 36, 3, 24);
        }
    }

    // ================================================================ solar
    public static final class Solar implements MachineModel {
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                GeneratorBE g = (GeneratorBE) be0;
                float d = g.getLevel() == null ? 6000 : (g.getLevel().getDayTime() % 24000);
                float tr = Math.max(-1, Math.min(1, (d - 6000) / 5500f)) * 32f;
                MeshDraw.part(r, mm, far, "so");
                for (int row = 0; row < 2; row++) for (int i = 0; i < 4; i++) {
                    float zc = row == 0 ? 26 : 8, yb = row == 0 ? 8 : 15, x0 = 1.5f + i * 15.2f;
                    r.push().rotate(0, 32, 0, yb + 2, zc).push().rotate(2, tr * 0.4f, x0 + 7, yb + 3.5f, zc);
                    MeshDraw.moved(r, mm, far, "so_panel", x0 + 7.2f, yb + 2.7f, zc);
                    r.pop().pop();
                }
                r.sprite("control_screen").glow(g.running).box(54, 10, 46, 60, 12.6f, 46.2f, 8).glow(false);
                led(r, g.running, 60.2f, 1.6f, 45.8f, 8);
                return;
            }
            GeneratorBE be = (GeneratorBE) be0;
            float day = be.getLevel() == null ? 6000 : (be.getLevel().getDayTime() % 24000);
            float track = Math.max(-1, Math.min(1, (day - 6000) / 5500f)) * 32f;       // follows the sun east to west
            r.sprite("concrete");
            for (int i = 0; i < 4; i++) { r.box(3 + i * 16, 0, 5, 7 + i * 16, 1.5f, 9).box(3 + i * 16, 0, 27, 7 + i * 16, 1.5f, 31); }
            for (int row = 0; row < 2; row++) {
                float zc = row == 0 ? 26 : 8, yb = row == 0 ? 8 : 15;
                // rack
                r.sprite("steel_bare");
                for (int i = 0; i < 5; i++) r.box(2 + i * 15, 1.5f, zc - 0.6f, 3.4f + i * 15, yb + 2, zc + 0.6f);
                r.sprite("paint_dark").box(1, yb + 1.4f, zc - 0.8f, 63, yb + 3, zc + 0.8f);
                for (int i = 0; i < 4; i++) {
                    float x0 = 1.5f + i * 15.2f;
                    r.push().rotate(0, 32, 0, yb + 2, zc);
                    r.push().rotate(2, track * 0.4f, x0 + 7, yb + 3.5f, zc);
                    r.sprite("steel_bare").box(x0, yb + 2, zc - 13, x0 + 14.4f, yb + 3.4f, zc + 13);
                    r.sprite("solar_blue").box(x0 + 0.6f, yb + 3.4f, zc - 12.4f, x0 + 13.8f, yb + 3.8f, zc + 12.4f, 2);
                    r.pop().pop();
                }
            }
            // inverter + meter box
            r.sprite("paint_white").box(52, 0, 38, 62, 14, 46);
            r.sprite("paint_dark").box(51.6f, 13.2f, 37.6f, 62.4f, 14.4f, 46.4f);
            r.sprite("vent_grille").box(53, 3, 46, 61, 9, 46.3f, 8);
            r.sprite("control_screen").glow(be.running).box(54, 10, 46, 60, 12.6f, 46.3f, 8).glow(false);
            led(r, be.running, 60.4f, 2.2f, 46.1f, 8);
            r.sprite("pipe_steel").cylinder(1, 8, 4, 38, 0.9f, 8, 8).cylinder(0, 30, 0.9f, 38, 0.9f, 44, 8);
        }
    }

    // ================================================================ wind
    public static final class Wind implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return Power.TURBINE_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                MeshDraw.part(r, mm, far, "wi");
                r.sprite("paint_red").glow(true).cylinder(1, 8, 156.5f, 0, 0.6f, 1.8f, 8).glow(false);
                r.push().translate(8, 150, 0).rotate(2, ang((GeneratorBE) be0, pt, 1), 0, 0, 0);
                MeshDraw.part(r, mm, far, "wi_rotor");
                r.pop();
                return;
            }
            GeneratorBE be = (GeneratorBE) be0;
            r.sprite("concrete").box(0.5f, 0, 0.5f, 15.5f, 3, 15.5f);
            r.sprite("paint_white").cone(1, 8, 80, 8, 6.6f, 3.6f, 150, 14);
            r.sprite("paint_red");
            r.cone(1, 8, 108, 8, 5.4f, 5.15f, 6, 14).cone(1, 8, 124, 8, 4.9f, 4.7f, 6, 14).cone(1, 8, 140, 8, 4.4f, 4.25f, 6, 14);
            r.sprite("paint_dark").box(6.2f, 3, 14.1f, 9.8f, 15, 14.6f, 8);                         // door
            r.sprite("steel_bare").box(7.7f, 8, 14.6f, 8.3f, 10, 14.9f, 8);
            // nacelle
            float yh = 150;
            r.sprite("paint_white").box(3.6f, yh - 6, -3, 12.4f, yh + 5, 15);
            r.sprite("paint_light").box(3, yh + 5, -3, 13, yh + 5.8f, 15, 0b111110).box(4.2f, yh - 6.6f, -1, 11.8f, yh - 6, 13, 0b111101);
            r.sprite("vent_grille").box(3.4f, yh - 2, 2, 3.6f, yh + 2, 10, 16).box(12.4f, yh - 2, 2, 12.6f, yh + 2, 10, 32);
            r.sprite("paint_red").glow(true).box(7.4f, yh + 5.8f, -1, 8.6f, yh + 7.4f, 0.2f).glow(false);   // warning light
            r.sprite("steel_bare").cylinder(1, 8, yh + 7, 14.5f, 0.3f, 4.5f, 6);                  // anemometer
            r.box(6, yh + 9, 13.6f, 10, yh + 9.4f, 15).box(6.1f, yh + 9, 13.4f, 6.5f, yh + 9.5f, 14.6f);
            // hub + blades
            float a = ang(be, pt, 1);
            r.push().rotate(2, a, 8, yh, 0);
            r.sprite("paint_white").cone(2, 8, yh, 17, 4.6f, 3.4f, 4, 12).cone(2, 8, yh, 21, 3.4f, 0.6f, 5, 12);
            for (int i = 0; i < 3; i++) {
                r.push().rotate(2, i * 120, 8, yh, 0);
                r.push().rotate(1, 6, 8, yh + 4, 17);
                float z0 = 16.4f, z1 = 17.8f;
                r.sprite("paint_white").box(7f, yh + 3.5f, z0 - 0.4f, 9f, yh + 14, z1 + 0.5f);
                r.box(6.6f, yh + 14, z0 - 0.7f, 9.4f, yh + 34, z1 + 0.1f);
                r.box(7.0f, yh + 34, z0 - 0.5f, 9.0f, yh + 54, z1);
                r.box(7.4f, yh + 54, z0 - 0.3f, 8.8f, yh + 72, z1 - 0.2f);
                r.sprite("paint_red").box(7.5f, yh + 66, z0 - 0.35f, 8.7f, yh + 72, z1 - 0.15f);
                r.pop().pop();
            }
            r.pop();
        }
    }

    // ================================================================ steam
    public static final class Steam implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return Power.TURBINE_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                GeneratorBE g = (GeneratorBE) be0;
                MeshDraw.part(r, mm, far, "st");
                r.sprite("firebrick").glow(g.running).box(0.25f, 8.4f, 12, 0.4f, 14.2f, 20, 16);
                if (g.running) r.sprite("flame").glow(true).box(0.1f, 9, 13, 0.25f, 13, 19, 16);
                float wl = g.water > 0 ? 7 : 1;
                r.glow(false).sprite("paint_blue").cylinder(1, 19.5f, 11 + wl / 2, 26.4f, 0.6f, wl, 8);
                r.push().rotate(2, g.running ? 40 + (float) Math.sin(g.animTime(pt) * 3) * 4 : -40, 13, 21, 26.4f).sprite("red_button").box(12.8f, 21, 26.3f, 13.2f, 22.8f, 26.5f).pop();
                r.push().translate(47.6f, 16, 16).rotate(0, ang(g, pt, 14), 0, 0, 0);
                MeshDraw.part(r, mm, far, "st_cpl");
                r.pop();
                led(r, g.running, 62.4f, 14, 25, 32);
                if (g.pump) pump(r, g.running, ang(g, pt, 14));
                return;
            }
            GeneratorBE be = (GeneratorBE) be0;
            r.sprite("concrete").box(0, 0, 0, 64, 2, 32);
            r.sprite("paint_dark").box(2, 2, 3, 62, 5, 29);
            // boiler drum on saddles, firebox behind it
            r.sprite("paint_dark").box(5, 5, 6, 9, 9, 26).box(23, 5, 6, 27, 9, 26);
            r.sprite("paint_navy").cylinder(0, 16, 17.5f, 16, 9.4f, 28, 16);
            r.sprite("chrome").cylinder(0, 7, 17.5f, 16, 9.8f, 1.4f, 16).cylinder(0, 16, 17.5f, 16, 9.8f, 1.4f, 16).cylinder(0, 25, 17.5f, 16, 9.8f, 1.4f, 16);
            r.sprite("paint_navy").cylinder(1, 11, 28, 16, 3.6f, 7, 12);                          // steam dome
            r.sprite("chrome").cylinder(1, 11, 32, 16, 1f, 3, 8);                                  // safety valve
            r.sprite("cast_iron").box(1, 5, 8, 3, 25, 24).sprite("firebrick").box(0.4f, 7, 10, 1, 17, 22);    // firebox end
            r.sprite("paint_dark").box(0.4f, 7, 10, 1.1f, 17, 22, 16);
            r.sprite("firebrick").glow(be.running).box(0.2f, 8.5f, 12, 0.6f, 14, 20, 16).glow(false);
            if (be.running) r.sprite("flame").glow(true).box(0.1f, 9, 13, 0.5f, 12.5f, 19, 16).glow(false);
            r.sprite("paint_dark").cylinder(1, 6, 36, 16, 3.2f, 28, 12);                          // chimney from the firebox
            r.sprite("steel_bare").cylinder(1, 6, 50.2f, 16, 3.6f, 1.6f, 12);
            // sight glass + gauges
            r.sprite("glass").box(18.5f, 10, 25.7f, 20.5f, 22, 26.5f, 8).sprite("paint_blue").box(18.7f, 10.2f, 25.9f, 20.3f, 10.2f + (be.water > 0 ? 7 : 1), 26.3f, 8);
            r.sprite("chrome").cylinder(2, 13, 21, 25.8f, 2.4f, 0.8f, 12).sprite("control_screen").cylinder(2, 13, 21, 26.3f, 1.9f, 0.4f, 12);
            r.push().rotate(2, be.running ? 40 + (float) Math.sin(be.animTime(pt) * 3) * 4 : -40, 13, 21, 26.6f).sprite("red_button").box(12.8f, 21, 26.5f, 13.2f, 22.8f, 26.8f).pop();
            // steam line to the turbine
            r.sprite("pipe_steel").cylinder(1, 28, 37, 16, 0.9f, 0.1f, 6);
            r.sprite("pipe_steel").cylinder(0, 21, 32.5f, 16, 1.3f, 24, 8).cylinder(1, 32.5f, 28, 16, 1.3f, 9, 8).cylinder(0, 38, 24, 16, 1.3f, 12, 8);
            r.sprite("chrome").cylinder(0, 33, 32.5f, 16, 1.9f, 1.2f, 8);
            // turbine casing, coupling, generator
            r.sprite("paint_dark").box(31, 5, 8, 36, 9, 24).box(49, 5, 8, 53, 9, 24);
            r.sprite("cast_iron").cylinder(0, 38, 16, 16, 6.8f, 14, 14).sprite("steel_bare").cylinder(0, 38, 16, 16, 7.2f, 1, 14).cylinder(0, 31.5f, 16, 16, 7.2f, 1, 14).cylinder(0, 44.5f, 16, 16, 7.2f, 1, 14);
            r.sprite("cast_iron").box(33, 14, 14, 37, 30, 18);
            r.push().rotate(0, ang(be, pt, 14), 47.5f, 16, 16).sprite("steel_bare").cylinder(0, 47.5f, 16, 16, 4.4f, 1.6f, 12).sprite("paint_dark").box(47, 11.8f, 15.3f, 48, 20.2f, 16.7f).box(47, 15.3f, 11.8f, 48, 16.7f, 20.2f).pop();
            r.sprite("paint_dark").cylinder(0, 47.5f, 16, 16, 1.8f, 7, 8);
            r.sprite("paint_green").cylinder(0, 56, 16.5f, 16, 8.6f, 14, 16);
            r.sprite("paint_dark").cylinder(0, 49.8f, 16.5f, 16, 8.9f, 1.4f, 16).cylinder(0, 62.2f, 16.5f, 16, 8.9f, 1.4f, 16);
            r.sprite("vent_grille").box(52, 15, 7.7f, 62, 24.5f, 7.9f, 16 | 4).box(52, 15, 24.1f, 62, 24.5f, 24.3f, 8);
            r.sprite("paint_red").box(52, 25.2f, 13, 61, 28, 20);                                  // terminal box
            led(r, be.running, 62.4f, 14, 25, 32);
            if (be.pump) pump(r, be.running, ang(be, pt, 14));
        }

        /** 043: the feed-water pump on the front edge of the slab: well pipe, pump, motor, and the pipe up into the boiler. Inside the turbine's own footprint. */
        static void pump(RenderCtx r, boolean on, float ang) {
            r.glow(false).sprite("cast_iron").box(27, 2, 26.6f, 40, 5.2f, 31.4f);                                    // plinth
            // pump: volute with flange, foot
            r.sprite("paint_blue").cylinder(0, 31, 7.9f, 29, 2.5f, 2.2f, 14).box(30, 5.2f, 27.6f, 32, 6.4f, 30.4f);
            r.sprite("steel_bare").cylinder(0, 29.7f, 7.9f, 29, 1.5f, 0.6f, 10);
            // coupling, motor with fan cover, terminal box and lamp
            r.push().rotate(0, ang, 32.7f, 7.9f, 29).sprite("chrome").cylinder(0, 32.7f, 7.9f, 29, 0.7f, 1.4f, 8).sprite("paint_dark").box(32.4f, 6.9f, 28.8f, 33, 8.9f, 29.2f).pop();
            r.sprite("paint_green").cylinder(0, 36, 7.9f, 29, 2.1f, 5.2f, 14).box(34.2f, 5.2f, 27.6f, 37.8f, 6.2f, 30.4f);
            r.sprite("paint_dark").cylinder(0, 34.4f, 7.9f, 29, 2.3f, 0.5f, 14).cylinder(0, 37.4f, 7.9f, 29, 2.3f, 0.5f, 14).cylinder(0, 39, 7.9f, 29, 2.2f, 0.9f, 14);
            r.sprite("paint_dark").box(35, 9.8f, 28, 37, 11.2f, 30);
            r.sprite(on ? "paint_green" : "paint_red").glow(on).box(35.6f, 10.1f, 30, 36.4f, 10.9f, 30.2f).glow(false);
            // suction from the ground, delivery with a valve up and into the boiler
            r.sprite("pipe_steel").cylinder(0, 28.7f, 7.9f, 29, 0.8f, 1.8f, 8).cylinder(1, 28, 5.2f, 29, 0.8f, 6.6f, 8);
            r.sprite("pipe_steel").cylinder(1, 31, 11.7f, 29, 0.8f, 3.4f, 8).cylinder(0, 26.6f, 13.2f, 29, 0.8f, 10.2f, 8).cylinder(2, 22.3f, 13.2f, 26.6f, 0.8f, 6.2f, 8);
            r.sprite("chrome").cylinder(1, 28, 5.4f, 29, 1.3f, 0.5f, 10).cylinder(1, 31, 10.6f, 29, 1.3f, 0.5f, 10).cylinder(0, 25.2f, 13.2f, 29, 1.2f, 1.6f, 10).cylinder(2, 22.3f, 13.2f, 24.4f, 1.4f, 0.5f, 10);
            r.sprite("chrome").cylinder(1, 25.2f, 14.9f, 29, 0.25f, 1.8f, 6).sprite("paint_red").cylinder(1, 25.2f, 15.8f, 29, 1.2f, 0.3f, 10);
        }
    }

    // ================================================================ gas
    public static final class Gas implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return Power.TURBINE_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            GeneratorBE be = (GeneratorBE) be0;
            Mesh mesh = MeshDraw.pick("gen_gas");
            if (mesh != null) {                                       // tools/mesh/cells.py
                long start = System.nanoTime();
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                MeshDraw.spun(r, mesh, far, "fan", 0, ang(be, pt, 22), 0, 18, 16);
                MeshDraw.part(r, mesh, far, "hot", be.running ? 0xFFFFFFFF : 0xFF504040, be.running);
                r.sprite("control_screen").glow(be.running).box(6, 14, 30.4f, 13, 19, 30.6f, 8).glow(false);
                led(r, be.running, 15, 12, 30.4f, 8);
                MeshDebug.drawn(start);
                return;
            }
            r.sprite("concrete").box(0, 0, 0, 80, 2, 32);
            r.sprite("paint_dark").box(1, 2, 4, 79, 5, 28);
            // engine saddles
            for (float x : new float[]{16, 30, 50}) r.sprite("paint_dark").box(x, 5, 9, x + 4, 11, 23);
            // intake: bell mouth with the spinning compressor fan
            float cy = 18, cz = 16;
            r.sprite("chrome").cone(0, 7, cy, cz, 12.6f, 9.4f, 11, 18);
            fanX(r, 2.4f, cy, cz, 10.5f, ang(be, pt, 22), 11, "steel_bare");
            r.sprite("paint_dark").cylinder(0, 3.4f, cy, cz, 11.2f, 0.4f, 18);
            r.sprite("grating").cylinder(0, 0.4f, cy, cz, 12f, 0.5f, 18);
            // compressor casing
            r.sprite("steel_bare").cylinder(0, 24, cy, cz, 9.4f, 26, 18);
            r.sprite("chrome");
            for (float x : new float[]{12.6f, 22, 31.4f}) r.cylinder(0, x, cy, cz, 10.2f, 1.2f, 18);
            // combustor section with cans
            r.sprite("cast_iron").cylinder(0, 41, cy, cz, 10.4f, 14, 18);
            r.sprite("paint_red");
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                r.cylinder(0, 41, cy + (float) Math.sin(a) * 10.4f, cz + (float) Math.cos(a) * 10.4f, 2.1f, 11, 8);
            }
            r.sprite("chrome").cylinder(0, 34.2f, cy, cz, 10.8f, 1.2f, 18).cylinder(0, 47.8f, cy, cz, 10.8f, 1.2f, 18);
            // turbine + exhaust diffuser (hot)
            r.sprite("paint_dark").cylinder(0, 53, cy, cz, 8.8f, 10, 16);
            r.sprite("firebrick").glow(be.running).cone(0, 62, cy, cz, 8.8f, 5.5f, 9, 16).glow(false);
            r.sprite("paint_dark").box(66, 5, 7, 76, 13, 25).sprite("cast_iron").box(57.5f, 9, 9, 66, 28, 23);          // exhaust collector
            r.sprite("steel_bare").cylinder(1, 62, 36, 16, 4.6f, 18, 14).sprite("paint_dark").cylinder(1, 62, 46.2f, 16, 5.1f, 2, 14).cylinder(1, 62, 28, 16, 5.6f, 3, 14);
            r.sprite("vent_grille").cylinder(1, 62, 32, 16, 5.0f, 3, 14);
            // generator at the end
            r.sprite("paint_green").cylinder(0, 72, 17.5f, 16, 9, 15, 16);
            r.sprite("paint_dark").cylinder(0, 64.7f, 17.5f, 16, 9.3f, 1.4f, 16).cylinder(0, 79.5f, 17.5f, 16, 9.3f, 1.2f, 16);
            r.sprite("vent_grille").box(66, 22, 6.5f, 78, 26.4f, 7.2f, 16 | 4).box(66, 22, 24.8f, 78, 26.4f, 25.5f, 8);
            // fuel line and control cabinet
            r.sprite("pipe_yellow").cylinder(0, 40, 6.5f, 27, 1f, 56, 8).cylinder(1, 12, 10, 27, 1f, 8, 8);
            r.sprite("paint_white").box(4, 5, 22, 20, 21, 30);
            r.sprite("control_panel").box(5, 10, 30, 19, 20, 30.4f, 8).sprite("control_screen").glow(be.running).box(6, 14, 30.4f, 13, 19, 30.6f, 8).glow(false);
            led(r, be.running, 15, 12, 30.4f, 8); r.sprite("red_button").box(16.6f, 12, 30.4f, 18, 13.4f, 30.8f, 8);
            r.sprite("vent_grille").box(5, 6, 30, 19, 9, 30.3f, 8);
        }
    }
}
