/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Property bought with a company account belongs to the whole company: every member may use what stands there. */
public final class CompanyLand {
    private CompanyLand() {}

    /** The company-owned claim over pos (overworld, server side), or null. */
    public static Claim at(Level lv, BlockPos pos) {
        if (!(lv instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD) return null;
        Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(pos.getX(), pos.getZ());
        return c != null && c.company() ? c : null;
    }
    /** pos is on company land and who belongs to it. */
    public static boolean member(Level lv, BlockPos pos, UUID who) {
        Claim c = at(lv, pos);
        return c != null && c.isMember(who);
    }
    /** A thing of thingOwner standing at pos is shared with who: company land and both belong to it. */
    public static boolean shared(Level lv, BlockPos pos, UUID thingOwner, UUID who) {
        Claim c = at(lv, pos);
        return c != null && c.isMember(thingOwner) && c.isMember(who);
    }
}
