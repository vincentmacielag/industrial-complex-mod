/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import net.indcomplex.client.model.RenderCtx;
import net.minecraft.util.Mth;

/** Tactical missile, drawn along +z with the tail at z=0 and the axis on x=y=0 (pixels). About 52 px long, 6 px thick. */
public final class MissileModel {
    private MissileModel() {}
    public static final float LENGTH = 54f;

    public static void draw(RenderCtx r, float flame, float time) {
        r.noTint().glow(false);
        // nozzle bell + dark throat
        r.sprite("steel_bare").cone(2, 0, 0, 3f, 3.1f, 1.8f, 6, 12);
        r.sprite("carbon").cylinder(2, 0, 0, 0.1f, 2.5f, 0.3f, 12);
        // solid motor body
        r.sprite("paint_olive").cylinder(2, 0, 0, 16.5f, 3.1f, 21, 14);
        r.sprite("paint_yellow").cylinder(2, 0, 0, 9, 3.2f, 1.4f, 14).cylinder(2, 0, 0, 24, 3.2f, 1.4f, 14);
        r.sprite("steel_bare").cylinder(2, 0, 0, 27.2f, 3.25f, 1.2f, 14);
        // guidance section (dark) with seeker band
        r.sprite("paint_navy").cylinder(2, 0, 0, 32.5f, 3.1f, 9, 14);
        r.sprite("paint_white").cylinder(2, 0, 0, 31f, 3.2f, 0.9f, 14);
        // warhead
        r.sprite("paint_red").cylinder(2, 0, 0, 40f, 3.1f, 7.6f, 14);
        r.sprite("paint_yellow").cylinder(2, 0, 0, 38f, 3.2f, 1f, 14);
        // ogive nose
        r.sprite("paint_olive").cone(2, 0, 0, 47.5f, 3.1f, 1.6f, 7, 14);
        r.sprite("paint_light").cone(2, 0, 0, 52f, 1.6f, 0.35f, 4, 12);
        r.sprite("chrome").cylinder(2, 0, 0, 54.4f, 0.3f, 1.2f, 6);
        // tail fins (swept) and canards
        r.sprite("paint_dark");
        for (int i = 0; i < 4; i++) {
            r.push().rotate(2, 45 + i * 90, 0, 0, 0);
            r.box(-0.3f, 3.0f, 1.5f, 0.3f, 8.5f, 9f);
            r.box(-0.3f, 3.0f, 0f, 0.3f, 6f, 2f);
            r.box(-0.3f, 3.0f, 9f, 0.3f, 5f, 12f);
            r.pop();
            r.push().rotate(2, 45 + i * 90, 0, 0, 0);
            r.box(-0.25f, 3.0f, 36f, 0.25f, 5.6f, 42f);
            r.pop();
        }
        // thin rail lugs
        r.sprite("steel_bare").box(-0.6f, -3.6f, 14, 0.6f, -3.0f, 18).box(-0.6f, -3.6f, 34, 0.6f, -3.0f, 38);
        if (flame > 0.01f) plume(r, flame, time);
        r.noTint().glow(false);
    }

    /** Exhaust plume trailing behind the tail (toward -z). */
    public static void plume(RenderCtx r, float flame, float time) {
        float fl = 1f + 0.18f * Mth.sin(time * 55f) + 0.1f * Mth.sin(time * 90f + 1);
        float len = (10f + 16f * flame) * fl;
        r.sprite("flame").glow(true).tint(0xFFFF7A18).cone(2, 0, 0, -len / 2f, 0.3f, 3.0f * flame, len, 10);
        r.tint(0xFFFFE9A8).cone(2, 0, 0, -len * 0.36f, 0.2f, 1.9f * flame, len * 0.72f, 10);
        r.noTint().glow(false);
    }

    /** Real-size missile (about 11 m x 0.9 m at 1 block = 1 m): the tail sits at the local origin, nose along +z. */
    public static void drawBig(RenderCtx r, float flame, float time) {
        r.pose.pushPose();
        r.pose.scale(2.3f, 2.3f, 3.2f);
        draw(r, 0f, time);
        r.pose.popPose();
        if (flame > 0.01f) bigPlume(r, flame, time, 1f);
    }

    /** Full-size booster plume trailing behind the tail (toward -z), px units. */
    public static void bigPlume(RenderCtx r, float flame, float time, float size) {
        float fl = 1f + 0.12f * Mth.sin(time * 55f) + 0.07f * Mth.sin(time * 91f + 1);
        float len = (70f + 90f * flame) * fl * size;
        float w = (6f + 5f * flame) * size;
        r.sprite("flame").glow(true).tint(0xFFFF6A10).cone(2, 0, 0, -len / 2f, 0.8f, w * 1.15f, len, 14);
        r.tint(0xFFFFC040).cone(2, 0, 0, -len * 0.4f, 0.6f, w * 0.85f, len * 0.8f, 14);
        r.tint(0xFFFFF4C8).cone(2, 0, 0, -len * 0.3f, 0.4f, w * 0.55f, len * 0.6f, 12);
        r.noTint().glow(false);
    }
}
