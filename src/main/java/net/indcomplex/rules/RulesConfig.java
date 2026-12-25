/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-rules.toml */
public final class RulesConfig {
    private RulesConfig() {}
    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue REBUILD_MIN, PROTECT_SECS, DEATH_STANDING, DEALER_MIN, WAIT_MIN;
    static final ModConfigSpec.BooleanValue REBUILD;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("rules");
        REBUILD = b.comment("Put back blocks of public buildings (banks, casinos, capitals, towns, spawn town) that were blown up or broken.")
                .define("rebuild", true);
        REBUILD_MIN = b.comment("Minutes of play time until broken public buildings start to repair themselves (and dead casino dealers return).")
                .defineInRange("rebuildMinutes", 10, 1, 1440);
        PROTECT_SECS = b.comment("Seconds of protection from guards, police and soldiers after you respawn (ends when you attack).")
                .defineInRange("respawnProtectionSeconds", 15, 0, 120);
        DEATH_STANDING = b.comment("Standing lost with a nation when you die to its people or on its land (once per death). 0 = off.")
                .defineInRange("deathStandingLoss", 8, 0, 50);
        DEALER_MIN = b.comment("Minutes until a killed casino dealer is replaced.")
                .defineInRange("dealerRespawnMinutes", 10, 1, 1440);
        WAIT_MIN = b.comment("Minutes of game time before killed guards, soldiers, police and robbed tills are replaced (default 10; lower only for tests).")
                .defineInRange("respawnWaitMinutes", 10, 1, 1440);
        b.pop();
        SPEC = b.build();
    }
    static long respawnWaitTicks() { return (SPEC.isLoaded() ? WAIT_MIN.get() : 10) * 1200L; }
    public static int rebuildTicks() { return (SPEC.isLoaded() ? REBUILD_MIN.get() : 10) * 1200; }
    static int dealerTicks() { return (SPEC.isLoaded() ? DEALER_MIN.get() : 10) * 1200; }
    static int protectTicks() { return (SPEC.isLoaded() ? PROTECT_SECS.get() : 15) * 20; }
    public static int deathLoss() { return SPEC.isLoaded() ? DEATH_STANDING.get() : 8; }
    static boolean rebuild() { return !SPEC.isLoaded() || REBUILD.get(); }
}
