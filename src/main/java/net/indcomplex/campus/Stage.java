/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

public enum Stage {
    SURVEY("survey and clearing"), LEVEL("levelling"), ROADS("roads, parking and power yard"), FOUNDATIONS("foundations"), BUILDINGS("buildings"), FENCE("fence, gates, lights and signs");
    public final String label;
    Stage(String label) { this.label = label; }
}
