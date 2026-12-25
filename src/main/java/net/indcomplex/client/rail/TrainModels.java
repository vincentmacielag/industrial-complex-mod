/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.rail;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.rail.TrainPose;

/** Rolling stock built from boxes/cylinders in pixel units (16 px = 1 m): x = across, y = up from the rail head, z = along (front at +z). */
final class TrainModels {
    private TrainModels() {}

    // ------------------------------------------------------------------ shared pieces
    static void bogie(RenderCtx r, float z, float wheelDeg, boolean powered) {
        r.push().translate(0, 0, z);
        // frame
        r.sprite("paint_dark").noTint();
        r.box(-17f, 8f, -34f, -13f, 13f, 34f);  r.box(13f, 8f, -34f, 17f, 13f, 34f);
        r.box(-17f, 9f, -3f, 17f, 14f, 3f);
        r.sprite("steel_bare");
        r.box(-14.5f, 12f, -26f, -11.5f, 16f, -22f);  r.box(11.5f, 12f, -26f, 14.5f, 16f, -22f);   // springs
        r.box(-14.5f, 12f, 22f, -11.5f, 16f, 26f);  r.box(11.5f, 12f, 22f, 14.5f, 16f, 26f);
        for (int ax = -1; ax <= 1; ax += 2) {
            float az = ax * 26f;
            r.push().rotate(0, wheelDeg * (ax > 0 ? 1 : 1), 0, 7.4f, az);
            r.sprite("cast_iron");
            r.cylinder(0, -11.5f, 7.4f, az, 7.4f, 2.4f, 14); r.cylinder(0, 11.5f, 7.4f, az, 7.4f, 2.4f, 14);   // wheel discs
            r.sprite("steel_bare");
            r.cylinder(0, -11.5f, 7.4f, az, 7.7f, 0.8f, 14); r.cylinder(0, 11.5f, 7.4f, az, 7.7f, 0.8f, 14);   // tyre rim
            r.sprite("chrome");
            r.cylinder(0, 0, 7.4f, az, 1.4f, 23f, 8);   // axle
            r.sprite("paint_red");
            r.box(-12.9f, 8.4f, az - 1f, -12.4f, 13.5f, az + 1f);  r.box(12.4f, 8.4f, az - 1f, 12.9f, 13.5f, az + 1f);   // spoke marks show the spin
            r.pop();
            if (powered) { r.sprite("paint_dark"); r.cylinder(0, 0, 11f, az * 0.45f, 4.5f, 16f, 8); }   // traction motor
        }
        r.pop();
    }

    static void couplers(RenderCtx r, float half) {
        r.sprite("paint_dark").noTint();
        for (int s = -1; s <= 1; s += 2) {
            r.box(-3.5f, 11f, s * (half + 2f), 3.5f, 17f, s * (half + 9f), 63);
            r.box(-1f, 9f, s * (half - 2f), 1f, 15f, s * (half + 12f));
            r.sprite("steel_bare"); r.box(-7f, 10.5f, s * (half + 11f), 7f, 17.5f, s * (half + 14f));
            r.sprite("paint_dark");
        }
    }

    static void ladder(RenderCtx r, float x, float z, float y0, float y1) {
        r.sprite("steel_bare");
        r.box(x - 1.2f, y0, z - 3f, x + 0.2f, y1, z - 2f); r.box(x - 1.2f, y0, z + 2f, x + 0.2f, y1, z + 3f);
        for (float y = y0 + 3; y < y1; y += 5) r.box(x - 1.2f, y, z - 3f, x + 0.2f, y + 1f, z + 3f);
    }

