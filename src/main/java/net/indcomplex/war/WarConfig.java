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
    public static final ModConfigSpec.BooleanValue RAIDS, WARS, BASE_DAMAGE;
    public static final ModConfigSpec.IntValue DIFFICULTY, CHANCE_PERCENT, HOLD_SECONDS, WAVE_MINUTES, MAX_INFANTRY, REPAIR_PER_BLOCK, COOLDOWN_DAYS;
    public static final ModConfigSpec.IntValue BASE_REPAIR_PERCENT, BASE_STRIKE_CAP, BASE_DAILY_CAP;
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
        COUNTRY = b.comment("Countries can turn on a player who arms their enemies: warning, ultimatum, strikes, war. Off = they never attack anybody.").define("countryAttacks", true);
        COUNTRY_DAMAGE = b.comment("What a lost strike by a country breaks (machines out of order until repaired, walls). Off = nothing breaks.").define("countryDamage", true);
        MIN_ASSETS = b.comment("A country only attacks a player who owns at least this much (dollars: money, companies, land, machines, vehicles, ships).").defineInRange("countryMinAssets", 5_000_000L, 0L, Long.MAX_VALUE);
        MIN_DEFENCE = b.comment("... and only a site with at least this many points of working guns and guards.").defineInRange("countryMinDefence", 8, 1, 1000);
        ATTACK_GAP = b.comment("Minutes of play between two attacks on the same player.").defineInRange("countryAttackGapMinutes", 60, 10, 1440);
        MAX_UNITS = b.comment("Soldiers, vehicles, ships and aircraft all attacks on the server may have at the same time.").defineInRange("countryMaxUnits", 24, 4, 80);
        WAR_SHIPS = b.comment("Own warships a player needs for a full war with a country.").defineInRange("countryWarShips", 2, 0, 50);
        WAR_PLANES = b.comment("Own combat aircraft a player needs for a full war with a country.").defineInRange("countryWarAircraft", 2, 0, 50);
        // 043 milbases: combat base damage & cheap one-button repair
        BASE_DAMAGE = b.comment("Combat explosions on owned claims track damaged building blocks & knock out machines/chests for cheap one-button repair (no item drops or destruction).").define("baseDamageEnabled", true);
        BASE_REPAIR_PERCENT = b.comment("Base combat damage repair rate in percent of new block price (cheap, default 15%).").defineInRange("baseRepairPercent", 15, 0, 100);
        BASE_STRIKE_CAP = b.comment("Maximum repair cost in dollars added by a single strike.").defineInRange("baseStrikeRepairCap", 5000, 0, 100000);
        BASE_DAILY_CAP = b.comment("Maximum combat repair cost in dollars per owner per game day.").defineInRange("baseDailyRepairCap", 10000, 0, 500000);
        b.pop();
        SPEC = b.build();
    }
    public static final ModConfigSpec.BooleanValue COUNTRY, COUNTRY_DAMAGE;
    public static final ModConfigSpec.LongValue MIN_ASSETS;
    public static final ModConfigSpec.IntValue MIN_DEFENCE, ATTACK_GAP, MAX_UNITS, WAR_SHIPS, WAR_PLANES;
    /** A check replaces a setting here for its own run; never saved. */
    static final java.util.Map<String, Long> TEST = new java.util.HashMap<>();
    private static long v(String k, ModConfigSpec.ConfigValue<? extends Number> c, long def) { Long t = TEST.get(k); return t != null ? t : SPEC.isLoaded() ? c.get().longValue() : def; }
    public static boolean countryAttacks() { return TEST.containsKey("attacks") ? TEST.get("attacks") != 0 : !SPEC.isLoaded() || COUNTRY.get(); }
    public static boolean countryDamage() { return TEST.containsKey("damage") ? TEST.get("damage") != 0 : !SPEC.isLoaded() || COUNTRY_DAMAGE.get(); }
    public static long minAssets() { return v("assets", MIN_ASSETS, 5_000_000L); }
    public static int minDefence() { return (int) v("defence", MIN_DEFENCE, 8); }
    public static int attackGapMinutes() { return (int) v("gap", ATTACK_GAP, 60); }
    public static int maxUnits() { return (int) v("units", MAX_UNITS, 24); }
    public static int warShips() { return (int) v("ships", WAR_SHIPS, 2); }
    public static int warPlanes() { return (int) v("planes", WAR_PLANES, 2); }
    public static final ModConfigSpec.IntValue REPAIR_PERCENT, THREAT_STRENGTH, THREAT_WARNING;
    public static int repairPercent() { return SPEC.isLoaded() ? REPAIR_PERCENT.get() : 40; }
    public static int threatStrength() { return SPEC.isLoaded() ? THREAT_STRENGTH.get() : 2; }
    public static int threatWarningSeconds() { return (SPEC.isLoaded() ? THREAT_WARNING.get() : 10) * 60; }
    public static boolean raids() { return SPEC.isLoaded() ? RAIDS.get() : true; }
    public static boolean wars() { return SPEC.isLoaded() ? WARS.get() : true; }
    public static int difficulty() { return SPEC.isLoaded() ? DIFFICULTY.get() : 2; }
    public static int holdTicks() { return (SPEC.isLoaded() ? HOLD_SECONDS.get() : 45) * 20; }
    public static int waveTicks() { return (SPEC.isLoaded() ? WAVE_MINUTES.get() : 6) * 1200; }
    public static boolean baseDamage() { return SPEC.isLoaded() ? BASE_DAMAGE.get() : true; }
    public static int baseRepairPercent() { return SPEC.isLoaded() ? BASE_REPAIR_PERCENT.get() : 15; }
    public static long baseStrikeCap() { return SPEC.isLoaded() ? BASE_STRIKE_CAP.get() : 5000L; }
    public static long baseDailyCap() { return SPEC.isLoaded() ? BASE_DAILY_CAP.get() : 10000L; }
}
