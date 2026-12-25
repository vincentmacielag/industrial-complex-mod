/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.metals;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.metals.SmelterBlockEntity;

/** Pixel models of the three smelters (16 px = 1 block; x right, y up, z toward the front). */
public final class SmelterModels {
    private SmelterModels() {}

    static boolean on(MultiblockBlockEntity be) { return be.animActive(); }

    /** The lit parts of panel(), on the mesh case. */
    private static void lit(RenderCtx r, boolean o, float x, float y, float z) {
        r.noTint().sprite("control_screen").glow(true).box(x + 1, y + 6, z, x + 8, y + 11, z + 0.2f, 8);
        r.sprite("paint_green").glow(o).tint(o ? 0xFF55FF55 : 0xFF2A4A2A).box(x + 1.5f, y + 2.5f, z, x + 3.5f, y + 4.5f, z + 0.4f);
        r.sprite("red_button").noTint().glow(false).box(x + 5, y + 2.5f, z, x + 7, y + 4.5f, z + 0.4f);
    }
    private static RenderCtx hot(RenderCtx r, boolean on, int a, int b) { return r.sprite("flame").glow(on).tint(on ? a : b); }

    /** Small control box with a lit lamp and a button, facing the front (+z). */
    static void panel(RenderCtx r, MultiblockBlockEntity be, float x, float y, float z) {
        r.sprite("paint_dark").box(x, y, z - 5, x + 9, y + 12, z);
        r.sprite("control_screen").glow(true).box(x + 1, y + 6, z, x + 8, y + 11, z + 0.3f, 8);
        r.glow(false);
        boolean o = on(be);
        r.sprite("paint_green").glow(o).tint(o ? 0xFF55FF55 : 0xFF2A4A2A).box(x + 1.5f, y + 2.5f, z, x + 3.5f, y + 4.5f, z + 0.5f);
        r.sprite("red_button").noTint().glow(false).box(x + 5, y + 2.5f, z, x + 7, y + 4.5f, z + 0.5f);
        r.noTint().glow(false);
    }

