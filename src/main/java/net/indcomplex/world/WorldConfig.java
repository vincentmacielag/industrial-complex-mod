/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WorldConfig {
    private WorldConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue PROTECT_SPAWN_TOWN, NPC_INVULNERABLE, BUILD_TOWN, STRUCTURES_NPCS, CUSTOM_BUILDING_BLOCKS;
    public static final ModConfigSpec.IntValue MACHINIST_WAGE, LOADER_WAGE, HAULER_WAGE, SALES_WAGE, GUARD_WAGE, SALES_CUT, MAX_DEED_CHUNKS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        PROTECT_SPAWN_TOWN = b.comment("Explosions cannot break blocks inside the spawn town").define("protectSpawnTown", true);
        NPC_INVULNERABLE = b.comment("Company NPCs and hired machinists cannot be hurt").define("npcInvulnerable", true);
        BUILD_TOWN = b.comment("Build the Industrial Exchange town (and a nearby steel mill + scrapyard) at world spawn on first start").define("buildSpawnTown", true);
        STRUCTURES_NPCS = b.comment("Spawn NPCs inside generated industrial structures").define("structureNpcs", true);
        CUSTOM_BUILDING_BLOCKS = b.comment("Towns, cities and the spawn area are built with the mod's own building blocks (asphalt, painted walls, clean brick...) instead of plain vanilla blocks. Only affects newly built places.").define("customBuildingBlocks", true);
        MACHINIST_WAGE = b.comment("Wage per Minecraft day for a hired machinist").defineInRange("machinistWage", 90, 0, 100000);
        LOADER_WAGE = b.comment("Wage per day, hired loader").defineInRange("loaderWage", 55, 0, 100000);
        HAULER_WAGE = b.comment("Wage per day, hired hauler").defineInRange("haulerWage", 65, 0, 100000);
        SALES_WAGE = b.comment("Wage per day, hired salesperson").defineInRange("salespersonWage", 80, 0, 100000);
        GUARD_WAGE = b.comment("Wage per day, hired guard (when the security module does not provide one)").defineInRange("guardWage", 100, 0, 100000);
        SALES_CUT = b.comment("Percent a salesperson keeps from each sale").defineInRange("salespersonCutPercent", 10, 0, 100);
        MAX_DEED_CHUNKS = b.comment("Wilderness chunks one player may claim with land deeds").defineInRange("maxDeedChunks", 48, 1, 1024);
        SPEC = b.build();
    }
}
