/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

public enum Tab {
    ATTENTION("Needs attention"), COMPANIES("Companies"), MONEY("Money"), ORDERS("Orders"), PRODUCTION("Production"),
    ROBOTS("Robots and workers"), POWER("Power"), LAND("Land and building sites"), CARGO("Cargo and hauling"), PHARMA("Pharma"), LAUNCHES("Launches"),
    GROUP("Parent company"),
    DAMAGE("War damage");
    public final String label;
    Tab(String label) { this.label = label; }
}
