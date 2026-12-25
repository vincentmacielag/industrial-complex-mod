/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.traffic;

/** Vehicle kinds of the NPC traffic (real sizes, 1 block = 1 m). Shared by server and client. */
public final class Kinds {
    private Kinds() {}
    public static final int SEDAN = 0, HATCH = 1, PICKUP = 2, BOX = 3, SEMI = 4, BUS = 5, MIL_TRUCK = 6, ESCORT = 7, COUNT = 8;
    public static final String[] ID = {"traffic_sedan", "traffic_hatchback", "traffic_pickup", "traffic_box_truck", "traffic_semi", "traffic_bus", "supply_truck", "escort_car"};
    public static final String[] NAME = {"Sedan", "Hatchback", "Pickup", "Box truck", "Semi truck", "City bus", "Supply truck", "Escort car"};
    //                                   sedan hatch pick  box   semi   bus   mil    escort
    public static final float[] LEN   = {4.7f, 4.0f, 5.4f, 8.0f, 16.5f, 12.0f, 8.0f, 6.0f};
    public static final float[] WID   = {1.85f, 1.78f, 2.0f, 2.5f, 2.55f, 2.55f, 2.5f, 2.7f};
    public static final float[] HGT   = {1.45f, 1.5f, 1.9f, 3.4f, 4.0f, 3.2f, 3.1f, 2.6f};
    public static final float[] HP    = {60, 55, 80, 120, 200, 160, 140, 260};
    public static final float[] SPEED = {12.5f, 12f, 11f, 10f, 9f, 9f, 9f, 9f};
    public static final float[] WHEEL = {0.34f, 0.33f, 0.40f, 0.52f, 0.52f, 0.52f, 0.55f, 0.50f};
    public static boolean military(int k) { return k >= MIL_TRUCK; }
    /** hit boxes: one per ~2.2 m of length (offsets in blocks along the vehicle, 0 = the entity itself) */
    public static float[] partOffsets(int k) {
        float half = LEN[k] / 2f;
        int m = (int) Math.ceil((half - 1.1f) / 2.2f);
        if (m <= 0) return new float[0];
        float[] o = new float[m * 2];
        for (int i = 0; i < m; i++) { o[i * 2] = 2.2f * (i + 1); o[i * 2 + 1] = -2.2f * (i + 1); }
        return o;
    }
    public static int pick(java.util.Random r, boolean highway) {
        int v = r.nextInt(100);
        if (highway) return v < 34 ? SEDAN : v < 50 ? HATCH : v < 64 ? PICKUP : v < 78 ? BOX : v < 92 ? SEMI : BUS;
        return v < 40 ? SEDAN : v < 68 ? HATCH : v < 82 ? PICKUP : v < 90 ? BOX : v < 93 ? SEMI : BUS;
    }
}
