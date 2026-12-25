/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.garrison;

import net.neoforged.neoforge.common.ModConfigSpec;

/** indcomplex-garrison.toml */
public final class GarrisonConfig {
    private GarrisonConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MIN_CAP, BLOCKS_PER_GUARD, MAX_CAP;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MIN_CAP = b.comment("Hired staff any deed owner may have.").defineInRange("minStaff", 4, 0, 200);
        BLOCKS_PER_GUARD = b.comment("One more person per this many square blocks of deed land.").defineInRange("blocksPerStaff", 512, 16, 100000);
        MAX_CAP = b.comment("Upper limit on hired staff per player.").defineInRange("maxStaff", Tier.MAX_STAFF, 0, 200);
        SPEC = b.build();
    }
}
