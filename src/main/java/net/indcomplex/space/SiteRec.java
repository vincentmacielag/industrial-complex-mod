/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** One placed facility piece (overworld). piece = block path, e.g. "launch_mount". owner = OwnerKey of the land, refreshed now and then. */
public record SiteRec(BlockPos pos, String piece, Direction facing, String owner) {
    public SiteRec withOwner(String o) { return new SiteRec(pos, piece, facing, o); }
}
