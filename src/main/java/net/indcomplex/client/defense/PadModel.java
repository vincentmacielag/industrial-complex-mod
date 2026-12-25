/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.defense.LaunchPadBlockEntity;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;

/**
 * Real-size orbital pad (1 block = 1 m): 15 x 15 m concrete apron, flame trench with deflector, hold-down mount, a 45 m
 * lattice service tower with three swing arms, and the 40 m rocket (render only, taller than the footprint).
 */
public final class PadModel implements MachineModel {
    static final float RX = 120, RZ = 120;        // rocket axis
    static final float BASE = LaunchPadBlockEntity.PAD_BASE;   // top of the launch mount
    static final float TOWER_H = 720;             // 45 m

    @Override
    public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
        if (!(be0 instanceof LaunchPadBlockEntity be)) return;
        float t = (be.clientTicks + pt) / 20f;
        // ------------------------------------------------------------ apron + flame trench
        r.sprite("concrete").box(0, 0, 0, 240, 2, 240, 0b111110);
        r.sprite("warning_stripes");
        r.box(0, 2, 0, 240, 2.1f, 6, 2).box(0, 2, 234, 240, 2.1f, 240, 2).box(0, 2, 6, 6, 2.1f, 234, 2).box(234, 2, 6, 240, 2.1f, 234, 2);
        r.sprite("carbon").box(RX - 40, 2, RZ - 40, RX + 40, 2.2f, RZ + 40, 2);          // scorched pad under the engines
        r.sprite("carbon").box(RX - 18, 2, RZ + 40, RX + 18, 2.2f, 238, 2);            // flame trench floor running out the back
        r.sprite("steel_bare").box(RX - 22, 2, RZ + 40, RX - 18, 9, 238).box(RX + 18, 2, RZ + 40, RX + 22, 9, 238);
        r.sprite("cast_iron").box(RX - 8, 2.2f, RZ - 44, RX + 8, 14, RZ + 44, 0b111100);   // flame deflector ridge
        // ------------------------------------------------------------ launch mount (table on four legs)
        r.sprite("paint_dark");
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
            r.box(RX + sx * 62 - 8, 2, RZ + sz * 62 - 8, RX + sx * 62 + 8, BASE - 12, RZ + sz * 62 + 8);
        r.sprite("steel_bare");
        r.box(RX - 76, BASE - 12, RZ - 76, RX + 76, BASE - 2, RZ - 40);
        r.box(RX - 76, BASE - 12, RZ + 40, RX + 76, BASE - 2, RZ + 76);
        r.box(RX - 76, BASE - 12, RZ - 40, RX - 40, BASE - 2, RZ + 40);
        r.box(RX + 40, BASE - 12, RZ - 40, RX + 76, BASE - 2, RZ + 40);
        r.sprite("paint_yellow").box(RX - 77, BASE - 2, RZ - 77, RX + 77, BASE - 0.5f, RZ - 75);
        // hold-down clamps
        r.sprite("paint_red");
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, 45 + i * 90, RX, 0, RZ);
            r.box(RX - 4, BASE - 2, RZ + 33, RX + 4, BASE + 14, RZ + 40);
            r.pop();
        }
        // propellant tanks + piping
        r.sprite("paint_white");
        r.cylinder(0, 190, 22, 40, 20f, 90, 16).cylinder(0, 190, 22, 90, 20f, 90, 16);
        r.sprite("paint_dark").box(150, 2, 24, 156, 8, 130).box(224, 2, 24, 230, 8, 130);
        r.sprite("steel_bare").cylinder(2, 188, 12, 130, 3f, 80, 8).cylinder(0, 150, 12, 168, 3f, 80, 8);
        // lightning mast + floodlights
        r.sprite("steel_bare").box(225, 2, 205, 229, 780, 209);
        r.sprite("paint_dark").box(212, 760, 204, 242, 764, 210);
        blinker(r, 225.5f, 780f, 205.5f, t, 3.5f);
        for (int i = 0; i < 2; i++) {
            float fz = i == 0 ? 20 : 200;
            r.sprite("paint_dark").box(206, 2, fz, 212, 220, fz + 6);
            r.sprite("paint_white").glow(true).box(200, 212, fz - 6, 218, 228, fz + 12).glow(false);
        }
        // ------------------------------------------------------------ service tower
        tower(r, be, pt, t);
        // ------------------------------------------------------------ rocket on the mount
        float flame = be.flame(pt);
        if (be.rocketOnPad()) {
            float shake = flame > 0.4f ? (flame - 0.4f) * 1.2f : 0;
            r.push().translate(RX + Mth.sin(t * 80f) * shake, BASE, RZ + Mth.cos(t * 70f) * shake);
            RocketModel.drawFull(r, flame, t, 16f);
            r.pop();
        }
        r.noTint().glow(false);
    }

    private void tower(RenderCtx r, LaunchPadBlockEntity be, float pt, float t) {
        float x0 = 24, x1 = 72, z0 = 96, z1 = 144;   // 3 x 3 m column beside the rocket
        float w = x1 - x0, lvl = 48;
        r.sprite("paint_dark").box(x0 - 8, 2, z0 - 8, x1 + 8, 12, z1 + 8);
        r.sprite("paint_red");
        r.box(x0, 12, z0, x0 + 5, TOWER_H, z0 + 5).box(x1 - 5, 12, z0, x1, TOWER_H, z0 + 5)
         .box(x0, 12, z1 - 5, x0 + 5, TOWER_H, z1).box(x1 - 5, 12, z1 - 5, x1, TOWER_H, z1);
        r.sprite("steel_bare");
        int levels = (int) ((TOWER_H - 12) / lvl);
        for (int i = 0; i <= levels; i++) {
            float y = 12 + i * lvl;
            r.box(x0, y, z0 + 1, x1, y + 2.5f, z0 + 3.5f).box(x0, y, z1 - 3.5f, x1, y + 2.5f, z1 - 1)
             .box(x0 + 1, y, z0, x0 + 3.5f, y + 2.5f, z1).box(x1 - 3.5f, y, z0, x1 - 1, y + 2.5f, z1);
        }
        float diag = (float) Math.hypot(w, lvl);
        float da = (float) Math.toDegrees(Math.atan2(lvl, w - 6));
        for (int i = 0; i < levels; i++) {
            float y = 12 + i * lvl;
            float s = (i & 1) == 0 ? 1 : -1;
            for (float zf : new float[]{z0 + 1.2f, z1 - 2.4f}) {
                r.push();
                if (s > 0) { r.rotate(2, da, x0 + 3, y, zf); r.box(x0 + 3, y - 1, zf, x0 + 3 + diag - 4, y + 1, zf + 1.4f); }
                else { r.rotate(2, -da, x1 - 3, y, zf); r.box(x1 - 3 - (diag - 4), y - 1, zf, x1 - 3, y + 1, zf + 1.4f); }
                r.pop();
            }
            for (float xf : new float[]{x0 + 1.2f, x1 - 2.4f}) {
                r.push();
                if (s > 0) { r.rotate(0, -da, xf, y, z0 + 3); r.box(xf, y - 1, z0 + 3, xf + 1.4f, y + 1, z0 + 3 + diag - 4); }
                else { r.rotate(0, da, xf, y, z1 - 3); r.box(xf, y - 1, z1 - 3 - (diag - 4), xf + 1.4f, y + 1, z1 - 3); }
                r.pop();
            }
        }
        // top cap + crane
        r.sprite("paint_dark").box(x0 - 3, TOWER_H, z0 - 3, x1 + 3, TOWER_H + 6, z1 + 3);
        r.sprite("paint_red").box(x0 + 8, TOWER_H + 6, z0 + 8, x1 - 8, TOWER_H + 40, z1 - 8);
        r.sprite("steel_bare").box(x0 + 14, TOWER_H + 40, z0 + 14, x1 - 14, TOWER_H + 62, z1 - 14);
        r.sprite("paint_yellow").box(x0 + 6, TOWER_H + 40, z0 + 12, x0 + 90, TOWER_H + 45, z0 + 24);
        blinker(r, 46, TOWER_H + 62.5f, 118, t, 3.5f);
        // ---- three swing arms, hinged on the rocket-side rear corner (x1, y, z0); the top one is the crew access arm
        float[] ay = {170, 360, 540};
        for (int i = 0; i < 3; i++) {
            float open = be.armOpen(i, pt);
            float ease = open * open * (3 - 2 * open);
            float ang = 86f * ease;
            float y = ay[i], reach = RX - 29f - x1 + 2f;    // reach to the rocket skin
            r.push().rotate(1, ang, x1, y, z0);
            r.sprite("paint_yellow").box(x1, y, z0, x1 + reach, y + 4, z0 + 26);
            r.sprite("steel_bare").box(x1, y + 4, z0, x1 + reach, y + 14, z0 + 2).box(x1, y + 4, z0 + 24, x1 + reach, y + 14, z0 + 26).box(x1 + reach - 2, y + 4, z0, x1 + reach, y + 14, z0 + 26);
            r.sprite("paint_red").box(x1, y - 8, z0 + 2, x1 + reach, y, z0 + 5).box(x1, y - 8, z0 + 21, x1 + reach, y, z0 + 24);
            r.sprite("rubber_black").box(x1 + 3, y + 4, z0 + 11, x1 + reach - 3, y + 8, z0 + 15);
            r.sprite("chrome").box(x1 + reach - 6, y + 3, z0 + 9, x1 + reach, y + 11, z0 + 17);
            if (i == 2) r.sprite("glass").box(x1 + 2, y + 14, z0 + 2, x1 + reach - 2, y + 15, z0 + 24);   // crew walkway cover
            r.pop();
        }
        r.noTint();
    }

    private static void blinker(RenderCtx r, float x, float y, float z, float t, float s) {
        boolean on = (t % 1.2f) < 0.5f;
        r.sprite(on ? "red_button" : "paint_dark").glow(on).box(x, y, z, x + s, y + s * 1.3f, z + s).glow(false);
    }
}
