/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

/**
 * The one table of hauling numbers (pay, deposit, limits, capacities) and the pay rules. No Minecraft imports, so it can
 * be checked alone.
 */
public final class HaulPay {
    private HaulPay() {}

    public static final int GENERAL = 0, HEAVY = 1, FRAGILE = 2, RUSH = 3;

    // ---- pay
    public static final int BASE_PAY = 300, FAR_FROM = 3000, MAX_TONNES_PAID = 8;
    public static final double PER_BLOCK = 0.6, PER_BLOCK_TONNE = 0.25, FAR_RATE = 0.35;
    public static final double SHIPPING_BONUS = 1.1, DEPOSIT = 0.15, LOST_PAY = 0.75, AIRLIFT_PAY = 0.5;
    public static final double MAX_DAMAGE = 0.5, JOLT_DAMAGE = 0.05;
    // ---- time: seconds = blocks x road factor / speed x slack + spare; a rush load gets less
    public static final double ROAD = 1.3, SPEED = 7.0, SLACK = 2, SPARE_SECONDS = 180, RUSH_TIME = 0.6;
    // ---- harbor freight: cargo not given back on a cancel costs this many times its list price (buyers pay up to 1.12 x)
    public static final double HARBOR_MISSING = 1.25;
    // ---- limits
    /** online ticks per new offer; offers on a board (more for a shipping company) */
    public static final int REFILL_TICKS = 6 * 60 * 20, BOARD = 8, BOARD_SHIPPING = 12;
    /** ticks for loading or unloading; blocks in one second that count as a teleport */
    public static final int LOAD_TICKS = 200, JUMP = 120;
    /** radius of a yard, shortest trip, "close by" for offers */
    public static final int ZONE = 16, MIN_DISTANCE = 300, NEAR = 1500;
    /** tonnes each vehicle carries */
    public static final int PICKUP_T = 1, VAN_T = 2, BOX_T = 6;
    private static final double[] CLASS_PAY = {1.0, 1.1, 1.2, 1.25};
    private static final String[] CLASS_NAME = {"general", "heavy", "fragile", "rush"};

    public static String className(int cls) { return CLASS_NAME[Math.floorMod(cls, 4)]; }
    public static double classPay(int cls) { return CLASS_PAY[Math.floorMod(cls, 4)]; }

    /** to the nearest $10, halves to even */
    public static long round10(double v) { return (long) Math.rint(v / 10.0) * 10L; }

    /** distance that counts: beyond FAR_FROM blocks only a part of each block */
    public static double effective(int d) { return Math.min(d, FAR_FROM) + FAR_RATE * Math.max(0, d - FAR_FROM); }

    /** the list pay of a load, before lateness and damage */
    public static long list(int d, int tonnes, int cls) {
        return round10((BASE_PAY + effective(d) * (PER_BLOCK + PER_BLOCK_TONNE * Math.min(tonnes, MAX_TONNES_PAID))) * classPay(cls));
    }
    /** shipping companies get 10% more */
    public static long shipping(long list) { return round10(list * SHIPPING_BONUS); }

    public static long deposit(long pay) { return round10(pay * DEPOSIT); }

    /** ticks allowed for the full pay */
    public static long deadline(int d, int cls) {
        double secs = d * ROAD / SPEED * SLACK + SPARE_SECONDS;
        if (cls == RUSH) secs *= RUSH_TIME;
        return Math.round(secs * 20);
    }
    /** 1.0 in time, down to 0.5 at twice the time; 0 after that (the load fails) */
    public static double timeFactor(long ticks, long deadline) {
        if (ticks <= deadline) return 1.0;
        if (ticks > deadline * 2) return 0;
        return 1.0 - 0.5 * (ticks - deadline) / (double) deadline;
    }
    /** what arrives: damage 0..0.5, lost = the vehicle was lost on the way once, airlifted = it hung under a helicopter */
    public static long payout(long agreed, long ticks, long deadline, double damage, boolean lost, boolean airlifted) {
        double f = timeFactor(ticks, deadline) * (1.0 - Math.max(0, Math.min(MAX_DAMAGE, damage)));
        if (lost) f *= LOST_PAY;
        if (airlifted) f *= AIRLIFT_PAY;
        return round10(agreed * f);
    }
}
