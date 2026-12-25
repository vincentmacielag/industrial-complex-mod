/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech;

public final class TechNumbers {
    private TechNumbers() {}

    // machines: dealer prices
    public static final int COMPUTER_LINE_PRICE = 180_000, BURN_IN_RACK_PRICE = 140_000;

    // seconds per cycle
    public static final int CPU_S = 30, RAM_S = 20, GPU_S = 60, LAPTOP_S = 90, GAMING_S = 100, WORKSTATION_S = 180, LOADED_RACK_S = 240;
    public static final int COLD_PLATE_S = 16, WATER_BLOCK_S = 18, RADIATOR_S = 20, RAILS_S = 8, CDU_S = 90;

    // what a buyer pays, as a share of the list price
    public static final double PRODUCT_BUY = 0.88, BIG_BUY = 0.9, METAL_BUY = 0.88;

    // data center liquid cooling (FACTORY reads these): with coolant units on the property a room cooler moves more heat
    public static final double CDU_COOLER_KW = 18;   // instead of 10, for up to CDU_SERVES coolers per coolant unit
    public static final int CDU_SERVES = 4;
}
