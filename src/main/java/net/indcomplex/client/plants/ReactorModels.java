/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.plants;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

public final class ReactorModels {
    private ReactorModels() {}

    /** 5 wide, 4 deep, 5 tall (80 x 80 x 64). */
    public static final class Fission implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.indcomplex.power.Power.TURBINE_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            Mesh mesh = MeshDraw.pick("reactor");
            if (mesh != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                MeshDraw.part(r, mesh, far, "lamp", on ? 0xFFFF4433 : 0xFF551111, on);
                r.sprite("control_screen").glow(on).noTint().box(23, 26, 53.6f, 33, 33, 54.6f).glow(false);
                return;
            }
            r.sprite("concrete").box(0, 0, 0, 80, 3, 64);
            r.sprite("warning_stripes").box(2, 3, 60, 52, 3.4f, 63);
            // containment vessel with ribs and a stepped dome
            r.sprite("paint_light").cylinder(1, 28, 31, 32, 22, 56, 20);
            r.sprite("concrete").cylinder(1, 28, 6, 32, 24, 6, 20).cylinder(1, 28, 60, 32, 23.5f, 3, 20);
            r.sprite("paint_dark");
            for (float y : new float[]{22, 40}) r.cylinder(1, 28, y, 32, 22.7f, 1.4f, 20);
            r.sprite("paint_light").cylinder(1, 28, 64, 32, 19, 5, 20).cylinder(1, 28, 68.5f, 32, 14, 4, 18).cylinder(1, 28, 72, 32, 8, 3, 14);
            r.sprite("red_button").tint(on ? 0xFFFF4433 : 0xFF551111).glow(on).cylinder(1, 28, 75, 32, 2, 3, 8);
            r.noTint().glow(false);
            // status window and door
            r.sprite("paint_yellow").box(21, 3, 53.5f, 35, 21, 55);
            r.sprite("paint_dark").box(23, 3, 55, 33, 19, 55.6f);
            r.sprite("control_screen").glow(on).box(23, 26, 53.6f, 33, 33, 54.6f).glow(false);
            // primary loop: two steam generators and the pipes to the vessel
            for (float z : new float[]{16, 48}) {
                r.sprite("steel_bare").cylinder(1, 64, 26, z, 9, 46, 16);
                r.sprite("chrome").cylinder(1, 64, 50, z, 7, 3, 16).cylinder(1, 64, 20, z, 9.6f, 2, 16).cylinder(1, 64, 40, z, 9.6f, 2, 16);
                r.sprite("paint_blue").cylinder(0, 52, 14, z, 3.2f, 16, 10);
                r.sprite("paint_red").cylinder(0, 52, 42, z, 3.2f, 16, 10);
            }
            r.sprite("chrome").cylinder(2, 64, 56, 32, 2.6f, 32, 10);
            // coolant pumps
            for (float z : new float[]{6, 58}) {
                r.sprite("cast_iron").cylinder(1, 50, 8, z, 4.5f, 10, 12);
                r.sprite("paint_green").cylinder(1, 50, 16, z, 3.2f, 6, 12);
            }
            // ladder on the vessel
            r.sprite("paint_yellow").box(5, 3, 30, 6, 60, 31).box(5, 3, 34, 6, 60, 35);
            for (float y = 7; y < 60; y += 4) r.box(5, y, 31, 6, y + 0.8f, 34);
        }
    }

    /** 7 wide, 7 deep, 4 tall (112 x 64 x 112). */
    public static final class Fusion implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.indcomplex.power.Power.TURBINE_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            Mesh mesh = MeshDraw.pick("fusion");
            if (mesh != null) {
                boolean far = MeshDraw.far(be.getBlockPos());
                MeshDraw.part(r, mesh, far, "body");
                for (int i = 0; i < 16; i++) {
                    if (i == 6) continue;   // the heating beam enters there
                    r.push().rotate(1, i * 22.5f, 56, 0, 56);
                    MeshDraw.part(r, mesh, far, "window", on ? 0xFFFF77DD : 0xFF443366, on);
                    r.pop();
                }
                r.sprite("control_screen").glow(on).noTint().box(6, 10, 106, 20, 17, 106.6f).glow(false);
                return;
            }
            r.sprite("concrete").box(0, 0, 0, 112, 3, 112);
            r.sprite("paint_dark").cylinder(1, 56, 6, 56, 46, 6, 24);
            // vacuum vessel: a ring of 16 wedges with the plasma seen through ports
            for (int i = 0; i < 16; i++) {
                r.push();
                r.rotate(1, i * 22.5f, 56, 0, 56);
                r.sprite("steel_bare").box(48, 16, 78, 64, 42, 96);
                r.sprite("chrome").box(50, 42, 80, 62, 46, 94);
                r.sprite("glass").tint(on ? 0xFFFF77DD : 0xFF221133).glow(on).box(51, 24, 96, 61, 34, 96.6f);
                r.noTint().glow(false);
                // D-shaped toroidal field coil between the wedges
                r.sprite("paint_yellow").box(46, 9, 74, 48.5f, 53, 78).box(46, 9, 97, 48.5f, 53, 101).box(46, 49, 74, 48.5f, 54, 101).box(46, 9, 74, 48.5f, 14, 101);
                r.pop();
            }
            // poloidal coils and the central solenoid
            r.sprite("paint_blue").cylinder(1, 56, 56, 56, 34, 3, 24);
            r.sprite("paint_dark").cylinder(1, 56, 57, 56, 27, 2, 24);
            r.sprite("cast_iron").cylinder(1, 56, 32, 56, 14, 58, 16);
            r.sprite("chrome");
            for (float y = 14; y < 60; y += 9) r.cylinder(1, 56, y, 56, 15, 2, 16);
            r.sprite("paint_yellow").cylinder(1, 56, 62, 56, 9, 3, 16);
            // cryoplant tanks in two corners and the heating beam box in a third
            for (float[] c : new float[][]{{10, 10}, {102, 102}}) {
                r.sprite("paint_light").cylinder(1, c[0], 22, c[1], 8, 38, 14);
                r.sprite("chrome").cylinder(1, c[0], 43, c[1], 5, 4, 14);
            }
            r.sprite("paint_green").box(88, 3, 4, 108, 24, 24);
            r.sprite("vent_grille").box(90, 8, 24, 106, 20, 24.6f);
            r.sprite("control_screen").glow(on).box(6, 3, 100, 20, 14, 103).glow(false);
        }
    }
}
