/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.garrison;

/** Guard tiers and every price of the garrison. One place, so the app, the firm and the guard agree. */
public enum Tier {
    //      title      hp  dmg   spread rate  hire   wage/day
    ROOKIE("Rookie",   30, 0.80f, 1.40, 1.15f, 1500, 150),
    TRAINED("Trained", 40, 1.00f, 1.00, 1.00f, 3500, 300),
    ELITE("Elite",     60, 1.30f, 0.65, 0.85f, 8000, 600);

    public final String title; public final int hp, hire, wage; public final float dmg, rate; public final double spread;
    Tier(String title, int hp, float dmg, double spread, float rate, int hire, int wage) {
        this.title = title; this.hp = hp; this.dmg = dmg; this.spread = spread; this.rate = rate; this.hire = hire; this.wage = wage;
    }
    public static Tier of(int i) { return values()[Math.max(0, Math.min(values().length - 1, i))]; }

    // ---- gear (paid upgrades)
    public static final String[] ARMOR_NAME = {"No armor", "Ballistic", "Tactical", "EOD"};
    public static final int[] ARMOR_PRICE = {0, 1500, 4000, 9000};          // price to reach this level from the one below
    public static final String[] WEAPON_NAME = {"SMG", "Assault rifle", "LMG"};
    public static final String[] WEAPON_ITEM = {"smg", "assault_rifle", "light_machine_gun"};
    public static final int[] WEAPON_PRICE = {0, 2500, 6000};
    public static final float[] WEAPON_DMG = {0.80f, 1.15f, 1.00f};
    public static final float[] WEAPON_RATE = {0.85f, 1.10f, 0.45f};         // shot delay multiplier (LMG fires long bursts)
    public static final int NVG_PRICE = 3000, MEDKIT_PRICE = 600, MAX_MEDKITS = 3;
    public static final int RUNNER_HIRE = 2000, RUNNER_WAGE = 200;
    public static final double RESPAWN_FEE = 0.30;                           // share of the hire price
    public static final int RESPAWN_TICKS = 5 * 60 * 20;
    public static final int MAX_STAFF = 24;

    /** Weapon the tier starts with (SMG for everyone, elite hires start with the rifle). */
    public int startWeapon() { return this == ELITE ? 1 : 0; }
}