    // ------------------------------------------------------------------ locomotive (road switcher, 20.5 m)
    static void loco(RenderCtx r, boolean headlightsOn, boolean disabled, float wheelDeg, boolean night) {
        float L = 164f;
        bogie(r, -103f, wheelDeg, true); bogie(r, 103f, wheelDeg, true);
        couplers(r, L);
        // underframe + fuel tank
        r.sprite("paint_dark").noTint();
        r.box(-24f, 13f, -L, 24f, 19f, L);
        r.sprite("steel_bare"); r.box(-17f, 3f, -48f, 17f, 13f, 48f);
        r.sprite("paint_yellow"); r.box(-24.2f, 13f, -L, 24.2f, 14.5f, L, 0b001100 | 0b110000);   // warning-yellow sill stripe
        // walkway
        r.sprite("warning_stripes"); r.box(-26f, 19f, -L + 6, 26f, 20.5f, L - 6);
        // main body: rear long hood
        r.sprite("paint_navy"); r.box(-22f, 20.5f, -150f, 22f, 52f, 16f);
        r.sprite("paint_yellow"); r.box(-22.2f, 38f, -150f, 22.2f, 41f, 16f);
        // radiator + dynamic brake hump at the rear
        r.sprite("vent_grille"); r.box(-21.5f, 52f, -148f, 21.5f, 54f, -86f);
        r.sprite("paint_navy"); r.box(-21f, 52f, -86f, 21f, 56f, 8f);
        r.sprite("vent_grille"); r.box(-22.3f, 24f, -140f, -21.9f, 37f, -96f, 16); r.box(21.9f, 24f, -140f, 22.3f, 37f, -96f, 32);
        r.sprite("vent_grille"); r.box(-22.3f, 24f, -60f, -21.9f, 37f, -20f, 16); r.box(21.9f, 24f, -60f, 22.3f, 37f, -20f, 32);
        // cooling fan housing + exhaust stack
        r.sprite("steel_bare"); r.cylinder(1, 0, 54f, -118f, 14f, 3f, 14);
        r.sprite("paint_dark"); r.cylinder(1, 0, 56f, -118f, 10f, 2f, 12);
        r.sprite("paint_dark"); r.cylinder(1, 0, 60f, -60f, 4f, 10f, 8);
        // cab
        r.sprite("paint_navy"); r.box(-24f, 20.5f, 16f, 24f, 72f, 96f);
        r.sprite("paint_yellow"); r.box(-24.2f, 38f, 16f, 24.2f, 41f, 96f);
        r.sprite("paint_dark"); r.box(-25f, 72f, 12f, 25f, 76f, 100f);                  // roof
        r.sprite("paint_light"); r.box(-18f, 76f, 30f, 18f, 79f, 84f);                   // roof ac unit
        r.sprite("glass");
        r.box(-24.5f, 48f, 24f, 24.5f, 68f, 88f, 48);                              // (side windows)
        r.box(-23f, 46f, 95.6f, -3f, 68f, 96.4f); r.box(3f, 46f, 95.6f, 23f, 68f, 96.4f); // front windscreens
        r.box(-23f, 46f, 15.6f, 23f, 66f, 16.4f);
        r.sprite("paint_dark"); r.box(-1.5f, 46f, 95f, 1.5f, 68f, 97f);
        // short hood in front of the cab
        r.sprite("paint_navy"); r.box(-20f, 20.5f, 96f, 20f, 40f, 150f);
        r.sprite("paint_yellow"); r.box(-20.2f, 30f, 96f, 20.2f, 32.5f, 150f);
        r.sprite("paint_dark"); r.box(-20f, 40f, 96f, 20f, 42f, 150f);
        // front: number board, headlights, bell
        r.sprite("paint_white"); r.box(-12f, 52f, 96.5f, -3f, 58f, 97.2f);
        r.glow(headlightsOn).sprite("paint_white").tint(headlightsOn ? 0xFFFFF4C0 : 0xFFB0B0B0);
        r.box(-6f, 34f, 150f, 6f, 38f, 151.5f); r.box(-16f, 36f, 150f, -12f, 40f, 151.3f); r.box(12f, 36f, 150f, 16f, 40f, 151.3f);
        r.glow(false).noTint();
        r.sprite("paint_dark"); r.box(-18f, 22f, 150f, 18f, 30f, 152f);
        r.sprite("steel_bare"); r.cylinder(2, 0, 44f, 110f, 3f, 7f, 8);                 // bell
        // rear lights (red)
        r.sprite("paint_red").glow(night); r.box(-6f, 34f, -151f, 6f, 38f, -149.5f); r.glow(false);
        // handrails + steps
        r.sprite("steel_bare");
        for (int s = -1; s <= 1; s += 2) {
            r.box(s * 25f - 0.5f, 20.5f, -148f, s * 25f + 0.5f, 31f, -146f);
            r.box(s * 25f - 0.5f, 31f, -148f, s * 25f + 0.5f, 32f, 14f);
            r.box(s * 25f - 0.5f, 20.5f, 12f, s * 25f + 0.5f, 31f, 14f);
            r.box(s * 25f - 0.5f, 20.5f, 98f, s * 25f + 0.5f, 31f, 100f); r.box(s * 25f - 0.5f, 31f, 98f, s * 25f + 0.5f, 32f, 148f);
            ladder(r, s * 26f, 44f, 14f, 30f);  ladder(r, s * 26f, -150f + 14f, 14f, 30f);
        }
        // horn
        r.sprite("chrome"); r.cylinder(1, 10f, 80f, 70f, 2f, 5f, 8); r.cylinder(1, 14f, 80f, 70f, 2f, 5f, 8);
        // sand/air tanks on the walkway
        r.sprite("paint_dark"); r.cylinder(2, -17f, 16f, 20f, 3f, 24f, 8);
    }

