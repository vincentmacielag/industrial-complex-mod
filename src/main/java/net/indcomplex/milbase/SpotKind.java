/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

/** What a designated spot takes. Saved by name. */
public enum SpotKind {
    /** a guard stands here */
    GUARD("Guard post"),
    /** a mounted gun or rocket launcher stands here; a guard can be its gunner */
    MOUNT("Weapon mount"),
    /** a sentry turret stands here */
    SENTRY("Sentry spot"),
    /** a crew seat inside a control center (from the stations) */
    SEAT("Crew seat");
    public final String label;
    SpotKind(String label) { this.label = label; }
}
