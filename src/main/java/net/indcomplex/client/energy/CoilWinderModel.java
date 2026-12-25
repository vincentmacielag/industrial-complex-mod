/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.energy;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

/**
 * Coil Winder, 4 x 2 x 2: cast bed with a headstock, a turning former the copper coil grows on, a tailstock, a wire
 * spool on a post with a tensioner arm, a wire guide that travels along the former, a half guard and a pendant.
 */
public final class CoilWinderModel implements MachineModel {
    private static final float AY = 17, AZ = 19;   // winding axis

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0, t = on ? be.animTime(pt) : 0;
        Mesh mm = MeshDraw.pick("shops");
        if (mm != null) {
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, mm, far, "cw");
            r.push().translate(0, AY, AZ).rotate(0, t * 40 % 360, 0, 0, 0);
            MeshDraw.part(r, mm, far, "cw_former");
            float th = 2.6f + 3.4f * p;
            r.sprite("copper_coil").tint(0xFFFFFFFF).box(22, -th, -th * 0.7f, 42, th, th * 0.7f).box(22, -th * 0.7f, -th, 42, th * 0.7f, th).noTint();
            r.pop();
            float g = on ? 23 + 18 * (0.5f - 0.5f * (float) Math.cos(t * 0.25f)) : 24;
            MeshDraw.moved(r, mm, far, "cw_guide", g, 0, 0);
            r.sprite("paint_white").tint(0xFFD07830).box(g - 0.15f, 20.9f, 8.2f, g + 0.15f, 21.2f, AZ - 1).noTint();
            r.sprite("control_screen").glow(on).box(56.6f, 21, 28, 61.4f, 26.2f, 28.2f, 8).glow(false);
            MeshDraw.part(r, mm, far, "cw_glass");
            return;
        }
        // bed on two feet, slide rails on top
        r.sprite("paint_dark").noTint().box(4, 0, 8, 12, 3, 28).box(52, 0, 8, 60, 3, 28);
        r.sprite("paint_blue").noTint().box(2, 3, 9, 62, 8, 27);
        r.sprite("chrome").noTint().box(16, 8, 11, 50, 9, 13).box(16, 8, 23, 50, 9, 25);
        // headstock and tailstock
        r.sprite("paint_blue").noTint().box(3, 8, 12, 15, 23, 26);
        r.sprite("steel_bare").noTint().cylinder(0, 17, AY, AZ, 5, 4, 16);
        r.sprite("paint_blue").noTint().box(49, 8, 14, 57, 20, 24);
        r.sprite("chrome").noTint().cylinder(0, 47, AY, AZ, 1.5f, 6, 10);
        // turning former with the coil on it
        r.push().rotate(0, t * 40 % 360, 0, AY, AZ);
        r.sprite("steel_bare").noTint().cylinder(0, 32, AY, AZ, 2, 30, 10);
        float thick = 2.6f + 3.4f * p;
        r.sprite("paint_white").tint(0xFFB4642C).box(22, AY - thick, AZ - thick * 0.7f, 42, AY + thick, AZ + thick * 0.7f)
                .box(22, AY - thick * 0.7f, AZ - thick, 42, AY + thick * 0.7f, AZ + thick);
        r.sprite("paint_dark").noTint().box(20.5f, AY - 6.5f, AZ - 6.5f, 22, AY + 6.5f, AZ + 6.5f).box(42, AY - 6.5f, AZ - 6.5f, 43.5f, AY + 6.5f, AZ + 6.5f);
        r.pop();
        // wire guide travelling along the former, and the wire itself
        float gx = on ? 23 + 18 * (0.5f - 0.5f * (float) Math.cos(t * 0.25f)) : 24;
        r.sprite("paint_yellow").noTint().box(gx - 2, 9, 6, gx + 2, 12, 11).box(gx - 0.7f, 12, 7, gx + 0.7f, 20, 9);
        r.sprite("paint_white").tint(0xFFD07830).box(gx - 0.3f, 19, 8, gx + 0.3f, 19.6f, AZ - 2);
        // spool rack at the back with a tensioner arm
        r.sprite("steel_bare").noTint().box(31, 8, 2, 33, 29, 4);
        r.sprite("paint_white").tint(0xFFC06A2E).cylinder(0, 32, 24, 7, 4, 10, 16);
        r.sprite("paint_dark").noTint().cylinder(0, 26, 24, 7, 5.5f, 1.5f, 16).cylinder(0, 38, 24, 7, 5.5f, 1.5f, 16);
        r.sprite("chrome").noTint().box(33.5f, 28, 2.5f, 41, 29, 3.5f).cylinder(0, 41, 28.5f, 5, 1, 2, 8);
        // orange half guard with a window over the coil
        r.sprite("paint_dark").tint(0xFFE07A20).box(19, 8, 27, 20.5f, 25, 29).box(43.5f, 8, 27, 45, 25, 29).box(19, 25, 17, 45, 26.5f, 29);
        r.sprite("glass").noTint().box(20.5f, 11, 27.6f, 43.5f, 25, 28.4f);
        // pendant on a swing arm
        r.sprite("steel_bare").noTint().box(56, 8, 24, 57.5f, 25, 25.5f).box(56, 24, 24, 62, 25.5f, 25.5f);
        r.sprite("paint_dark").noTint().box(56, 18, 25, 62, 27, 28);
        r.sprite("paint_white").tint(on ? 0xFF50E070 : 0xFF305060).box(57, 21.5f, 28, 61, 26, 28.4f);
    }

    @Override public int effect() { return 2; }
}
