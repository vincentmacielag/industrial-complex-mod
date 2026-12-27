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
 * 043: Western twin 35 mm air-defence gun turret (aa_gun). Pixels (16 = 1 block), origin = middle of the base pad on the ground,
 * +z = ahead at yaw 0. Gun pivot at (0, 30, 4), muzzle tips at z = 108 + recoil, matching MilClient.TurretR.aa().
 */
public final class AaGunModel {
    private AaGunModel() {}

    private static final int OD = 0x626C52, OD2 = 0x525B44, OD3 = 0x717C60, IRON = 0x363A40, IRON2 = 0x454A51, DARK = 0x26292E, RADAR = 0xC8C4B4;

    public static void draw(RenderCtx c, float yaw, float pitch, float rec, boolean far) {
        // ---- base plate: chamfered concrete/steel octagon pad (80 x 80 px) with corner jacks, junction box & cable conduit
        col(c, 0x8F8E86); cut(c, 1, -40f, 0, -40f, 40f, 2.6f, 40f, 9f);
        col(c, IRON2); cut(c, 1, -36f, 2.6f, -36f, 36f, 3.8f, 36f, 8f);
        if (!far) {
            for (int s = -1; s <= 1; s += 2) {
                haz(c).box(-22f, .4f, s * 39.8f, 22f, 2.1f, s * 40.2f).box(s * 39.8f, .4f, -22f, s * 40.2f, 2.1f, 22f);
                for (int t = -1; t <= 1; t += 2) {
                    col(c, STEEL); cup(c, 1, 1, s * 31f, 4.1f, t * 31f, 2.8f, .7f, 10);
                    col(c, BOLT); cup(c, 1, 1, s * 31f, 4.7f, t * 31f, 1.5f, .9f, 6);
                }
            }
            // power/data junction cabinet on base deck + armoured conduit into pedestal
            col(c, OD2); soft(c, 27f, 3.8f, -24f, 35.5f, 12.2f, -11f, .8f);
            door(c, 0, 1, 35.5f, -22.6f, 4.8f, -12.4f, 11.2f, OD);
            slots(c, 0, 1, 35.85f, -21.2f, 8.6f, -16.8f, 10.6f, 4);
            col(c, BLACK);
            for (int i = 0; i < 2; i++) {
                float z = -20f + i * 5f;
                pipe(c, .85f, 6, 27.2f, 8f, z, 24.5f, 7.6f, z, 22.8f, 5.4f, z * .85f, 19.5f, 5.2f, z * .75f);
                col(c, STEEL); tube(c, 0, 26.8f, 8f, z, 1.25f, .9f, 8); col(c, BLACK);
            }
        }

        // ---- fixed armoured pedestal & slewing ring (y = 3.8..16.5)
        col(c, IRON); tube(c, 1, 0, 5.0f, 0, 29f, 2.4f, far ? 12 : 20);
        col(c, OD); rod(c, 1, 0, 10.2f, 0, 26.5f, 23.5f, 8.2f, far ? 12 : 20);
        col(c, IRON2); tube(c, 1, 0, 14.8f, 0, 24.5f, 2.2f, far ? 12 : 20);
        col(c, DARK); tube(c, 1, 0, 16.4f, 0, 22.5f, 1.4f, far ? 10 : 18);
        if (!far) {
            bolts(c, 1, 0, 6.2f, 0, 27.6f, 16, .65f, .6f);
            bolts(c, 1, 0, 15.9f, 0, 23.4f, 16, .55f, .55f);
            for (int s = -1; s <= 1; s += 2) {
                col(c, OD2).box(-6f, 6.4f, s * 22.5f, 6f, 13.6f, s * 25.8f);
                door(c, 2, s, s * 25.8f, -5.2f, 7f, 5.2f, 13f, OD);
            }
        }

        // ---- rotating turret
        c.push().rotate(1, -yaw, 0, 0, 0);

        // main faceted hull: sloped side cheeks, angled glacis front, rear bustle (x = -29..29, y = 16.8..44, z = -34..28)
        col(c, OD);
        prism(c, 0, -24f, 24f,
                -33f, 17f,   25f, 17f,   29f, 23f,   25f, 38f,   16f, 44.5f,
                -22f, 44.5f, -34f, 39f,  -35f, 23f);
        // side stepped armour cheeks bridging out to x = +-29
        for (int s = -1; s <= 1; s += 2) {
            col(c, OD2);
            prism(c, 0, s * 23.5f, s * 29.5f,
                    -28f, 19f,   19f, 19f,   23f, 25f,   19f, 37f,
                    -18f, 39f,   -30f, 34f,  -30f, 22f);
            if (!far) {
                // side access doors, bolt lines, grab handles, front smoke grenade launchers
                door(c, 0, s, s * 29.5f, -15f, 21f, 3f, 35.5f, OD);
                panel(c, 0, s, s * 29.5f, 5f, 22f, 17f, 34.5f, OD3, true);
                panel(c, 0, s, s * 29.5f, -27f, 23f, -17f, 33.5f, OD, true);
                col(c, IRON); grab(c, s * 29.2f, 36.2f, -22f, s * 29.2f, 36.2f, -8f, s * 1.7f, 0, 0, .42f);
                // 3-tube smoke discharger bank on front cheek corner
                col(c, IRON2); c.box(s * 24f, 30f, 19f, s * 28.5f, 34.5f, 23.5f);
                for (int i = 0; i < 3; i++) {
                    c.push(); c.translate(s * (25.2f + i * 1.1f), 33.4f, 23f);
                    c.rotate(1, s * 22f, 0, 0, 0); c.rotate(0, -28f, 0, 0, 0);
                    col(c, IRON); hollow(c, 2, 0, 0, 2.4f, .95f, .62f, 4.8f, 8);
                    col(c, DARK); disc(c, 2, 1, 0, 0, .3f, .65f, 8);
                    c.pop();
                }
            }
            // twin 35 mm side ammunition magazines & armoured feed chutes (x = +-30.1..39.8)
            col(c, OD3); cut(c, 0, s * 30.1f, 21.8f, -24f, s * 39.8f, 36.5f, 6f, 2.2f);
            col(c, IRON2); c.box(s * 29.6f, 20.5f, -20f, s * 38.6f, 21.8f, 4f);
            if (!far) {
                panel(c, 0, s, s * 39.8f, -21f, 24f, -7f, 34f, OD, true);
                panel(c, 0, s, s * 39.8f, -5f, 24f, 4f, 34f, OD2, true);
                col(c, 0xC9A227); lay(c, 0, s, s * 39.8f, -20f, 22.8f, 3f, 23.6f, .14f); // ammo stencil stripe
                for (int i = 0; i < 3; i++) {
                    float z = -19f + i * 9f;
                    col(c, STEEL); c.box(s * 39.2f, 34.5f, z - .8f, s * 40.5f, 36.8f, z + .8f); // lid latches
                }
                // armoured feed chute from magazine into gun trunnion
                chute(c, new float[] {s * 34.5f, 32f, 5f}, new float[] {s * 26f, 33f, 9f}, new float[] {s * 17f, 30.5f, 7f}, 2.4f, 6, false);
            } else {
                col(c, IRON2); c.box(s * 17f, 28f, 4f, s * 30.5f, 33f, 9f);
            }
        }

        // front glacis panel, rear cooling radiator bustle & exhausts
        if (!far) {
            panel(c, 2, 1, 29f, -6f, 23.5f, 6f, 35.5f, OD2, true);
            col(c, OD2); soft(c, -21f, 22f, -38.5f, 21f, 37.5f, -34f, 1.4f);
            panel(c, 2, -1, -38.5f, -18f, 24f, -3f, 35.5f, OD, true);
            slots(c, 2, -1, -38.85f, -16.5f, 25.5f, -4.5f, 34f, 6);
            panel(c, 2, -1, -38.5f, 2f, 24f, 18f, 35.5f, OD, true);
            slots(c, 2, -1, -38.85f, 3.5f, 25.5f, 16.5f, 34f, 6);
            for (int s = -1; s <= 1; s += 2) {
                col(c, IRON); tube(c, 2, s * 18f, 39.5f, -34f, 1.8f, 5f, 10);
                col(c, DARK); disc(c, 2, -1, s * 18f, 39.5f, -36.55f, 1.3f, 10);
            }
            // roof hatches, crew cupola ring, lifting eyes, whip aerial
            col(c, OD2); cup(c, 1, 1, -13f, 45.2f, -4f, 6.2f, 1.4f, 14);
            col(c, OD3); cup(c, 1, 1, -13f, 46.1f, -4f, 5.2f, .6f, 14);
            panel(c, 1, 1, 44.5f, 6f, -10f, 19f, 4f, OD2, true);
            col(c, IRON); grab(c, -21f, 44.6f, -18f, -21f, 44.6f, 6f, 0, 2.2f, 0, .45f);
            grab(c, 21f, 44.6f, -18f, 21f, 44.6f, 6f, 0, 2.2f, 0, .45f);
            // rear-left whip antenna
            col(c, IRON); tube(c, 1, -21f, 46f, -26f, 1.4f, 3f, 8);
            col(c, DARK); rod(c, 1, -21f, 60f, -26f, .45f, .18f, 26f, 6);
            // red/green beacon on rear right
            col(c, IRON); tube(c, 1, 20f, 45.2f, -24f, 1.4f, 1.4f, 8);
            col(c, 0xD93830); tube(c, 1, 20f, 46.8f, -24f, 1.0f, 1.8f, 8);
        }

        // ---- roof search radar (rear center, y = 44.5..62, z = -16): mast + curved planar/slotted dish + feed boom
        col(c, IRON2); tube(c, 1, 0, 46.5f, -16f, 4.6f, 4f, far ? 8 : 14);
        col(c, OD2); cut(c, 1, -4.5f, 48.5f, -20.5f, 4.5f, 53.5f, -11.5f, 1.2f);
        // search bar dish: angled frame + 5 curved vertical facets + slotted front face
        col(c, IRON); c.box(-2.4f, 53.5f, -18f, 2.4f, 57.5f, -14f);
        for (int i = -2; i <= 2; i++) {
            float x0 = i * 9f - 4.5f, x1 = i * 9f + 4.5f;
            float z0 = -15.5f + Math.abs(i) * 1.1f;
            col(c, OD3).box(x0, 54.5f, z0 - 1.6f, x1, 61.5f, z0);
            col(c, RADAR).box(x0 + .4f, 55.1f, z0, x1 - .4f, 60.9f, z0 + .6f);
            if (!far) { col(c, DARK); for (int k = 0; k < 3; k++) c.box(x0 + .6f, 56f + k * 1.7f, z0 + .55f, x1 - .6f, 56.5f + k * 1.7f, z0 + .75f); }
        }
        if (!far) {
            col(c, IRON); pipe(c, .55f, 6, 0, 56f, -14.5f, 0, 58f, -6.5f);
            col(c, DARK); cut(c, 2, -2.2f, 56.8f, -7.2f, 2.2f, 59.4f, -4.8f, .4f); // feed horn
        }

        // ---- roof tracking radar + EO/IR sight pod (front center, y = 44.5..55, z = +10)
        col(c, OD2); tube(c, 1, 0, 46.2f, 11f, 5.2f, 3.4f, far ? 8 : 14);
        col(c, IRON2); cut(c, 2, -5.5f, 47.8f, 5.5f, 5.5f, 54.8f, 15.5f, 1.4f);
        col(c, RADAR); rod(c, 2, 0, 51.3f, 17.5f, 4.4f, 1.6f, 4.2f, far ? 8 : 14);
        col(c, RADAR); disc(c, 2, 1, 0, 51.3f, 19.6f, 1.6f, far ? 8 : 14);
        if (!far) {
            bolts(c, 2, 0, 51.3f, 15.6f, 4.7f, 10, .35f, .35f);
            // EO/IR sight pod offset right beside tracking radar
            col(c, OD2); tube(c, 1, 9.5f, 46.5f, 11f, 2.2f, 4f, 10);
            sensor(c, 9.5f, 51.2f, 11.5f, 1.55f, OD, false);
        }

        // ---- elevating twin 35 mm cannons (EXACT pivot (0, 30, 4), EXACT muzzle z = 108 + rec)
        c.push().rotate(0, pitch, 0, 30, 4);
        // armoured cross-axle & mantlet block tying both guns together
        col(c, IRON2); c.box(-18f, 26f, -2f, 18f, 34f, 10f);
        for (int s : new int[] {-1, 1}) {
            float bx = s * 14f;
            // curved mantlet & heavy cradle housing (non-recoiling)
            col(c, OD2); cut(c, 2, bx - 5.4f, 24.4f, 0f, bx + 5.4f, 35.6f, 19f, 1.3f);
            col(c, IRON2); cut(c, 2, bx - 4.6f, 25.4f, 19f, bx + 4.6f, 34.6f, 34f, 1.1f);
            if (!far) {
                panel(c, 0, s, bx + s * 5.4f, 3f, 26f, 16f, 34f, OD, true);
                bolts(c, 2, bx, 30f, 19.1f, 4.4f, 8, .35f, .4f);
                // twin hydraulic recoil buffers below & above cradle
                col(c, STEEL); tube(c, 2, bx, 24.6f, 25.3f, 1.55f, 18.6f, 10); tube(c, 2, bx, 35.4f, 23f, 1.35f, 14f, 10);
                // perforated cooling shroud (z = 34..54)
                col(c, IRON); rod(c, 2, bx, 30f, 44f, 3.6f, 3.2f, 20f, 12);
                col(c, DARK);
                for (int i = 0; i < 4; i++) for (int k = 0; k < 6; k++)
                    slit(c, bx, 30f, 3.45f, Math.PI * k / 3 + (i % 2) * Math.PI / 6, .52f, 36.5f + i * 4.4f, 39.2f + i * 4.4f);
                col(c, STEEL); cup(c, 2, 1, bx, 30f, 34.5f, 4.0f, 1.2f, 12); cup(c, 2, 1, bx, 30f, 54.0f, 3.5f, 1.2f, 12);
            } else {
                col(c, IRON); tube(c, 2, bx, 30f, 44f, 3.4f, 20f, 8);
            }
            // recoiling barrel: stepped tapered steel barrel (z = 54..99 + rec)
            col(c, IRON); rod(c, 2, bx, 30f, 67f + rec, 2.75f, 2.35f, 26f, far ? 8 : 14);
            col(c, IRON2); rod(c, 2, bx, 30f, 89f + rec, 2.25f, 1.95f, 20f, far ? 8 : 14);
            // barrel clamp collar & muzzle velocity radar (MVR) measuring collar at z = 95..100
            col(c, STEEL); tube(c, 2, bx, 30f, 79.5f + rec, 2.65f, 2.0f, far ? 8 : 12);
            col(c, OD2); tube(c, 2, bx, 30f, 97.5f + rec, 2.75f, 4.6f, far ? 8 : 12);
            if (!far) {
                col(c, IRON); for (int k = 0; k < 4; k++) slit(c, bx, 30f, 2.8f, Math.PI * k / 2, .45f, 95.8f + rec, 99.2f + rec);
                // slotted muzzle brake / flash suppressor ending cleanly at z = 108 + rec
                col(c, IRON); rod(c, 2, bx, 30f, 102f + rec, 2.0f, 2.95f, 4.2f, 14);
                mouth(c, bx, 30f, 108f + rec, 3.1f, 1.75f, 4.2f, IRON, 14);
                col(c, 0x101113);
                for (int k = 0; k < 6; k++) slit(c, bx, 30f, 3.12f, Math.PI * k / 3, .45f, 104.4f + rec, 107.2f + rec);
            } else {
                col(c, IRON); tube(c, 2, bx, 30f, 104f + rec, 3.0f, 8f, 8);
                col(c, DARK); disc(c, 2, 1, bx, 30f, 108.05f + rec, 1.8f, 8);
            }
        }
        c.pop();
        c.pop();
    }
}
