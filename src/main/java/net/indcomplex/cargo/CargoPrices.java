/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/**
 * Every price, pay, wage and limit of the shipping company, in this one table. Money is in dollars.
 */
public final class CargoPrices {
    private CargoPrices() {}

    /**
     * loads = company freight loads, stacks = own goods, speed = blocks per second, pay per company load = payFixed + payKm x km,
     * wage = wageBase + wageMin x minutes (driver, captain or pilot), run = running cost per km, berth = port or stand fee per call,
     * buy = price at the desk (0 = not sold), fitOut = paid when an own one is handed in or taken from the dry dock, repair = per condition point,
     * capAdd = how much each one raises the hourly income limit of its owner.
     */
    public record Veh(int loads, int stacks, int speed, int payFixed, int payKm, int wageBase, int wageMin, int run, int berth,
                      long buy, long fitOut, int repair, long capAdd) {}

    public static final Veh BOX_TRUCK = new Veh(4, 36, 9, 170, 317, 60, 30, 120, 0, 0, 24_000, 60, 20_000);
    public static final Veh SEMI = new Veh(12, 108, 9, 180, 338, 200, 100, 370, 0, 250_000, 0, 200, 60_000);
    public static final Veh TURBOPROP = new Veh(20, 180, 40, 890, 186, 1_500, 750, 320, 3_000, 3_500_000, 1_200_000, 1_500, 470_000);
    public static final Veh JET = new Veh(36, 324, 60, 970, 135, 2_900, 1_450, 400, 5_000, 8_000_000, 3_200_000, 3_000, 890_000);
    public static final Veh COASTER = new Veh(24, 216, 12, 250, 173, 560, 280, 390, 1_500, 1_200_000, 600_000, 600, 180_000);
    public static final Veh FREIGHTER = new Veh(48, 432, 12, 470, 328, 2_200, 1_100, 1_500, 4_000, 5_500_000, 2_200_000, 2_500, 670_000);

    /** What one busy vehicle with a hired crew clears in a real hour (economy.md). Shown on the desk, not used to pay. */
    public static final long HOUR_BOX_TRUCK = 14_500, HOUR_SEMI = 46_000, HOUR_COASTER = 130_000, HOUR_TURBOPROP = 350_000,
            HOUR_FREIGHTER = 500_000, HOUR_JET = 662_000;
    /** About what the box truck item costs to buy, before the fit-out. Shown on the desk only. */
    public static final long BOX_TRUCK_ITEM_ABOUT = 26_000;

    /** Loader at the Loading Bay: per loading or unloading there. */
    public static final long LOADER_WAGE = 150;

    /** What the harbour master pays for a coaster built in the dry dock (a bought one only sells for SELL_PERCENT). */
    public static final long COASTER_PAYOUT = 250_000;

    /** Hired-crew profit per person per real hour with nothing owned; every vehicle adds its capAdd, up to CAP_MAX. */
    public static final long CAP_BASE = 30_000, CAP_MAX = 2_000_000;

    /** NPC carriers: fee = base + stacks x (perStack + perStackKm x km). The air firm costs more and is faster. */
    public static final long LINE_BASE = 800, LINE_STACK = 60, LINE_STACK_KM = 8;
    public static final long AIRFIRM_BASE = 2_000, AIRFIRM_STACK = 150, AIRFIRM_STACK_KM = 20;
    public static final int LINE_SPEED = 12, AIRFIRM_SPEED = 45;
    /** Share of an NPC carrier's fee that goes to the owner of an own port it calls at, in percent. */
    public static final int CALL_SHARE_PERCENT = 20;

    /** Own port: the Port Office block and the licence paid when it opens ($250,000 together), and what a shipping line pays per game day. */
    public static final long PORT_OFFICE = 2_500, PORT_LICENCE = 247_500, PORT_CALL_FEE = 10_000;
    /** No paid sea loads between an own port and another port closer than this (blocks by sea). */
    public static final int PORT_MIN_LANE = 1_500;
    /** Port pieces for building a harbour. */
    public static final long PORT_PIER = 150, PORT_SHED = 3_000, PORT_CRANE = 8_000;

    /** Buying a berth at a country port or a cargo stand at an airport. */
    public static final long PORT_BERTH = 150_000, AIR_STAND = 100_000;

    /** A vehicle without an item sells back for this percent of the money paid for it, less repairs. */
    public static final int SELL_PERCENT = 50;

    /** Block prices at the shop that sells them. */
    public static final long DISPATCH_DESK = 2_500, LOADING_BAY = 4_000;
}
