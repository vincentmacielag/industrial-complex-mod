/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

public enum StaffRole {
    MANAGER("Manager", 600, "exec"),
    DRIVER("Driver", 600, "salesperson"),
    COURIER("Courier", 350, "steelworker"),
    TECHNICIAN("Data Center Technician", 350, "electronics_rep"),
    LAUNCH_DIRECTOR("Launch Director", 600, "launch_director"),
    FLIGHT_CONTROLLER("Flight Controller", 600, "exec"),
    PAD_CREW("Pad Crew", 350, "smelter_worker"),
    // 040 parity2: below - power stations
    POWER_OPERATOR("Power Station Operator", 450, "electronics_rep"),
    FUEL_BUYER("Fuel Buyer", 350, "exec");

    public final String title, skin;
    public final int wage;
    StaffRole(String title, int wage, String skin) { this.title = title; this.wage = wage; this.skin = skin; }
}
