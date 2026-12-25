/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.compound;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** SHARED API: a device a hired NPC can crew (manned guns, consoles). Do NOT edit in your copy. */
public interface Mannable {
    boolean wantsCrew();
    @Nullable Mob crew();
    /** The garrison calls this when a guard takes or leaves the post (null = leave). */
    void setCrew(@Nullable Mob m);
    /** Where the crew stands or sits. */
    Vec3 crewSpot();
}
