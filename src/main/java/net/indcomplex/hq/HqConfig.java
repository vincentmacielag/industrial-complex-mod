/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class HqConfig {
    private HqConfig() {}
    public static final String OFF = "This is switched off on this server right now.";
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue LAND, BUILDERS, HEADQUARTERS, FOOTPRINT_POWER;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        LAND = b.comment("Buying land parcels from countries").define("landFromCountries", true);
        BUILDERS = b.comment("Builder crews that build whole sites").define("builderCrews", true);
        HEADQUARTERS = b.comment("The headquarters desk and its screens").define("headquarters", true);
        FOOTPRINT_POWER = b.comment("Bought parcels pay the town power fee for what is built on them, not for the whole area. Other claims are billed as before.").define("parcelPowerByBuiltFootprint", true);
        SPEC = b.build();
    }
    public static boolean land() { return !SPEC.isLoaded() || LAND.get(); }
    public static boolean builders() { return !SPEC.isLoaded() || BUILDERS.get(); }
    public static boolean headquarters() { return !SPEC.isLoaded() || HEADQUARTERS.get(); }
    public static boolean footprintPower() { return !SPEC.isLoaded() || FOOTPRINT_POWER.get(); }
}
