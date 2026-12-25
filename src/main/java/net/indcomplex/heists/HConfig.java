/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-heists.toml */
public final class HConfig {
    private HConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SITES, RESPAWN;
    public static final ModConfigSpec.IntValue GUARD_RESPAWN_MIN, SAFE_RADIUS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("heists");
        SITES = b.comment("Build the banks (every capital + branch banks) and the Valemont / Red Mesa casinos when settlements are built.")
                .define("buildSites", true);
        RESPAWN = b.comment("Replace dead NPC-site guards (banks, casinos, ports, bases...) after a while.")
                .define("guardRespawn", true);
        GUARD_RESPAWN_MIN = b.comment("Minutes of play time until a dead site guard is replaced (never sooner than the player leaves).")
                .defineInRange("guardRespawnMinutes", 10, 1, 1440);
        SAFE_RADIUS = b.comment("A guard is not replaced while a wanted player is within this many blocks of its post.")
                .defineInRange("respawnSafeRadius", 64, 8, 256);
        b.pop();
        SPEC = b.build();
    }
    public static boolean sites() { return !SPEC.isLoaded() || SITES.get(); }
    public static boolean respawn() { return !SPEC.isLoaded() || RESPAWN.get(); }
    public static long respawnTicks() { return (SPEC.isLoaded() ? GUARD_RESPAWN_MIN.get() : 10) * 1200L; }
    public static int safeRadius() { return SPEC.isLoaded() ? SAFE_RADIUS.get() : 64; }
}
