/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo.show;

import net.indcomplex.client.model.RenderCtx;

/** The two cargo planes in pixels, nose to +z, wheels on y = 0: no passenger windows, a cargo door. */
final class ShowPlanes {
    private ShowPlanes() {}
    private static final int WHITE = 0xFFE8EAEC, GREY = 0xFFB4BAC0, ARMY = 0xFF8C949A, BLACK = 0xFF1C1E22, WIN = 0xFF35505E, YELLOW = 0xFFE0B030;

    private static void box(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite("paint_white").tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void both(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, tint, x0, y0, z0, x1, y1, z1);
        box(r, tint, -x1, y0, z0, -x0, y1, z1);
    }
    private static void cyl(RenderCtx r, int tint, float x, float y, float z, float rad, float len) {
        r.sprite("paint_white").tint(tint).cylinder(2, x, y, z, rad, len, 12);
    }
    private static void wheel(RenderCtx r, float x, float z) {
        r.sprite("indcomplex:block/vehicle/tire").tint(0xFFFFFFFF).cylinder(0, x, 4, z, 4, 3, 10);
    }

    /** Four propellers, high wing, loading ramp under the tail. */
    static void turboprop(RenderCtx r, int colour, float spin) {
        cyl(r, ARMY, 0, 20, 0, 11, 110);
        r.sprite("paint_white").tint(ARMY).cone(2, 0, 19, 63, 11, 4, 16, 12);
        r.sprite("paint_white").tint(ARMY).cone(2, 0, 23, -70, 3, 11, 30, 12);
        box(r, WIN, -6, 24, 62, 6, 28, 69);
        both(r, BLACK, 10.6f, 12, -46, 11.4f, 13, -20);            // ramp seam
        both(r, BLACK, 10.6f, 12, -46, 11.4f, 25, -45);
        both(r, colour, 10.7f, 17, -10, 11.3f, 20, 40);
        box(r, GREY, -96, 30, -4, 96, 33, 20);
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i < 2; i++) {
                float x = s * (30 + i * 28);
                cyl(r, GREY, x, 27, 18, 5, 26);
                r.sprite("paint_white").tint(BLACK).cone(2, x, 27, 33, 3, 1, 5, 8);
                r.push().rotate(2, spin * s + i * 37, x, 27, 34);
                box(r, BLACK, x - 1, 13, 33.5f, x + 1, 41, 34.5f);
                box(r, BLACK, x - 14, 26, 33.5f, x + 14, 28, 34.5f);
                r.pop();
            }
        box(r, ARMY, -1.5f, 28, -86, 1.5f, 52, -66);
        box(r, colour, -1.7f, 52, -86, 1.7f, 62, -72);
        both(r, GREY, 2, 28, -86, 36, 30, -70);
        both(r, ARMY, 9, 6, -14, 15, 16, 16);                      // gear housings
        for (int s = -1; s <= 1; s += 2) { wheel(r, s * 14, -7); wheel(r, s * 14, 8); }
        box(r, GREY, -1, 4, 52, 1, 11, 54);
        wheel(r, 0, 53);
    }

    /** Swept wing, two engines, a big door on the left side of the main deck. */
    static void jet(RenderCtx r, int colour) {
        cyl(r, WHITE, 0, 22, 0, 11, 150);
        r.sprite("paint_white").tint(WHITE).cone(2, 0, 22, 85, 11, 4, 20, 12);
        r.sprite("paint_white").tint(WHITE).cone(2, 0, 25, -90, 3, 11, 30, 12);
        box(r, WIN, -6, 26, 84, 6, 30, 90);
        box(r, YELLOW, 10.7f, 17, 26, 11.5f, 18, 52);              // cargo door frame
        box(r, YELLOW, 10.7f, 30, 26, 11.5f, 31, 52);
        box(r, YELLOW, 10.7f, 17, 26, 11.5f, 31, 27);
        box(r, YELLOW, 10.7f, 17, 51, 11.5f, 31, 52);
        both(r, colour, 10.6f, 14, -70, 11.2f, 16, 70);
        for (int i = 0; i < 7; i++) {
            float x0 = 8 + i * 12;
            both(r, GREY, x0, 15, -14 - i * 9, x0 + 12.5f, 17, 24 - i * 11);
        }
        for (int s = -1; s <= 1; s += 2) {
            cyl(r, GREY, s * 34, 9, 8, 7, 28);
            cyl(r, BLACK, s * 34, 9, 22.6f, 5.5f, 1);
        }
        both(r, GREY, 33, 12, 0, 35, 16, 14);
        box(r, colour, -1.6f, 32, -96, 1.6f, 50, -68);
        box(r, colour, -1.6f, 50, -100, 1.6f, 64, -82);
        for (int i = 0; i < 3; i++) both(r, GREY, 3 + i * 10, 26, -98 + i * 2, 13.5f + i * 10, 28, -80 - i * 2);
        for (int s = -1; s <= 1; s += 2) {
            box(r, GREY, s * 14 - 1, 7, -8, s * 14 + 1, 15, -5);
            wheel(r, s * 14, -12); wheel(r, s * 14, -2);
        }
        box(r, GREY, -1, 4, 68, 1, 13, 70);
        wheel(r, 0, 69);
    }
}
