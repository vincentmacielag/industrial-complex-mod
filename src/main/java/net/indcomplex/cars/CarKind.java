/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cars;

import net.minecraft.world.phys.Vec3;

/** The civilian car kinds (real sizes in metres, 1 block = 1 m). Shared by server and client. All names and makers are invented. */
public enum CarKind {
    //        id          name         len   wid   hgt   hp   speed accel  turn seats slots price  bbW   bbH   cushion, wheelPx
    SEDAN    ("sedan",     "Sedan",     4.7f, 1.85f, 1.45f, 60, 0.70, 0.021, 4.4, 4, 18,  7500, 2.0f, 1.5f,  0.38f, 5.4f),
    HATCH    ("hatchback", "Hatchback", 4.0f, 1.78f, 1.50f, 55, 0.66, 0.022, 4.8, 4,  9,  2500, 1.95f, 1.55f, 0.40f, 5.3f),
    PICKUP   ("pickup",    "Pickup",    5.4f, 2.00f, 1.90f, 80, 0.62, 0.022, 4.2, 2, 18, 14000, 2.2f, 1.95f, 0.75f, 6.6f),
    VAN      ("van",       "Van",       5.3f, 2.00f, 2.20f, 90, 0.55, 0.017, 3.6, 4, 36, 18000, 2.2f, 2.25f, 0.85f, 6.0f),
    BOX      ("box_truck", "Box Truck", 8.0f, 2.50f, 3.40f, 120, 0.46, 0.013, 2.6, 2, 54, 26000, 2.7f, 3.4f,  1.50f, 8.3f),
    SPORTS   ("sports",    "Sports Car", 4.4f, 1.90f, 1.20f, 50, 1.00, 0.032, 5.4, 2,  9, 45000, 2.0f, 1.25f, 0.22f, 5.6f),
    POLICE   ("police",    "Police Car", 4.8f, 1.90f, 1.50f, 90, 0.85, 0.026, 5.0, 4,  9,     0, 2.0f, 1.55f, 0.38f, 5.4f);

    public final String id, label;
    public final float len, wid, hgt, bbW, bbH, cushion, wheelPx;
    public final float hp;
    public final double speed, accel, turn;
    public final int seats, slots, price;

    CarKind(String id, String label, float len, float wid, float hgt, float hp, double speed, double accel, double turn, int seats, int slots, int price, float bbW, float bbH, float cushion, float wheelPx) {
        this.id = id; this.label = label; this.len = len; this.wid = wid; this.hgt = hgt; this.hp = hp; this.speed = speed; this.accel = accel; this.turn = turn;
        this.seats = seats; this.slots = slots; this.price = price; this.bbW = bbW; this.bbH = bbH; this.cushion = cushion; this.wheelPx = wheelPx;
    }

    /** seat feet position in model space (x left+, y up, z forward+): cushion top minus 0.6875, see VehicleBase.seatLift */
    public Vec3 seat(int i) {
        double y = cushion - 0.6875;
        double fx = 0.39;                                   // driver on the left (x+), like the traffic models
        return switch (this) {
            case BOX -> i == 0 ? new Vec3(fx + 0.1, y, 3.4) : new Vec3(-fx - 0.1, y, 3.4);
            case VAN -> switch (i) { case 0 -> new Vec3(fx, y, 1.5); case 1 -> new Vec3(-fx, y, 1.5); case 2 -> new Vec3(fx, y, -0.2); default -> new Vec3(-fx, y, -0.2); };
            case PICKUP -> i == 0 ? new Vec3(fx + 0.02, y, -0.15) : new Vec3(-fx - 0.02, y, -0.15);
            case SPORTS -> i == 0 ? new Vec3(0.32, y, -0.25) : new Vec3(-0.32, y, -0.25);
            case HATCH -> switch (i) { case 0 -> new Vec3(fx, y, -0.15); case 1 -> new Vec3(-fx, y, -0.15); case 2 -> new Vec3(fx, y, -0.95); default -> new Vec3(-fx, y, -0.95); };
            default -> switch (i) { case 0 -> new Vec3(fx, y, -0.2); case 1 -> new Vec3(-fx, y, -0.2); case 2 -> new Vec3(fx, y, -1.0); default -> new Vec3(-fx, y, -1.0); };
        };
    }

    public static CarKind byId(String s) {
        if (s == null) return null;
        for (CarKind k : values()) if (k.id.equals(s) || k.name().equalsIgnoreCase(s)) return k;
        return switch (s) { case "truck", "box" -> BOX; case "sport", "sportscar" -> SPORTS; case "hatch" -> HATCH; case "pickup_truck" -> PICKUP; default -> null; };
    }

    // ------------------------------------------------------------------ paint
    public static final String[] COLOR_NAME = {"Ember Red", "Ocean Blue", "Forest Green", "Sun Yellow", "Pearl White", "Graphite", "Silver", "Burnt Orange"};
    public static final int[] COLOR = {0xFFB3242B, 0xFF2A5FA8, 0xFF2F6B3F, 0xFFE2B52C, 0xFFE9EAEC, 0xFF3A3D42, 0xFFA6ABB2, 0xFFD6702A};
    public static int paint(int index) { return COLOR[Math.floorMod(index, COLOR.length)]; }
    public static String paintName(int index) { return COLOR_NAME[Math.floorMod(index, COLOR_NAME.length)]; }
}