    // ------------------------------------------------------------------------------------------------ crucible (2 x 2 x 3 blocks)
    public static final class Crucible implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.indcomplex.oil.Oil.REFINERY_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override
        public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                boolean o = on(be0);
                float turn = be0 instanceof SmelterBlockEntity s ? s.phase + pt * s.speed : 0;
                MeshDraw.part(r, mm, far, "cr");
                r.push().translate(16, 21, 28.6f).rotate(2, turn * 4, 0, 0, 0);
                MeshDraw.part(r, mm, far, "cr_wheel");
                r.pop();
                hot(r, o, 0xFFFF9A30, 0xFF3A2418).box(11.4f, 4, 29.45f, 20.6f, 8, 29.6f, 8);
                hot(r, o, 0xFFFFC040, 0xFF40302A).cylinder(1, 16, 34.4f, 16, 8.2f, 0.4f, 20);
                r.noTint().glow(false);
                lit(r, o, 21, 2, 31);
                return;
            }
            boolean on = on(be0);
            float ph = be0 instanceof SmelterBlockEntity s ? s.phase + pt * s.speed : 0;
            // plinth with firebox
            r.sprite("concrete").box(1, 0, 1, 31, 2, 31);
            r.sprite("firebrick").box(3, 2, 3, 29, 12, 29);
            r.sprite("steel_bare").box(2.5f, 11, 2.5f, 29.5f, 13, 29.5f);
            r.sprite("paint_dark").box(10, 3, 28.6f, 22, 9, 29.2f);                       // firebox door frame
            r.sprite("flame").glow(on).tint(on ? 0xFFFF9A30 : 0xFF3A2418).box(11, 4, 29.2f, 21, 8, 29.5f);
            r.noTint().glow(false);
            r.sprite("cast_iron").box(9, 9, 29.2f, 23, 10, 30.2f);                        // door lintel
            // crucible pot
            r.sprite("firebrick").cylinder(1, 16, 23, 16, 10.5f, 20, 14);
            r.sprite("steel_bare").cylinder(1, 16, 33.5f, 16, 12f, 3, 14).cylinder(1, 16, 14, 16, 11.6f, 2, 14);
            r.sprite("paint_dark").cylinder(1, 16, 34.8f, 16, 8.5f, 0.6f, 14);
            r.sprite("flame").glow(on).tint(on ? 0xFFFFC040 : 0xFF40302A).cylinder(1, 16, 35.2f, 16, 7.8f, 0.5f, 14);
            r.noTint().glow(false);
            // trunnions + pour spout and handwheel
            r.sprite("cast_iron").box(2, 22, 14.5f, 5.5f, 25, 17.5f).box(26.5f, 22, 14.5f, 30, 25, 17.5f);
            r.sprite("steel_bare").box(13, 31, 25, 19, 36.5f, 31).box(14, 33.6f, 28, 18, 35.4f, 31.5f);
            r.push().rotate(2, ph * 4, 16, 18, 30.5f);
            r.sprite("paint_red").cylinder(2, 16, 18, 30.5f, 3.4f, 1.2f, 10);
            r.sprite("steel_bare").box(15.5f, 13.6f, 30, 16.5f, 22.4f, 31).box(11.6f, 17.5f, 30, 20.4f, 18.5f, 31);
            r.pop();
            // chimney at the back corner
            r.sprite("pipe_steel").cylinder(1, 25, 30, 7, 3f, 36, 8).cylinder(1, 25, 47, 7, 3.8f, 2, 8);
            r.sprite("cast_iron").box(22, 11, 4, 28, 14, 10);
            // fuel hopper on the left with a chute into the firebox
            r.sprite("paint_dark").box(-1, 12, 10, 4, 20, 22).sprite("steel_bare").box(-1.4f, 20, 9, 4.4f, 21, 23);
            r.sprite("cast_iron").box(3.5f, 12, 14, 6, 15, 18);
            panel(r, be0, 21, 2, 31);
        }
    }

    // ------------------------------------------------------------------------------------------------ electric arc furnace (3 x 3 x 4 blocks)
    public static final class Arc implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.indcomplex.oil.Oil.REFINERY_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override
        public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                boolean o = on(be0);
                float dip = o ? (float) Math.sin(be0.animTime(pt) * 2.2f) * 1.5f + be0.animProgress(pt) * 4 : 0;
                MeshDraw.part(r, mm, far, "ar");
                for (int i = -1; i <= 1; i++) {
                    float ex = 24 + i * 7.5f, ez = 22 + (i == 0 ? 0 : -3.5f);
                    MeshDraw.moved(r, mm, far, "ar_el", ex, 5 - dip, ez);
                    hot(r, o, 0xFFFFE9B0, 0xFF202830).cylinder(1, ex, 40.4f, ez, 2.9f, 0.5f, 12);
                    if (o) hot(r, true, 0xFFFFD890, 0).cylinder(1, ex, 41.6f, ez, 2.35f, 2.6f, 12);
                    r.noTint().glow(false);
                }
                hot(r, o, 0xFFFFA838, 0xFF3A2418).box(15, 19.5f, 39.1f, 33, 24.5f, 39.3f, 8).box(32, 10, 39, 37, 16, 39.2f, 8).cylinder(1, 24, 8.7f, 43, 3.7f, 0.3f, 14);
                r.sprite("paint_red").tint(o ? 0xFFFF4444 : 0xFF552222).cylinder(1, 4.5f, 16.6f, 39.5f, 1.2f, 2.8f, 10);
                r.noTint().glow(false);
                lit(r, o, 3, 2, 40);
                return;
            }
            boolean on = on(be0);
            float t = be0.animTime(pt);
            float prog = be0.animProgress(pt);
            // pad + cradle
            r.sprite("concrete").box(0, 0, 0, 48, 2, 48);
            r.sprite("paint_dark").box(8, 2, 8, 40, 7, 36).sprite("steel_bare").box(7, 6, 7, 41, 8, 37);
            // shell
            r.sprite("paint_light").cylinder(1, 24, 20, 22, 16.5f, 24, 16);
            r.sprite("firebrick").cylinder(1, 24, 8.5f, 22, 17.2f, 3, 16);
            r.sprite("steel_bare").cylinder(1, 24, 33, 22, 17.4f, 2.5f, 16).cylinder(1, 24, 14, 22, 17f, 1.5f, 16).cylinder(1, 24, 25, 22, 17f, 1.5f, 16);
            // roof, lifted slightly while smelting would be wrong: it stays closed, electrodes move
            r.sprite("cast_iron").cylinder(1, 24, 36.5f, 22, 15f, 3, 16);
            r.sprite("paint_dark").cylinder(1, 24, 38.2f, 22, 6f, 0.6f, 12);
            // three graphite electrodes that creep down while melting
            float dip = on ? (float) Math.sin(t * 2.2f) * 1.5f + prog * 4 : 0;
            for (int i = -1; i <= 1; i++) {
                float ex = 24 + i * 7.5f, ez = 22 + (i == 0 ? 0 : -3.5f);
                r.sprite("carbon").cylinder(1, ex, 52 - dip, ez, 2.2f, 30, 8);
                r.sprite("copper_coil").cylinder(1, ex, 66 - dip, ez, 2.8f, 3, 8);
                r.sprite("paint_yellow").box(ex - 1.5f, 58 - dip, ez - 1.5f, ex + 1.5f, 62 - dip, 6 + ez - 7);
                r.sprite("flame").glow(on).tint(on ? 0xFFFFE9B0 : 0xFF202830).cylinder(1, ex, 38.8f, ez, 3.4f, 0.6f, 8);
                // hot electrode tip, white-orange while melting
                r.sprite("flame").glow(on).tint(on ? 0xFFFFD890 : 0xFF2A2A2A).cylinder(1, ex, 38.2f - dip, ez, 2.4f, 5f, 8);
            }
            // melt opening: a bright slot in the front of the shell
            r.sprite("paint_dark").box(13, 18, 38.2f, 35, 26, 39.2f);
            r.sprite("flame").glow(on).tint(on ? 0xFFFFA838 : 0xFF3A2418).box(15, 19.5f, 39.2f, 33, 24.5f, 39.6f);
            r.noTint().glow(false);
            // mast and boom behind the shell
            r.sprite("paint_yellow").box(21, 7, 3, 27, 74, 7.5f).box(10, 71, 3.5f, 38, 74, 7);
            r.sprite("steel_bare").box(8, 66, 3, 40, 68, 7.5f);
            // water-cooled cables to the transformer
            r.sprite("copper_coil").box(40, 60, 4, 43, 62, 6).box(42, 20, 4, 44, 62, 6);
            // transformer cabinet on the right
            r.sprite("paint_blue").box(41, 2, 12, 47.5f, 24, 38);
            r.sprite("vent_grille").box(41, 6, 38, 47.5f, 18, 38.4f);
            r.sprite("warning_stripes").box(41, 2, 38, 47.5f, 5, 38.4f);
            // tapping spout + ladle at the front, slag door
            r.sprite("cast_iron").box(19, 12, 38, 29, 17, 48).box(21, 10, 42, 27, 12, 50);
            r.sprite("paint_dark").box(31, 9, 38, 38, 17, 39);
            r.sprite("flame").glow(on).tint(on ? 0xFFFFB040 : 0xFF3A2418).box(32, 10, 39, 37, 16, 39.4f);   // slag door glow
            r.noTint().glow(false);
            panel(r, be0, 3, 2, 40);
            // beacon
            r.sprite("paint_red").glow(on).tint(on ? 0xFFFF4444 : 0xFF552222).box(3, 14, 38, 6, 17, 41);
            r.noTint().glow(false);
        }
    }

    // ------------------------------------------------------------------------------------------------ vacuum induction furnace (4 x 3 x 3 blocks)
    public static final class Vacuum implements MachineModel {
        @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.indcomplex.oil.Oil.REFINERY_LOOP.get(); }
        @Override public int effect() { return 2; }
        @Override
        public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
            Mesh mm = MeshDraw.pick("works");
            if (mm != null) {
                boolean far = MeshDraw.far(be0.getBlockPos());
                boolean o = on(be0);
                float turn = be0 instanceof SmelterBlockEntity s ? s.phase + pt * s.speed : 0;
                MeshDraw.part(r, mm, far, "va");
                r.push().translate(54, 14, 38.4f).rotate(2, turn * 14, 0, 0, 0);
                MeshDraw.part(r, mm, far, "va_fan");
                r.pop();
                r.sprite("glass").glow(o).tint(o ? 0xFFFFC868 : 0xFF506070).box(20, 17.6f, 38.9f, 32, 27.4f, 39.1f, 8);
                if (o) for (int i = 0; i < 4; i++) hot(r, true, 0xFFFF8A30, 0).cylinder(0, 21.4f + i * 3.1f, 22, 24, 14.96f, 0.8f, 24);
                r.noTint().glow(false);
                lit(r, o, 3, 2, 45);
                return;
            }
            boolean on = on(be0);
            float ph = be0 instanceof SmelterBlockEntity s ? s.phase + pt * s.speed : 0;
            r.sprite("concrete").box(0, 0, 0, 64, 2, 48);
            r.sprite("paint_dark").box(8, 2, 10, 44, 8, 38);
            // vessel: horizontal drum with domed ends
            r.sprite("chrome").cylinder(0, 26, 22, 24, 14f, 40, 16);
            r.sprite("steel_bare").cone(0, 3.5f, 22, 24, 3f, 14f, 6, 16).cone(0, 48.5f, 22, 24, 14f, 3f, 6, 16);
            for (int x : new int[]{8, 16, 36, 44}) r.sprite("steel_bare").cylinder(0, x, 22, 24, 15.2f, 2, 16);
            // induction coil section (copper) in the middle
            r.sprite("copper_coil").cylinder(0, 26, 22, 24, 15f, 12, 16);
            for (int i = 0; i < 4; i++) r.sprite("steel_bare").cylinder(0, 21 + i * 3.4f, 22, 24, 15.6f, 0.8f, 16);
            // viewport on the front
            r.sprite("paint_dark").box(18, 16, 37.5f, 34, 29, 39);
            r.sprite("glass").glow(on).tint(on ? 0xFFFFC868 : 0xFF506070).box(19.5f, 17.5f, 39, 32.5f, 27.5f, 39.5f);
            // glowing induction coil rings
            for (int i = 0; i < 4; i++) r.sprite("flame").glow(on).tint(on ? 0xFFFF8A30 : 0xFF50504F).cylinder(0, 21 + i * 3.4f, 22, 24, 15.75f, 0.9f, 16);
            r.noTint().glow(false);
            // load hatch on top + lifting eye
            r.sprite("cast_iron").cylinder(1, 26, 37.5f, 24, 5f, 2.5f, 10).sprite("red_button").cylinder(1, 26, 39.4f, 24, 1.5f, 2, 6);
            // vacuum pump skid on the right: motor drum, fan guard and pipes to the vessel
            r.sprite("paint_blue").box(46, 2, 8, 62, 6, 40);
            r.sprite("paint_blue").cylinder(2, 54, 14, 26, 7.5f, 24, 14);
            r.sprite("vent_grille").cylinder(2, 54, 14, 38.4f, 7.7f, 1, 14);
            r.push().rotate(2, ph * 14, 54, 14, 39);
            r.sprite("steel_bare").box(46.6f, 13.4f, 38.6f, 61.4f, 14.6f, 39).box(53.4f, 6.6f, 38.6f, 54.6f, 21.4f, 39);
            r.pop();
            r.sprite("pipe_steel").cylinder(0, 47, 22, 14, 2.2f, 8, 8).cylinder(1, 44, 17, 14, 2.2f, 10, 8);
            r.sprite("pipe_yellow").cylinder(1, 60, 24, 12, 1.6f, 22, 8).cylinder(0, 52, 36, 12, 1.6f, 16, 8);
            // gauges
            for (int i = 0; i < 3; i++) {
                r.sprite("steel_bare").cylinder(2, 22 + i * 7, 34, 38.2f, 2.4f, 1, 10);
                r.sprite("control_screen").glow(true).cylinder(2, 22 + i * 7, 34, 38.8f, 1.8f, 0.4f, 10);
            }
            r.glow(false);
            // cooling water tank + control cabinet on the left end
            r.sprite("paint_white").box(-0.5f, 2, 24, 7, 17, 42);
            r.sprite("paint_dark").box(-0.5f, 17, 24, 7, 18, 42);
            panel(r, be0, 3, 2, 45);
        }
    }
}
