/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/** How a vehicle travels. */
public enum Mode {
    TRUCK, SEA, AIR;
    public String crewRole() { return this == TRUCK ? "driver" : this == SEA ? "captain" : "pilot"; }
}
