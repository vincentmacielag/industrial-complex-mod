/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import java.util.List;

/** Every number of the launch sites in one place. */
public final class SiteNumbers {
    private SiteNumbers() {}
    /** Landing pad: horizontal distance from the mount. */
    public static final int PAD_MIN = 24, PAD_MAX = 200;
    /** Console, dish and tanks count this close to the mount. */
    public static final int RANGE = 48;
    public static final int MOUNT_MAX_Y = 200;
    /** The landing pad block is a slab this high. */
    public static final double PAD_TOP = 2 / 16.0;

    /** Height above the pad block's floor where a rocket stands: the slab, or the ground around a pad dug in flush. */
    public static double padTop(net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pad) {
        return level.getBlockState(pad.east()).isSolidRender(level, pad.east())
                && level.getBlockState(pad.west()).isSolidRender(level, pad.west()) ? 1 : PAD_TOP;
    }
    /** How far from the mount its screen still works. */
    public static final int USE_REACH = 64;
    /** Engine test site: distance between the two deflectors, tank distance from the spot between them. */
    public static final int TEST_MIN = 4, TEST_MAX = 16, TEST_TANK = 32;
    /** A static fire stand this close to an own flame deflector may stand on a plain deed. */
    public static final int STAND_EXCEPTION = 16;
    /** Parts Atlas Aerospace sells into a rocket's record (never as items). */
    public static final List<String> ATLAS = List.of("indcomplex:rocket_engine", "indcomplex:fuel_tank", "indcomplex:payload_fairing",
            "indcomplex:recon_satellite", "indcomplex:comms_satellite", "indcomplex:gps_satellite");
}
