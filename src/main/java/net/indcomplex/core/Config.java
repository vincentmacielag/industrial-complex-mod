/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-wide gameplay knobs (config/indcomplex-common.toml). */
public final class Config {
    private Config() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue MACHINE_SPEED;
    public static final ModConfigSpec.DoubleValue INSERT_WEAR_CHANCE;
    public static final ModConfigSpec.BooleanValue CLEAN_OLD_BUILDINGS;
    public static final ModConfigSpec.BooleanValue DIG_OLD_STREETS;
    public static final ModConfigSpec.IntValue WIN_WAIT_MINUTES;
    public static final ModConfigSpec.BooleanValue OFFLINE_WORK;
    public static final ModConfigSpec.IntValue OFFLINE_CHUNKS_PLAYER, OFFLINE_CHUNKS_SERVER;
    private static final ModConfigSpec.LongValue OFFLINE_LIMIT;
    private static final ModConfigSpec.DoubleValue OFFLINE_RATE, OFFLINE_RATE_AFTER;
    public static final ModConfigSpec.IntValue KEEP_OUT;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("machines");
        MACHINE_SPEED = b.comment("Multiplies every machine's cutting speed. 2.0 = parts take half as long.")
                .defineInRange("machineSpeed", 1.0, 0.1, 20.0);
        INSERT_WEAR_CHANCE = b.comment("Chance per cycle that a cutting insert loses 1 durability (coolant halves it). 0 = inserts never wear.")
                .defineInRange("insertWearChance", 1.0, 0.0, 1.0);
        b.pop();
        b.push("property");
        CLEAN_OLD_BUILDINGS = b.comment("Clean up old town buildings at the next start: leftovers, rock, dirt and bare trunks inside unsold lots, and trees there even where a player has been.")
                .define("cleanOldBuildings", true);
        DIG_OLD_STREETS = b.comment("Dig out the buried streets and lawns of standing towns once. A chunk with anything a player may have built is left alone.")
                .define("digOldStreets", false);
        b.pop();
        b.push("orders");
        WIN_WAIT_MINUTES = b.comment("Real minutes a ship or aircraft order place stays empty after a player wins one. 0 = refill at once.")
                .defineInRange("winWaitMinutes", 120, 0, 10080);
        b.pop();
        b.push("offline");
        OFFLINE_WORK = b.comment("Businesses with a hired Manager go on working at a lower speed (offline.rate) while their owner is away. false = everything stops as before.")
                .define("offlineWork", true);
        OFFLINE_CHUNKS_PLAYER = b.comment("Chunks of a player's own land that may be kept loaded for his machines while his manager works (where his robots work: up to siteChunksPerOwner, if that is more). 0 = none.")
                .defineInRange("chunksPerPlayer", 9, 0, 64);
        OFFLINE_CHUNKS_SERVER = b.comment("The same, over all players together.")
                .defineInRange("chunksServer", 36, 0, 256);
        OFFLINE_LIMIT = b.comment("Money (net) earned while the owner is away in 24 real hours, per person with all companies he owns, after which away work goes on at offline.rateAfter. 0 = never. (With lane offrate off: a hard limit.)")
                .defineInRange("dailyLimit", 1_000_000L, 0L, Long.MAX_VALUE);
        OFFLINE_RATE = b.comment("Share of the online speed at which away work runs, up to offline.dailyLimit.")
                .defineInRange("rate", 0.5, 0.0, 1.0);
        OFFLINE_RATE_AFTER = b.comment("The same, after offline.dailyLimit was earned in the last 24 real hours.")
                .defineInRange("rateAfter", 0.2, 0.0, 1.0);
        SITE_CHUNKS_OWNER = b.comment("Chunks kept running for one owner's open orders while he or a partner is online somewhere else. 0 = none.")
                .defineInRange("siteChunksPerOwner", 25, 0, 100);
        SITE_CHUNKS_SERVER = b.comment("The same, over all owners together.")
                .defineInRange("siteChunksServer", 100, 0, 400);
        b.pop();
        b.push("features");
        KEEP_OUT = b.comment("No criminal place within this many blocks of land a player owns or of oil, mine and big plots for sale; standing ones leave. 0 = off.")
                .defineInRange("keepOutRadius", 200, 0, 1000);
        LANES_OFF = b.comment("Features switched off on this server, for example ships, power, chips, command, data, robots, freight, karts, buildings, cargo, haul, company, pharma, space, hq, siteworks, roadsteps, offline, offrate (off = the old hard offline limit). Items and buildings stay; nothing of it runs. A change takes effect after a restart.")
                .defineListAllowEmpty("lanesOff", java.util.List.of(), () -> "", o -> o instanceof String);
        b.pop();
        SPEC = b.build();
    }
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> LANES_OFF;
    public static java.util.List<? extends String> lanesOff() { return SPEC.isLoaded() ? LANES_OFF.get() : java.util.List.of(); }
    public static double machineSpeed() { return SPEC.isLoaded() ? MACHINE_SPEED.get() : 1.0; }
    public static boolean cleanOldBuildings() { return SPEC.isLoaded() && CLEAN_OLD_BUILDINGS.get(); }
    public static boolean digOldStreets() { return SPEC.isLoaded() && DIG_OLD_STREETS.get(); }
    public static long winWaitMs() { return (SPEC.isLoaded() ? WIN_WAIT_MINUTES.get() : 120) * 60_000L; }
    public static boolean offlineWork() { return !SPEC.isLoaded() || OFFLINE_WORK.get(); }
    public static long offlineDailyLimit() { return SPEC.isLoaded() ? OFFLINE_LIMIT.get() : 1_000_000L; }
    public static double offlineRate() { return SPEC.isLoaded() ? OFFLINE_RATE.get() : 0.5; }
    public static double offlineRateAfter() { return SPEC.isLoaded() ? OFFLINE_RATE_AFTER.get() : 0.2; }
    public static int offlineChunksPerPlayer() { return SPEC.isLoaded() ? OFFLINE_CHUNKS_PLAYER.get() : 9; }
    private static final ModConfigSpec.IntValue SITE_CHUNKS_OWNER, SITE_CHUNKS_SERVER;
    public static int siteChunksPerOwner() { return SPEC.isLoaded() ? SITE_CHUNKS_OWNER.get() : 25; }
    public static int siteChunksServer() { return SPEC.isLoaded() ? SITE_CHUNKS_SERVER.get() : 100; }
    public static int offlineChunksServer() { return SPEC.isLoaded() ? OFFLINE_CHUNKS_SERVER.get() : 36; }
    public static double insertWear() { return SPEC.isLoaded() ? INSERT_WEAR_CHANCE.get() : 1.0; }
}
