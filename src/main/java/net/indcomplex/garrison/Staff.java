/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** A hired guard or ammo runner: what the roster, the app and the respawn tickets need. */
public interface Staff {
    UUID ownerId();
    String rosterName();
    /** "guard", "runner" or the id of a {@link net.indcomplex.milbase.CrewRole}. */
    String kind();
    CompoundTag profile();
    /** One line for the roster. */
    String line();
    int wage();
    void dismiss();
    default boolean idle() { return false; }
    /** sitesec: the spot that says which site this person belongs to; null while not on the owner's land. */
    net.minecraft.core.BlockPos anchor();
}
