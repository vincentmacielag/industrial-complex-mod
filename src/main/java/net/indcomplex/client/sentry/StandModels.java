/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.sentry;

import net.indcomplex.client.model.RenderCtx;

import static net.indcomplex.client.sentry.Kit.*;
import static net.indcomplex.client.sentry.SentryModels.*;

/**
 * 043: the two missile launchers on their stands. Pixels (16 = 1 block), origin = middle of the stand on the ground, +z = ahead.
 * Length, height of the tube and the side of the sight are those of the old block models, so the crew and the shot fit as before.
 */
public final class StandModels {
    private StandModels() {}
    private static final int OD = 0x616B52, OD2 = 0x535C46, SANDY = 0x9E8E6C, YELLOW = 0xC9A227, IRON = 0x34373C;

    /** Wire-guided launcher: slim front tube, missile case pushed in from behind, day and night sight on the left, guidance box under it. */
    public static void tow(RenderCtx c, boolean far) {
        final float y = 17f; final int n = far ? 8 : 16;
        tripod(c, 8.4f, 1.9f, 9.2f, .85f, OD, far);
        col(c, OD); tube(c, 1, 0, 7.6f, 0, 2.2f, 2.8f, far ? 8 : 14);
        drive(c, 8.6f, 11.2f, 3.3f, OD, far);
        // saddle: cut block, two cheeks, clamp over the tube
        col(c, OD); cut(c, 0, -2.6f, 11.2f, -3.4f, 2.6f, 13.2f, 4.4f, .6f);
        for (int s = -1; s <= 1; s += 2) { prism(c, 0, s * 2.45f, s * 3.2f, -2.6f, 11.6f, 3.4f, 11.6f, 3.4f, 14.4f, 1.8f, 18.4f, -1f, 18.4f, -2.6f, 14.4f); if (!far) { hub(c, s * 3.2f, y - .4f, .4f, 1.15f, OD2, false); col(c, SEAM); lay(c, 0, s, s * 3.2f, -1.4f, 12.4f, 2.2f, 14.2f, .1f); } }
        // launch tube
        col(c, OD); rod(c, 2, 0, y, 13.4f, 2.05f, 19.6f, n);
        col(c, OD2); tube(c, 2, 0, y, 3.4f, 2.6f, 1.4f, n); tube(c, 2, 0, y, 14f, 2.25f, .7f, n);
        hollow(c, 2, 0, y, 23.2f, 2.5f, 1.85f, 1.6f, n, true);
        col(c, 0x141517); disc(c, 2, 1, 0, y, 22.8f, 1.9f, n);
        // missile case
        col(c, SANDY); rod(c, 2, 0, y, -4.6f, 2.35f, 15.4f, n);
        col(c, OD2); tube(c, 2, 0, y, -12.9f, 2.85f, 2.2f, n); col(c, SEAM); disc(c, 2, -1, 0, y, -14.02f, 2.3f, n); col(c, OD); disc(c, 2, -1, 0, y, -14.1f, 2.05f, n);
        if (!far) {
            col(c, 0x7F7156); for (float z : new float[] {-10.8f, -7.4f, -3.6f}) tube(c, 2, 0, y, z, 2.5f, .5f, n);
            col(c, YELLOW); tube(c, 2, 0, y, -9f, 2.42f, .5f, n);
            col(c, 0x2A2C2F); slit(c, 0, y, 2.36f, .1, .5f, -6.6f, -4.4f); slit(c, 0, y, 2.36f, Math.PI - .1, .5f, -6.6f, -4.4f);
            col(c, STEEL); for (int s = -1; s <= 1; s += 2) c.box(s * 2.2f, y - .5f, 2.4f, s * 3.1f, y + .5f, 4.2f);       // clamp locks
            bolts(c, 2, 0, y, 4.1f, 2.35f, 8, .16f, .25f); bolts(c, 2, 0, y, 23.95f, 2.2f, 8, .13f, .2f);
            col(c, BLACK); grab(c, 0, y + 2f, 9.6f, 0, y + 2f, 13f, 0, 1.3f, 0, .26f);
            for (int s = -1; s <= 1; s += 2) { col(c, STEEL); pipe(c, .3f, 6, s * 1.6f, 12f, -3.3f, s * 3f, 11.6f, -5.4f); col(c, BLACK); tube(c, 1, s * 3.1f, 11.9f, -5.7f, .75f, 1.5f, 10); }          // two aiming knobs
        }
        // sight group on the left: day sight and tracker below, night sight above
        col(c, OD); c.box(2.9f, y - 1.6f, -1f, 4.2f, y + .6f, 2.6f);
        cut(c, 2, 4f, y - 3.2f, -4.6f, 8.8f, y + 1.6f, 4.4f, .6f);
        col(c, IRON).box(4.5f, y - 2.7f, 4.4f, 8.3f, y + 1.1f, 4.55f, 63 - 4);
        lens(c, 6f, y - .7f, 4.6f, 1.35f, BLUE, far); lens(c, 7.75f, y + .55f, 4.6f, .5f, AMBER, far);
        col(c, OD2); cut(c, 2, 4.4f, y + 1.9f, -3f, 8.2f, y + 4.6f, 5.4f, .7f); c.box(5f, y + 1.5f, -1.6f, 7.6f, y + 2f, 3.4f);
        lens(c, 6.3f, y + 3.25f, 5.5f, 1.1f, AMBER, far);
        col(c, BLACK); tube(c, 2, 5.6f, y - .6f, -5.4f, .8f, 1.8f, far ? 6 : 12); tube(c, 2, 5.6f, y - .6f, -6.7f, 1.15f, .85f, 1f, far ? 6 : 12);
        tube(c, 2, 6.3f, y + 3.3f, -3.8f, .7f, 1.8f, far ? 6 : 10);
        if (!far) {
            col(c, OD); c.box(3.9f, y + 1.6f, 1f, 8.9f, y + 1.85f, 5.8f);                                            // sun roof
            door(c, 0, 1, 8.8f, -3.6f, y - 2.4f, .8f, y + .8f, OD); panel(c, 0, 1, 8.8f, 1.8f, y - 2.4f, 3.8f, y + .8f, OD, true);
            panel(c, 0, 1, 8.2f, -2.2f, y + 2.7f, 2.6f, y + 3.9f, OD2, true); slots(c, 1, 1, y + 4.6f, 5.2f, -2f, 7.4f, 1.4f, 5);
            col(c, 0x868C94); tube(c, 2, 8.9f, y + 3.3f, 3.8f, .55f, 2.6f, 10); col(c, BOLT); tube(c, 2, 8.9f, y + 3.3f, 5.3f, .25f, .5f, 6);                                             // cooling bottle
            col(c, STEEL); tube(c, 2, 7.6f, y + .2f, -4.9f, .3f, .7f, 8);
        }
        // guidance box hung on the right, with its hoses
        col(c, OD2); soft(c, -7.8f, 8.6f, -4.6f, -4f, 14f, 1.6f, .45f); col(c, STEEL).box(-4.2f, 11.8f, -1.8f, -2.4f, 12.4f, -1f).box(-4.2f, 11.8f, .2f, -2.4f, 12.4f, 1f);
        if (far) return;
        panel(c, 0, -1, -7.8f, -3.8f, 9.4f, .8f, 12.8f, OD2, true); slots(c, 0, -1, -8.12f, -3f, 10f, -.2f, 12.2f, 5);
        for (int i = 0; i < 3; i++) { col(c, STEEL); cup(c, 2, 1, -7f + i * 1.1f, 12.4f, 1.8f, .36f, .5f, 8); }
        panel(c, 2, 1, 1.6f, -7.2f, 9.2f, -4.8f, 11.4f, OD2, true);
        col(c, BLACK); pipe(c, .28f, 6, -7f, 12.4f, 2f, -7f, 12f, 3.6f, -4.4f, 10f, 4.6f, 0, 9.6f, 5.4f, 4.6f, 11f, 4f, 6.6f, 13f, 2.4f, 6.6f, y - 3f, 1.8f);
        pipe(c, .24f, 6, -5.9f, 12.4f, 2f, -5.6f, 13f, 3f, -4f, 14.4f, 3.4f, -2.6f, 15.6f, 3.4f);
        grab(c, -5.9f, 13.9f, -2.8f, -5.9f, 13.9f, -.2f, 0, .9f, 0, .2f);
    }

