/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-crime.toml */
public final class CrimeConfig {
    private CrimeConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue EVENTS, CAMPS;
    public static final ModConfigSpec.IntValue MIN_MINUTES, MAX_MINUTES, CLEANUP_MINUTES, RESTOCK_MINUTES, GUARD_RESPAWN_MINUTES;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("crime");
        EVENTS = b.comment("Random crime events (insurgent raids, checkpoints, syndicate robberies, smuggling drops) near players.").define("eventsEnabled", true);
        MIN_MINUTES = b.comment("Shortest wait between two crime events, in real minutes of play.").defineInRange("minMinutesBetweenEvents", 20, 1, 600);
        MAX_MINUTES = b.comment("Longest wait between two crime events, in real minutes of play.").defineInRange("maxMinutesBetweenEvents", 40, 1, 600);
        CLEANUP_MINUTES = b.comment("An event cleans itself up after this many minutes.").defineInRange("eventCleanupMinutes", 6, 1, 60);
        CAMPS = b.comment("Build insurgent camps in desert areas of ordinary worlds (the nations map places its own).").define("campsEnabled", true);
        RESTOCK_MINUTES = b.comment("Minutes until a smashed jewelry case is restocked.").defineInRange("caseRestockMinutes", 12, 1, 240);
        GUARD_RESPAWN_MINUTES = b.comment("Minutes until a dead insurgent camp guard is replaced.").defineInRange("campGuardRespawnMinutes", 12, 1, 240);
        b.pop();
        SPEC = b.build();
    }
    public static boolean events() { return !SPEC.isLoaded() || EVENTS.get(); }
    public static boolean camps() { return !SPEC.isLoaded() || CAMPS.get(); }
    public static int minMin() { return SPEC.isLoaded() ? MIN_MINUTES.get() : 20; }
    public static int maxMin() { return SPEC.isLoaded() ? Math.max(MAX_MINUTES.get(), MIN_MINUTES.get()) : 40; }
    /** test only (/crime fast N): all timers shortened to N minutes; 0 = off */
    public static int fast = 0;
    private static int cap(int ticks) { return fast > 0 ? Math.min(ticks, fast * 1200) : ticks; }
    public static int cleanupTicks() { return cap((SPEC.isLoaded() ? CLEANUP_MINUTES.get() : 6) * 1200); }
    public static int restockTicks() { return cap((SPEC.isLoaded() ? RESTOCK_MINUTES.get() : 12) * 1200); }
    public static int guardRespawnTicks() { return cap((SPEC.isLoaded() ? GUARD_RESPAWN_MINUTES.get() : 12) * 1200); }
}
