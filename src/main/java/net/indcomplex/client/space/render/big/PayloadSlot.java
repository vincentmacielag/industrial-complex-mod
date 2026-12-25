/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render.big;

import net.indcomplex.client.model.RenderCtx;

/**
 * The Argosy's payload slot, display only: a wide low door in the side of the ship, a stack of flat satellites behind it
 * that pop out sideways one at a time and unfold their wings. Drawn from one number (ticks since the door began to open),
 * so late joiners and skipped videos show the same picture. Ship pixels (16 = 1 block); -z is the side away from the tiles.
 */
public final class PayloadSlot {
    private PayloadSlot() {}

    /** Ticks before the "deploy" event at which the door starts to move. */
    public static final int LEAD = 40;
    static final int COUNT = 8, EVERY = 22, FIRST = LEAD + 10, SHUT_AT = LEAD + 215, MOVE = 30;
    private static final float Y0 = 286, Y1 = 301, R = BigModel.R;
    /** The hull in 64 steps; 48 is straight out of the slot side. */
    private static final int N = 64, FROM = 40, WIDE = 16;

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
    private static float ease(float v) { float k = clamp(v); return k * k * (3 - 2 * k); }

    /** A curved strip on the hull between two heights, standing out "out" pixels. */
    private static void strip(RenderCtx r, float y0, float y1, float out, int from, int count) {
        r.arc(y0, R + out, y1, R + out, N, from, count);
    }

    /** A raised lip with its top and underside. */
    private static void lip(RenderCtx r, float y0, float y1) {
        strip(r, y0, y1, 2.4f, FROM - 1, WIDE + 2);
        r.arc(y1, R + 2.4f, y1, R, N, FROM - 1, WIDE + 2);
        r.arc(y0, R, y0, R + 2.4f, N, FROM - 1, WIDE + 2);
    }

    static void draw(RenderCtx r, float age) {
        float open = age < 0 ? 0 : ease(age / MOVE) * (1 - ease((age - SHUT_AT) / MOVE));
        r.sprite("carbon").tint(0xFF0B0D11);
        strip(r, Y0, Y1, 0.5f, FROM, WIDE);
        if (open > 0.05f) stack(r, age);
        // the door: covers the slot when shut, slides down the hull to open it
        float drop = open * (Y1 - Y0);
        r.sprite("chrome").tint(0xFFB4BBC4);
        strip(r, Y0 - drop, Y1 - drop, 1.5f, FROM, WIDE);
        r.tint(0xFF767D86);
        strip(r, Y1 - drop - 2.6f, Y1 - drop - 1.4f, 1.9f, FROM + 1, WIDE - 2);
        // frame
        r.sprite("paint_dark").noTint();
        lip(r, Y1, Y1 + 2);
        if (open > 0) lip(r, Y0 - 2, Y0);
        strip(r, Y0, Y1, 2.4f, FROM - 1, 1);
        strip(r, Y0, Y1, 2.4f, FROM + WIDE, 1);
        r.sprite("paint_light").tint(open > 0.02f && (int) (age / 8) % 2 == 0 ? 0xFFFFC44D : 0xFF4A505A);
        for (int at : new int[] {FROM - 1, FROM + WIDE}) strip(r, Y1 + 2, Y1 + 3.6f, 2.0f, at, 1);
        r.noTint();
        if (age < 0) return;
        for (int i = 0; i < COUNT; i++) {
            float out = age - FIRST - i * EVERY;
            if (out >= 0) satellite(r, out);
        }
    }

    /** The edges of the waiting satellites in the slot; after each one leaves, the rest step down to the slot's floor. */
    private static void stack(RenderCtx r, float age) {
        int gone = age < FIRST ? 0 : Math.min(COUNT, (int) ((age - FIRST) / EVERY) + 1);
        float step = 4.6f, slide = gone == 0 ? 0 : step * (1 - ease((age - FIRST - (gone - 1) * EVERY - 6) / 12));
        for (int i = 0; i < Math.min(4, COUNT - gone); i++) {
            float y = Y0 + 1 + i * step + slide;
            if (y + 3.2f > Y1) break;
            r.sprite("paint_light").tint(0xFFC9CFD8);
            strip(r, y, y + 2.2f, 1.0f, FROM + 2, WIDE - 4);
            r.sprite("copper_coil").tint(0xFFFFD878);
            strip(r, y + 2.2f, y + 3.2f, 1.0f, FROM + 2, WIDE - 4);
            r.sprite("carbon").tint(0xFF22262E);
            for (int at = FROM + 3; at < FROM + WIDE - 3; at += 4) strip(r, y + 0.4f, y + 1.8f, 1.2f, at, 1);
        }
        r.noTint();
    }

    /** One satellite, "out" ticks after it left the stack: a flat bus that slides out of the hull (with a slow drift aft,
     *  so the row slants), then two wings unfold. */
    private static void satellite(RenderCtx r, float out) {
        float z = -18 - 1.9f * out, y = Y0 + 2.6f - 0.5f * Math.max(0, out - 14), unfold = ease((out - 34) / 50);
        r.push().translate(0, y, z).rotate(2, (float) Math.sin(out * 0.02f) * 4 * unfold, 0, 0, 0);
        r.sprite("paint_light").tint(0xFFD7DCE4).box(-21, -1.6f, -12, 21, 1.6f, 12);
        r.sprite("copper_coil").tint(0xFFFFD878).box(-21.4f, -0.6f, -12.4f, 21.4f, 0.6f, 12.4f);
        r.sprite("carbon").tint(0xFF2A2F38).box(-15, 1.6f, -8, -4, 2.3f, 8).box(4, 1.6f, -8, 15, 2.3f, 8);
        r.sprite("steel_bare").noTint().box(-2, 1.6f, -3, 2, 4, 3).box(-19, -3, -2, -16, -1.6f, 2);
        float len = 46 * unfold;
        if (len > 0.5f) for (int side = -1; side <= 1; side += 2) {
            r.sprite("steel_bare").noTint().box(side * 21, -0.5f, -1, side * 25, 0.5f, 1);
            for (int i = 0; i < 4; i++) {                                   // four cell panels per wing
                float a = 25 + len * i / 4, b = 25 + len * (i + 1) / 4 - 0.8f * unfold;
                if (b - a < 0.3f) continue;
                r.sprite("solar_blue").noTint().box(side * a, -0.45f, -11, side * b, 0.45f, 11);
            }
        }
        r.noTint();
        r.pop();
    }
}