    /** Fire-and-forget launcher: long smooth case with cushioned eight-sided ends, large sight unit on the right, small search head on top. */
    public static void spike(RenderCtx c, boolean far) {
        final float y = 16.5f; final int n = far ? 8 : 16, G = 0x6E7660, G2 = 0x5C644F;
        tripod(c, 8.2f, 1.9f, 9f, .75f, IRON + 0x101010, far);
        col(c, G2); tube(c, 1, 0, 7.6f, 0, 2f, 2.6f, far ? 8 : 14);
        drive(c, 8.6f, 10.8f, 3f, G2, far);
        col(c, G2); cut(c, 0, -2f, 10.8f, -3f, 2f, 12.6f, 4f, .6f);
        for (int s = -1; s <= 1; s += 2) prism(c, 0, s * 1.7f, s * 2.6f, -2f, 11.2f, 2.8f, 11.2f, 2.8f, 13.6f, 1.6f, 16.4f, -.8f, 16.4f, -2f, 13.6f);
        // missile case with ribs, end cushions, front lid
        col(c, G); rod(c, 2, 0, y, 2f, 2.3f, 32f, n);
        for (int e = -1; e <= 1; e += 2) {
            float z = e > 0 ? 19.4f : -15.4f;
            col(c, 0x2B2D30); c.push(); c.translate(0, y, 0); c.rotate(2, 0, 0, 0, 0);
            prism(c, 2, z - 1.5f, z + 1.5f, -1.4f, -3.3f, 1.4f, -3.3f, 3.3f, -1.4f, 3.3f, 1.4f, 1.4f, 3.3f, -1.4f, 3.3f, -3.3f, 1.4f, -3.3f, -1.4f);
            if (!far) { col(c, 0x1C1D20); prism(c, 2, z - .3f, z + .3f, -1.5f, -3.45f, 1.5f, -3.45f, 3.45f, -1.5f, 3.45f, 1.5f, 1.5f, 3.45f, -1.5f, 3.45f, -3.45f, 1.5f, -3.45f, -1.5f); }
            c.pop();
            col(c, SEAM); disc(c, 2, e, 0, y, z + e * 1.56f, 2.3f, n); col(c, e > 0 ? 0x7C846E : G2); disc(c, 2, e, 0, y, z + e * 1.64f, 2.05f, n);
            if (!far) { col(c, STEEL); cup(c, 2, e, 0, y, z + e * 1.7f, .6f, .3f, 8); bolts(c, 2, 0, y, z + e * 1.6f, 1.6f, 6, .15f, .2f * e); }
        }
        if (!far) {
            col(c, G2); for (float z : new float[] {-11.4f, -6.4f, 5.6f, 11f, 15.4f}) tube(c, 2, 0, y, z, 2.5f, .55f, n);
            col(c, YELLOW); tube(c, 2, 0, y, 13.4f, 2.38f, .45f, n); col(c, 0x8C3A2C); tube(c, 2, 0, y, 12.5f, 2.38f, .3f, n);
            col(c, 0x24262A); slit(c, 0, y, 2.31f, 0, .55f, 6.6f, 9.8f); slit(c, 0, y, 2.31f, Math.PI, .55f, 6.6f, 9.8f); slit(c, 0, y, 2.31f, Math.PI * .8, .3f, -10f, -7.4f);
            col(c, STEEL); for (float z : new float[] {-1.4f, 2.4f}) { tube(c, 2, 0, y, z, 2.6f, .6f, n); c.box(-.5f, y + 2.4f, z - .5f, .5f, y + 3.1f, z + .5f); }                          // straps with locks
            col(c, BLACK); grab(c, 0, y + 2.2f, -5.4f, 0, y + 2.2f, -9.8f, 0, 1.3f, 0, .26f);
        }
        // sight unit on the right
        col(c, G2); c.box(-3.9f, y - 1.6f, -.6f, -2.3f, y + .8f, 2.6f);
        col(c, G); cut(c, 2, -9.6f, 12.2f, -2f, -3.7f, 20.8f, 7f, .8f);
        col(c, IRON).box(-9f, 12.8f, 7f, -4.3f, 20.2f, 7.15f, 63 - 4);
        lens(c, -6.6f, 18.2f, 7.2f, 1.55f, BLUE, far); lens(c, -6.1f, 14.6f, 7.2f, 1.25f, AMBER, far); lens(c, -8.2f, 14.4f, 7.2f, .5f, TEAL, far);
        col(c, BLACK); tube(c, 2, -6.4f, 17.6f, -2.8f, .9f, 1.8f, far ? 6 : 12); tube(c, 2, -6.4f, 17.6f, -4.2f, 1.35f, .95f, 1.2f, far ? 6 : 12);
        if (!far) {
            col(c, G); c.box(-9.7f, 20.7f, 2.6f, -3.6f, 21f, 8.6f); for (int s = -1; s <= 1; s += 2) c.box(-6.65f + s * 3.05f, 18.8f, 6.8f, -6.65f + s * 2.85f, 20.8f, 8.4f);
            door(c, 0, -1, -9.6f, -1f, 13.2f, 3f, 17f, G); panel(c, 0, -1, -9.6f, 4f, 13.2f, 6.2f, 19.6f, G, true); panel(c, 0, -1, -9.6f, -1f, 18f, 3f, 19.8f, G, true);
            panel(c, 2, -1, -2f, -8.8f, 13f, -4.6f, 15.4f, G2, true); col(c, 0x2FA055); lay(c, 2, -1, -2.34f, -8.2f, 14.6f, -7.8f, 15f, .05f); col(c, 0xB23A2E); lay(c, 2, -1, -2.34f, -7.4f, 14.6f, -7f, 15f, .05f);
            for (int i = 0; i < 3; i++) { col(c, BLACK); lay(c, 2, -1, -2.34f, -6.6f + i * .7f, 13.5f, -6.15f + i * .7f, 14f, .05f); }
            col(c, STEEL); cup(c, 2, -1, -8.5f, 12.8f, -2.2f, .35f, .5f, 8);
            col(c, BLACK); pipe(c, .28f, 6, -8.5f, 12.8f, -2.4f, -8.5f, 11.6f, -3.4f, -5f, 9.6f, -3.6f, -1f, 9.7f, -3.4f);
            for (int s = -1; s <= 1; s += 2) { col(c, STEEL); pipe(c, .28f, 6, s * 1.2f, 11.6f, -2.9f, s * 2.4f, 11f, -5f); col(c, BLACK); pipe(c, .55f, 8, s * 2.5f, 10f, -5.3f, s * 2.5f, 12.4f, -5f); }                 // hand grips
        }
        // search head for the automatic mode: post, round turret with a window
        col(c, STEEL); tube(c, 1, -6.5f, 21.2f, 4.5f, .55f, 1.2f, 8);
        col(c, G2); tube(c, 1, -6.5f, 21.9f, 4.5f, 1.5f, .4f, far ? 8 : 14); col(c, G); tube(c, 1, -6.5f, 23.2f, 4.5f, 1.35f, 2.2f, far ? 8 : 14); tube(c, 1, -6.5f, 24.6f, 4.5f, 1.35f, .8f, .7f, far ? 8 : 14);
        col(c, 0x101113).box(-7.4f, 22.5f, 5.4f, -5.6f, 24f, 5.95f, 63 - 4); lens(c, -6.5f, 23.25f, 5.95f, .55f, BLUE, far);
    }
}
