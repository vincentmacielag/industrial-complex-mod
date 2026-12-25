/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WarConfig {
    private WarConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue RAIDS, WARS;
    public static final ModConfigSpec.IntValue DIFFICULTY, CHANCE_PERCENT, HOLD_SECONDS, WAVE_MINUTES, MAX_INFANTRY, REPAIR_PER_BLOCK, COOLDOWN_DAYS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("war");
        RAIDS = b.comment("Crime factions and aggressive nations can raid a player's own deed territory (only while that player is online).").define("raidsEnabled", true);
        WARS = b.comment("Agreed wars (declare / accept in the War Room) with staged waves.").define("warsEnabled", true);
        DIFFICULTY = b.comment("1 easy, 2 normal, 3 hard: wave size and raid chance.").defineInRange("difficulty", 2, 1, 3);
        CHANCE_PERCENT = b.comment("Base chance per game day, per eligible source, before difficulty.").defineInRange("raidChancePercent", 30, 0, 100);
        COOLDOWN_DAYS = b.comment("Game days before the same source can raid the same player again.").defineInRange("cooldownDays", 2, 0, 30);
        HOLD_SECONDS = b.comment("Seconds the raiders must hold the objective to win.").defineInRange("holdSeconds", 45, 10, 300);
        WAVE_MINUTES = b.comment("Time limit of one wave in minutes.").defineInRange("waveMinutes", 6, 1, 30);
        MAX_INFANTRY = b.comment("Cap on infantry in one wave.").defineInRange("maxInfantry", 14, 2, 40);
        REPAIR_PER_BLOCK = b.comment("Dollars per fortification block to put back after a lost raid (free if you won).").defineInRange("repairPerBlock", 25, 0, 1000);
        REPAIR_PERCENT = b.comment("War damage after a lost fight: price to rebuild a block, in percent of a new one.").defineInRange("repairPercent", 40, 0, 100);
        THREAT_STRENGTH = b.comment("Attacks on factories and other sites: 0 off, 1 light, 2 normal, 3 hard.").defineInRange("threatStrength", 2, 0, 3);
        THREAT_WARNING = b.comment("Minutes of warning before such an attack.").defineInRange("threatWarningMinutes", 10, 1, 60);
        b.pop();
        SPEC = b.build();
    }
    public static final ModConfigSpec.IntValue REPAIR_PERCENT, THREAT_STRENGTH, THREAT_WARNING;
    public static int repairPercent() { return SPEC.isLoaded() ? REPAIR_PERCENT.get() : 40; }
    public static int threatStrength() { return SPEC.isLoaded() ? THREAT_STRENGTH.get() : 2; }
    public static int threatWarningSeconds() { return (SPEC.isLoaded() ? THREAT_WARNING.get() : 10) * 60; }
    public static boolean raids() { return SPEC.isLoaded() ? RAIDS.get() : true; }
    public static boolean wars() { return SPEC.isLoaded() ? WARS.get() : true; }
    public static int difficulty() { return SPEC.isLoaded() ? DIFFICULTY.get() : 2; }
    public static int holdTicks() { return (SPEC.isLoaded() ? HOLD_SECONDS.get() : 45) * 20; }
    public static int waveTicks() { return (SPEC.isLoaded() ? WAVE_MINUTES.get() : 6) * 1200; }
}
