/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import net.minecraft.util.StringRepresentable;

/** 043: how a gun turret stands. SMALL = one block (every other sentry, and a 50 mm without room), RAISED = a full 50 mm on a one block post, FULL = the full turret. */
public enum GunFit implements StringRepresentable {
    SMALL("small"), FULL("full"), RAISED("raised");
    private final String id;
    GunFit(String id) { this.id = id; }
    @Override public String getSerializedName() { return id; }
}