    /** the player's locomotive: crimson and cream, long hood with two fans, an open cab with a seat and desk to see out of */
    static void playerLoco(RenderCtx r, int dye, boolean headlightsOn, float wheelDeg, boolean night) {
        int hood = dye < 0 ? 0xFF8E1F2B : 0xFF000000 | net.minecraft.world.item.DyeColor.byId(dye).getTextureDiffuseColor();
        Mesh m = MeshDraw.pick("trains");
        if (m != null) {
            boolean far = MeshDraw.far(r, 40);
            gear(r, m, far, 103, true, wheelDeg);
            MeshDraw.part(r, m, far, "ploco_paint", hood, false);
            MeshDraw.part(r, m, far, "ploco_body");
            lights(r, m, far, "ploco", headlightsOn, night);
            return;
        }
        float L = 164f;
        bogie(r, -103f, wheelDeg, true); bogie(r, 103f, wheelDeg, true);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-24f, 13f, -L, 24f, 19f, L);
        r.sprite("steel_bare"); r.box(-18f, 3f, -48f, 18f, 13f, 48f);
        r.sprite("warning_stripes"); r.box(-26f, 19f, -L + 6, 26f, 20.5f, L - 6);
        // long hood: crimson with a cream band
        r.sprite("paint_white").tint(hood); r.box(-20f, 20.5f, -150f, 20f, 50f, 16f);
        r.box(-16f, 50f, -148f, 16f, 57f, 10f);
        r.tint(0xFFEFE3C0); r.box(-20.3f, 34f, -150.3f, 20.3f, 39f, 16f);
        r.noTint().sprite("vent_grille");
        for (float z = -134f; z < -10f; z += 36f) { r.box(-20.6f, 23f, z, -20f, 33f, z + 26f, 16); r.box(20f, 23f, z, 20.6f, 33f, z + 26f, 32); }
        for (float z = -124f; z <= -84f; z += 40f) { r.sprite("steel_bare"); r.cylinder(1, 0, 58f, z, 13f, 3f, 14); r.sprite("paint_dark"); r.cylinder(1, 0, 60f, z, 9f, 2f, 12); }
        r.sprite("steel_bare"); r.cylinder(1, 0, 62f, -40f, 4f, 11f, 8);
        // cab: waist-high walls, corner posts and a roof, open windows
        r.sprite("paint_white").tint(hood);
        r.box(-24f, 20.5f, 16f, -22f, 46f, 96f); r.box(22f, 20.5f, 16f, 24f, 46f, 96f);
        r.box(-22f, 20.5f, 94f, 22f, 46f, 96f); r.box(-22f, 20.5f, 16f, 22f, 58f, 18f);
        r.tint(0xFFEFE3C0);
        r.box(-24.3f, 34f, 16f, -24f, 39f, 96f); r.box(24f, 34f, 16f, 24.3f, 39f, 96f);
        for (int s = -1; s <= 1; s += 2) for (float z : new float[]{16f, 54f, 93f}) r.box(s * 23f - 1f, 46f, z, s * 23f + 1f, 72f, z + 3f);
        r.box(-1.2f, 46f, 93.5f, 1.2f, 72f, 95.5f);
        r.tint(0xFF2A2D33); r.box(-25f, 72f, 12f, 25f, 76f, 100f);
        r.tint(0xFFEFE3C0); r.box(-18f, 76f, 28f, 18f, 79f, 86f);
        // driver's seat and desk
        r.noTint().sprite("rubber_black"); r.box(4f, 20.5f, 58f, 16f, 34f, 70f); r.box(4f, 34f, 56f, 16f, 50f, 60f);
        r.sprite("paint_dark"); r.box(-16f, 20.5f, 82f, 18f, 40f, 93f);
        r.sprite("chrome"); r.box(8f, 40f, 84f, 10f, 45f, 86f); r.box(-4f, 40f, 84f, -2f, 44f, 86f);
        // short nose
        r.sprite("paint_white").tint(hood); r.box(-18f, 20.5f, 96f, 18f, 38f, 150f);
        r.tint(0xFFEFE3C0); r.box(-18.3f, 29f, 96f, 18.3f, 33f, 150.3f);
        r.glow(headlightsOn).sprite("paint_white").tint(headlightsOn ? 0xFFFFF4C0 : 0xFFB0B0B0);
        r.box(-5f, 33f, 150f, 5f, 37f, 152f); r.box(-15f, 22f, 150f, -10f, 27f, 152f); r.box(10f, 22f, 150f, 15f, 27f, 152f);
        r.glow(night).tint(0xFFD02020); r.box(-6f, 34f, -151f, 6f, 38f, -149.5f); r.glow(false).noTint();
        r.sprite("chrome");
        for (int s = -1; s <= 1; s += 2) {
            r.box(s * 25f - 0.5f, 31f, -148f, s * 25f + 0.5f, 32f, 14f);
            r.box(s * 25f - 0.5f, 31f, 98f, s * 25f + 0.5f, 32f, 148f);
            for (float z : new float[]{-148f, -96f, -44f, 12f, 98f, 147f}) r.box(s * 25f - 0.5f, 20.5f, z, s * 25f + 0.5f, 31f, z + 1.5f);
            ladder(r, s * 26f, 44f, 14f, 30f); ladder(r, s * 26f, -136f, 14f, 30f);
        }
        r.cylinder(1, 10f, 82f, 70f, 2f, 6f, 8); r.cylinder(1, 15f, 81f, 70f, 2f, 4f, 8);
    }

    // ------------------------------------------------------------------ boxcar (15.2 m)
    static void boxcar(RenderCtx r, boolean looted, float wheelDeg) {
        float L = 121.6f;
        bogie(r, -83f, wheelDeg, false); bogie(r, 83f, wheelDeg, false);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-17f, 12f, -L, 17f, 17f, L);
        r.sprite("paint_red"); r.tint(0xFFC09080);
        r.box(-20.5f, 17f, -L, 20.5f, 62f, L, 0b111111 ^ 0b000010);
        r.noTint();
        // vertical ribs
        r.sprite("paint_dark");
        for (float z = -L + 6; z < L; z += 12) { r.box(-20.9f, 17f, z, -20.5f, 62f, z + 1.4f, 16); r.box(20.5f, 17f, z, 20.9f, 62f, z + 1.4f, 32); }
        // roof (shallow arch)
        r.sprite("steel_bare"); r.box(-20f, 62f, -L - 1f, 20f, 63.5f, L + 1f); r.box(-15f, 63.5f, -L, 15f, 65f, L); r.box(-8f, 65f, -L, 8f, 66f, L);
        // sliding doors both sides: closed = door panel; looted = panel slid back, dark opening
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 20.9f;
            r.sprite("paint_dark"); r.box(s * 20.4f - (s > 0 ? 0 : 0.6f), 20f, -24f, s * 20.4f + (s > 0 ? 0.6f : 0), 59f, 24f, s > 0 ? 32 : 16);
            if (!looted) { r.sprite("paint_red").tint(0xFFE8B8A0); r.box(x - (s > 0 ? 0.2f : 1.2f), 21f, -22f, x + (s > 0 ? 1.2f : 0.2f), 58f, 22f); r.noTint();
                r.sprite("steel_bare"); r.box(x - 0.3f, 38f, 19f, x + 0.3f, 44f, 21f); r.box(x - 1f, 55f, -26f, x + 1f, 56.5f, 26f); }
            else { r.sprite("paint_red").tint(0xFFC09080); r.box(x - (s > 0 ? 0.2f : 2f), 21f, 22f, x + (s > 0 ? 2f : 0.2f), 58f, 62f); r.noTint(); r.sprite("steel_bare"); r.box(x - 1f, 55f, 22f, x + 1f, 56.5f, 64f); }
        }
        // end details: brake wheel + ladders
        r.sprite("paint_dark"); r.box(-1f, 62f, L - 6f, 1f, 76f, L - 5f); r.cylinder(1, 0, 76f, L - 5.5f, 5f, 1.5f, 10);
        ladder(r, 21f, L - 4f, 14f, 62f); ladder(r, -21f, -L + 4f, 14f, 62f);
        // stencil band
        r.sprite("paint_white"); r.box(-20.6f, 50f, -L + 10, -20.55f, 54f, -L + 40, 16); r.box(20.55f, 50f, L - 40, 20.6f, 54f, L - 10, 32);
    }

    // ------------------------------------------------------------------ tank car (14.6 m)
    static void tank(RenderCtx r, float wheelDeg) {
        float L = 116.8f;
        bogie(r, -78f, wheelDeg, false); bogie(r, 78f, wheelDeg, false);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-8f, 12f, -L, 8f, 18f, L);
        r.box(-21f, 17f, -86f, 21f, 21f, -70f); r.box(-21f, 17f, 70f, 21f, 21f, 86f);
        r.sprite("paint_dark");
        r.cylinder(2, 0, 44f, 0, 24.5f, L * 2 - 24f, 20);
        r.sprite("paint_light").tint(0xFFD0D0D0);
        r.cylinder(2, 0, 44f, 0, 25f, L * 2 - 40f, 20);
        r.noTint(); r.sprite("paint_yellow"); r.cylinder(2, 0, 44f, 0, 25.3f, 10f, 20);
        r.sprite("paint_dark"); r.cone(2, 0, 44f, L - 20f, 25f, 15f, 18f, 20); r.cone(2, 0, 44f, -L + 20f, 15f, 25f, 18f, 20);
        // dome + walkway + ladders
        r.sprite("steel_bare"); r.cylinder(1, 0, 70f, 0, 7f, 8f, 10); r.cylinder(1, 0, 74.5f, 0, 5f, 1f, 10);
        r.sprite("warning_stripes"); r.box(-5f, 69f, -L + 24, 5f, 70f, L - 24);
        r.sprite("steel_bare"); r.box(-5.5f, 70f, -L + 24, -4.5f, 76f, -L + 25); r.box(4.5f, 70f, -L + 24, 5.5f, 76f, -L + 25);
        r.box(-5.5f, 70f, L - 25, -4.5f, 76f, L - 24); r.box(4.5f, 70f, L - 25, 5.5f, 76f, L - 24);
        ladder(r, 25f, L - 30f, 18f, 60f); ladder(r, -25f, -L + 30f, 18f, 60f);
        // hazard diamond
        r.sprite("paint_red"); r.box(24.2f, 40f, -6f, 25.2f, 50f, 6f, 32);
    }

    // ------------------------------------------------------------------ flatcar with two containers (16.5 m)
    static void flat(RenderCtx r, float wheelDeg) {
        float L = 132f;
        bogie(r, -88f, wheelDeg, false); bogie(r, 88f, wheelDeg, false);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-19f, 13f, -L, 19f, 18f, L);
        r.sprite("steel_bare"); r.box(-20f, 18f, -L, 20f, 20f, L);
        r.sprite("paint_dark"); r.box(-21f, 12f, -50f, 21f, 14f, 50f);
        float[] zs = {-64f, 64f};
        String[] cols = {"paint_blue", "paint_olive"};
        for (int k = 0; k < 2; k++) {
            float z = zs[k];
            r.sprite(cols[k]); r.box(-20f, 20f, z - 49f, 20f, 61f, z + 49f);
            r.sprite("paint_dark");
            for (float zz = z - 46f; zz < z + 48f; zz += 6f) { r.box(-20.4f, 21f, zz, -20f, 60f, zz + 2f, 16); r.box(20f, 21f, zz, 20.4f, 60f, zz + 2f, 32); }
            r.sprite("steel_bare"); r.box(-20.5f, 20f, z - 49f, 20.5f, 22f, z - 47f); r.box(-20.5f, 20f, z + 47f, 20.5f, 22f, z + 49f);
            r.sprite("paint_white"); r.box(-20.5f, 48f, z - 20f, -20.4f, 56f, z + 20f, 16);
            r.sprite("steel_bare"); r.box(-1f, 22f, z + 48.5f, 1f, 59f, z + 50f); r.box(-1f, 22f, z - 50f, 1f, 59f, z - 48.5f);
        }
    }

    // ------------------------------------------------------------------ passenger coach (21 m)
    static void coach(RenderCtx r, float wheelDeg, boolean night) {
        float L = 168f;
        bogie(r, -118f, wheelDeg, false); bogie(r, 118f, wheelDeg, false);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-18f, 12f, -L, 18f, 18f, L);
        r.sprite("paint_white"); r.box(-21.5f, 18f, -L, 21.5f, 62f, L);
        r.sprite("paint_green"); r.box(-21.7f, 18f, -L, 21.7f, 26f, L, 0b110000 | 0b001100);
        r.sprite("paint_navy"); r.box(-21.7f, 54f, -L, 21.7f, 56f, L, 0b110000 | 0b001100);
        // roof
        r.sprite("paint_light"); r.box(-20f, 62f, -L, 20f, 64f, L); r.box(-14f, 64f, -L + 4, 14f, 66f, L - 4); r.box(-6f, 66f, -L + 8, 6f, 67f, L - 8);
        // window band with seats visible
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 21.9f; int face = s > 0 ? 32 : 16;
            for (float z = -L + 24; z < L - 20; z += 24f) {
                if (Math.abs(z) < 4) continue;
                r.sprite("glass"); r.box(x - 0.2f, 33f, z, x + 0.2f, 52f, z + 18f, face);
                r.sprite("paint_dark"); r.box(x - 0.3f, 31.5f, z - 1.2f, x + 0.3f, 33f, z + 19.2f, face);
            }
            // doors
            r.sprite("paint_green"); r.box(x - 0.1f, 20f, -6f, x + 0.5f, 56f, 6f, face);
            r.sprite("glass"); r.box(x + 0.2f, 34f, -4f, x + 0.6f, 52f, 4f, face);
        }
        // interior glow + seats
        r.sprite("paint_dark");
        for (float z = -L + 30; z < L - 24; z += 18f) { r.box(-17f, 24f, z, -9f, 36f, z + 5f); r.box(9f, 24f, z, 17f, 36f, z + 5f); }
        r.sprite("paint_light").glow(night); r.box(-6f, 58f, -L + 12, 6f, 59f, L - 12); r.glow(false);
        // end gangways
        r.sprite("rubber_black"); r.box(-14f, 22f, L, 14f, 56f, L + 6f); r.box(-14f, 22f, -L - 6f, 14f, 56f, -L);
    }

    // ------------------------------------------------------------------ guard van (11.5 m)
    static void van(RenderCtx r, float wheelDeg) {
        float L = 92f;
        bogie(r, -56f, wheelDeg, false); bogie(r, 56f, wheelDeg, false);
        couplers(r, L);
        r.sprite("paint_dark").noTint(); r.box(-17f, 12f, -L, 17f, 17f, L);
        r.sprite("paint_red"); r.tint(0xFFC09080); r.box(-20.5f, 17f, -L, 20.5f, 60f, L); r.noTint();
        r.sprite("paint_dark"); r.box(-21f, 60f, -L - 2, 21f, 63f, L + 2);
        r.sprite("glass"); r.box(-20.8f, 38f, -20f, 20.8f, 54f, 20f, 48);
        r.sprite("paint_dark"); r.box(-9f, 63f, -14f, 9f, 78f, 14f); r.sprite("glass"); r.box(-9.2f, 66f, -10f, 9.2f, 76f, 10f, 0b001100 | 0b110000);
    }

    /** the car from tools/mesh/trains.py; false: no mesh, draw the boxes */
    private static boolean mesh(String type, RenderCtx r, boolean looted, boolean headlights, float wheelDeg, boolean night) {
        Mesh m = MeshDraw.pick("trains");
        if (m == null) return false;
        boolean far = MeshDraw.far(r, 40);
        boolean powered = type.startsWith("LOCO");
        float bz = switch (type) { case "LOCO", "LOCOR" -> 103; case "TANK" -> 78; case "FLAT" -> 88; case "COACH" -> 118; case "VAN" -> 56; default -> 83; };
        gear(r, m, far, bz, powered, wheelDeg);
        switch (type) {
            case "LOCO", "LOCOR" -> { MeshDraw.part(r, m, far, "loco_body"); lights(r, m, far, "loco", headlights, night); }
            case "TANK" -> MeshDraw.part(r, m, far, "tanker");
            case "FLAT" -> MeshDraw.part(r, m, far, "flatcar");
            case "COACH" -> {
                MeshDraw.part(r, m, far, "coach");
                if (night) MeshDraw.part(r, m, far, "coach_lit", 0xFFFFE2A0, true); else MeshDraw.part(r, m, far, "coach_day");
            }
            case "VAN" -> { MeshDraw.part(r, m, far, "guard"); MeshDraw.part(r, m, far, "guard_tail", night ? 0xFFFF2A20 : 0xFF8A1712, night); }
            default -> { MeshDraw.part(r, m, far, "boxcar"); MeshDraw.moved(r, m, far, "boxcar_door", 0, 0, looted ? 44 : 0); }
        }
        return true;
    }

    /** two bogies with turning axles */
    private static void gear(RenderCtx r, Mesh m, boolean far, float bz, boolean powered, float wheelDeg) {
        for (int e = -1; e <= 1; e += 2) {
            r.push().translate(0, 0, bz * e);
            MeshDraw.part(r, m, far, "bogie");
            if (powered) MeshDraw.part(r, m, far, "motor");
            for (int ax = -1; ax <= 1; ax += 2) {
                r.push().translate(0, 7.4f, 26 * ax).rotate(0, wheelDeg, 0, 0, 0);
                MeshDraw.part(r, m, far, "axle");
                r.pop();
            }
            r.pop();
        }
    }

    private static void lights(RenderCtx r, Mesh m, boolean far, String n, boolean on, boolean night) {
        MeshDraw.part(r, m, far, n + "_head", on ? 0xFFFFF4C0 : 0xFFC8CCD0, on);
        MeshDraw.part(r, m, far, n + "_tail", night ? 0xFFFF2A20 : 0xFF8A1712, night);
    }

    static void showBox(RenderCtx r) { draw("BOX", r, false, false, false, 0, false); }
    static void showTank(RenderCtx r) { draw("TANK", r, false, false, false, 0, false); }
    static void showCoach(RenderCtx r) { draw("COACH", r, false, false, false, 0, false); }
    static void showLoco(RenderCtx r) { draw("LOCO", r, false, true, false, 0, false); }
    static void showFlat(RenderCtx r) { draw("FLAT", r, false, true, false, 0, false); }
    static void showVan(RenderCtx r) { draw("VAN", r, false, true, false, 0, false); }

    static void draw(String type, RenderCtx r, boolean looted, boolean headlights, boolean disabled, float wheelDeg, boolean night) {
        if (mesh(type, r, looted, headlights, wheelDeg, night)) return;
        switch (type) {
            case "LOCO", "LOCOR" -> loco(r, headlights, disabled, wheelDeg, night);
            case "BOX" -> boxcar(r, looted, wheelDeg);
            case "TANK" -> tank(r, wheelDeg);
            case "FLAT" -> flat(r, wheelDeg);
            case "COACH" -> coach(r, wheelDeg, night);
            case "VAN" -> van(r, wheelDeg);
            default -> boxcar(r, false, wheelDeg);
        }
    }
}
