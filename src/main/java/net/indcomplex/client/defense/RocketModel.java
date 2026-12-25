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

/**
 * Fictional two-stage orbital rocket, drawn along +y with the engine bells at y=0 and the axis on x=z=0 (pixels).
 * 24 px wide, about 158 px (~9.9 blocks) tall.
 */
public final class RocketModel {
    private RocketModel() {}
    public static final float HEIGHT = 158f;

    public static void draw(RenderCtx r, float flame, float time) {
        r.noTint().glow(false);
        // five engine bells in a cluster
        float[][] bells = {{0, 0}, {5.6f, 5.6f}, {-5.6f, 5.6f}, {5.6f, -5.6f}, {-5.6f, -5.6f}};
        for (float[] b : bells) {
            r.sprite("carbon").cone(1, b[0], 5.2f, b[1], 3.6f, 1.7f, 10.4f, 10);
            r.sprite("chrome").cylinder(1, b[0], 11.6f, b[1], 1.4f, 3f, 8);
        }
        // thrust structure
        r.sprite("paint_dark").cylinder(1, 0, 12, 0, 11.6f, 4f, 16);
        r.sprite("steel_bare").cylinder(1, 0, 14.4f, 0, 12.05f, 0.8f, 16);
        // first stage
        r.sprite("paint_dark").cylinder(1, 0, 19, 0, 12.05f, 8f, 16);
        r.sprite("paint_white").cylinder(1, 0, 51, 0, 12f, 56f, 16);
        r.sprite("paint_dark").cylinder(1, 0, 40, 0, 12.1f, 2f, 16).cylinder(1, 0, 66, 0, 12.1f, 2.2f, 16);
        r.sprite("paint_blue").tint(0xFF2A55A0).cylinder(1, 0, 78, 0, 12.1f, 3f, 16);
        r.noTint();
        // stowed landing legs, folded against the stage
        r.sprite("paint_dark");
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            r.box(-1.1f, 14.5f, 11.9f, 1.1f, 36f, 13.4f);
            r.box(-1.6f, 14.5f, 11.9f, 1.6f, 18f, 14.4f);
            r.pop();
        }
        // grid fins
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90, 0, 0, 0);
            r.sprite("vent_grille").box(-4.5f, 70f, 11.6f, 4.5f, 77f, 12.4f);
            r.sprite("steel_bare").box(-4.8f, 69.6f, 11.8f, 4.8f, 70.2f, 12.6f).box(-4.8f, 76.8f, 11.8f, 4.8f, 77.4f, 12.6f);
            r.pop();
        }
        // interstage (black, vented) + second stage
        r.sprite("carbon").cylinder(1, 0, 84, 0, 11.6f, 8f, 16);
        r.sprite("steel_bare").cylinder(1, 0, 88.3f, 0, 11.7f, 0.7f, 16);
        r.sprite("paint_white").cylinder(1, 0, 103.5f, 0, 11f, 30f, 16);
        r.sprite("paint_dark").cylinder(1, 0, 97, 0, 11.1f, 1.8f, 16).cylinder(1, 0, 112, 0, 11.1f, 1.8f, 16);
        // payload fairing + ogive
        r.sprite("paint_light").cylinder(1, 0, 126, 0, 11.4f, 16f, 16);
        r.sprite("steel_bare").cylinder(1, 0, 118.2f, 0, 11.5f, 0.6f, 16);
        r.sprite("paint_light").cone(1, 0, 138f, 0, 11.4f, 9.4f, 8f, 16);
        r.cone(1, 0, 145.5f, 0, 9.4f, 6f, 7f, 16);
        r.cone(1, 0, 152f, 0, 6f, 2.6f, 6f, 16);
        r.sprite("paint_dark").cone(1, 0, 156.2f, 0, 2.6f, 0.9f, 2.4f, 12);
        r.sprite("chrome").cylinder(1, 0, 158f, 0, 0.35f, 1.6f, 6);
        // vertical umbilical raceway + seam lines
        r.sprite("steel_bare").box(-0.8f, 27f, 11.9f, 0.8f, 82f, 12.6f).box(-0.8f, 90f, 11f, 0.8f, 118f, 11.7f);
        r.sprite("paint_dark").box(-0.35f, 27f, 12.55f, 0.35f, 82f, 12.75f);
        if (flame > 0.01f) plume(r, flame, time, 0f, 0f);
        r.noTint().glow(false);
    }

    /** Exhaust plume under the engines, nested cones. maxLen limits it while the rocket sits on the pad. */
    public static void plume(RenderCtx r, float flame, float time, float maxLen, float unused) {
        float fl = 1f + 0.12f * Mth.sin(time * 60f) + 0.07f * Mth.sin(time * 97f + 2);
        float len = (14f + 56f * flame) * fl;
        if (maxLen > 0) len = Math.min(len, maxLen);
        r.sprite("flame").glow(true).tint(0xFFFF6A10).cone(1, 0, -len / 2f, 0, 1.2f, 10.5f * (0.4f + 0.6f * flame), len, 14);
        r.tint(0xFFFFC040).cone(1, 0, -len * 0.4f, 0, 0.9f, 8.4f * (0.4f + 0.6f * flame), len * 0.8f, 14);
        r.tint(0xFFFFF4C8).cone(1, 0, -len * 0.3f, 0, 0.6f, 5.6f * (0.4f + 0.6f * flame), len * 0.6f, 12);
        r.noTint().glow(false);
    }

    /** Real-size orbital rocket: 40 m tall x 3.6 m diameter (1 block = 1 m), base at the local origin. */
    public static void drawFull(RenderCtx r, float flame, float time, float plumeMax) {
        r.pose.pushPose();
        r.pose.scale(2.4f, 4.05f, 2.4f);
        draw(r, 0f, time);
        if (flame > 0.01f) plume(r, flame, time, plumeMax, 0f);
        r.pose.popPose();
        r.noTint().glow(false);
    }
}
