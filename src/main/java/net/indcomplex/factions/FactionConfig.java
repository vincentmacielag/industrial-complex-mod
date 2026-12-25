/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class FactionConfig {
    private FactionConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue FACTIONS_HOSTILE, WARS_ENABLED, BUILD_NATIONS, SOLDIERS_SPAWN;
    public static final ModConfigSpec.IntValue HOSTILE_BELOW, CAPITAL_DISTANCE, SOLDIER_DAMAGE_X10, MAX_WARSHIPS, BATTLE_MINUTES, BATTERY_RANGE, TERRITORY_CAPITAL, TERRITORY_OUTPOST, WAR_MIN_DAYS, WAR_MAX_DAYS, SAFE_RADIUS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        FACTIONS_HOSTILE = b.comment("Soldiers shoot you on sight inside their territory when your standing is below hostileBelow.").define("factionsHostile", true);
        HOSTILE_BELOW = b.comment("Standing below this value = on-sight hostility.").defineInRange("hostileBelow", -40, -100, 100);
        WARS_ENABLED = b.comment("World events: two nations go to war for a few days (war contracts, border skirmishes).").define("warsEnabled", true);
        WAR_MIN_DAYS = b.defineInRange("warMinDays", 3, 1, 30);
        WAR_MAX_DAYS = b.defineInRange("warMaxDays", 6, 1, 60);
        BUILD_NATIONS = b.comment("Build the four capitals + outposts on first server start (needs the right biome nearby; falls back to a fixed spot).").define("buildNations", true);
        CAPITAL_DISTANCE = b.comment("Distance of each capital from the spawn town, in blocks.").defineInRange("capitalDistance", 1600, 600, 20000);
        SOLDIERS_SPAWN = b.comment("Patrols and war skirmish squads spawn.").define("soldiersSpawn", true);
        SOLDIER_DAMAGE_X10 = b.comment("Rifle damage per hit in tenths of a heart-point (30 = 3.0).").defineInRange("soldierDamageX10", 30, 5, 200);
        TERRITORY_CAPITAL = b.defineInRange("territoryCapitalRadius", 300, 60, 2000);
        TERRITORY_OUTPOST = b.defineInRange("territoryOutpostRadius", 90, 20, 600);
        SAFE_RADIUS = b.comment("No hostility or soldiers within this many blocks of the spawn town.").defineInRange("safeRadius", 300, 0, 2000);
        MAX_WARSHIPS = b.comment("Max warships alive from naval battles.").defineInRange("maxWarships", 12, 0, 60);
        BATTLE_MINUTES = b.comment("Minutes between naval engagements during a coastal war.").defineInRange("navalBattleMinutes", 10, 1, 120);
        BATTERY_RANGE = b.comment("Shore battery range in blocks.").defineInRange("batteryRange", 64, 16, 200);
        SPEC = b.build();
    }
}
