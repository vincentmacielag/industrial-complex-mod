/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/** config/indcomplex-space.toml. enabled=false: no new flights or deliveries; records stay and running flights finish. */
public final class SpaceConfig {
    private SpaceConfig() {}
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.DoubleValue ATLAS_MARKUP;
    private static final ModConfigSpec.IntValue HOUR_CAP, OFFERS_PER_DAY, PAY_VERSION;
    public static final int HOUR_CAP_DEFAULT = 10_000_000;
    /** Job kind to its default fee. Every one is a line "fee..." in the file. */
    private static final Map<String, Integer> FEE = new LinkedHashMap<>();
    private static final Map<String, ModConfigSpec.IntValue> FEES = new LinkedHashMap<>();
    /** A default that went up. A file that still holds the old one is raised once; any other number is an admin's and stays. */
    record Raise(String key, int was, int now) {}
    static final List<Raise> RAISES = List.of(new Raise("hourCap", 3_000_000, HOUR_CAP_DEFAULT));
    private static final int PAY_VERSION_NOW = 1;
    private static final ModConfigSpec.IntValue ASSEMBLY_BOOSTER, ASSEMBLY_SHIP;
    private static final ModConfigSpec.BooleanValue NPC_LAUNCHES, NPC_CHAT;
    private static final ModConfigSpec.IntValue NPC_MIN, NPC_MAX;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("space");
        ENABLED = b.comment("Rockets and launch sites. false = no new flights; everything you own stays.").define("enabled", true);
        ATLAS_MARKUP = b.comment("Price of 'Order from Atlas Aerospace' = base price x this.").defineInRange("atlasMarkup", 1.6, 1.0, 10.0);
        HOUR_CAP = b.comment("Most space pay per real hour per player, his companies together. The rest is paid in later hours.").defineInRange("hourCap", 10_000_000, 1_000, 100_000_000);
        OFFERS_PER_DAY = b.defineInRange("offersPerDay", 3, 1, 12);
        fee("weather", 180_000, b.defineInRange("feeWeather", 180_000, 0, 10_000_000));
        fee("network", 220_000, b.defineInRange("feeNetwork", 220_000, 0, 10_000_000));
        fee("navigation", 220_000, b.defineInRange("feeNavigation", 220_000, 0, 10_000_000));
        fee("observation", 280_000, b.defineInRange("feeObservation", 280_000, 0, 10_000_000));
        fee("science", 200_000, b.defineInRange("feeScience", 200_000, 0, 10_000_000));
        b.comment("Crew and Moon jobs of the Heron and the Moon ships.");
        fee("crew_orbit", 600_000, b.defineInRange("feeCrewOrbit", 600_000, 0, 10_000_000));
        fee("crew_moon", 2_500_000, b.defineInRange("feeCrewMoon", 2_500_000, 0, 10_000_000));
        fee("moon_cargo", 900_000, b.defineInRange("feeMoonCargo", 900_000, 0, 10_000_000));
        b.comment("Jobs of the big rocket (Anvil and Argosy).");
        fee("heavy", 2_500_000, b.defineInRange("feeHeavy", 2_500_000, 0, 10_000_000));
        fee("argosy_orbit", 3_000_000, b.defineInRange("feeArgosyOrbit", 3_000_000, 0, 10_000_000));
        fee("argosy_moon", 6_000_000, b.defineInRange("feeArgosyMoon", 6_000_000, 0, 10_000_000));
        PAY_VERSION = b.comment("Set by the mod. Old default amounts are raised once; numbers you set yourself stay.").defineInRange("payVersion", 0, 0, 1000);
        ASSEMBLY_BOOSTER = b.comment("Paid when the Anvil booster's build is started on the mount, on top of its parts.").defineInRange("assemblyBooster", 1_400_000, 0, 10_000_000);
        ASSEMBLY_SHIP = b.comment("Paid when the Argosy ship's build is started on the mount, on top of its parts.").defineInRange("assemblyShip", 500_000, 0, 10_000_000);
        NPC_LAUNCHES = b.comment("NPC companies launch rockets from their own sites while somebody is near.").define("npcLaunches", true);
        NPC_CHAT = b.comment("A chat line to players near, two minutes before a company launch.").define("npcLaunchChat", true);
        NPC_MIN = b.comment("Minutes between two launches of one company site, at least and at most.").defineInRange("npcLaunchMinMinutes", 20, 5, 600);
        NPC_MAX = b.defineInRange("npcLaunchMaxMinutes", 30, 5, 600);
        b.pop();
        SPEC = b.build();
    }
    private static void fee(String kind, int normal, ModConfigSpec.IntValue value) {
        FEE.put(kind, normal);
        FEES.put(kind, value);
    }
    /** Raises old defaults once. True = something was written, so the file has to be saved. */
    static boolean raise(ToIntFunction<String> get, BiConsumer<String, Integer> set) {
        if (get.applyAsInt("payVersion") >= PAY_VERSION_NOW) return false;
        for (Raise r : RAISES) if (get.applyAsInt(r.key) == r.was) set.accept(r.key, r.now);
        set.accept("payVersion", PAY_VERSION_NOW);
        return true;
    }
    static void onLoad(net.neoforged.fml.event.config.ModConfigEvent.Loading e) {
        if (e.getConfig().getSpec() != SPEC) return;
        Map<String, ModConfigSpec.IntValue> at = Map.of("hourCap", HOUR_CAP, "payVersion", PAY_VERSION);
        if (raise(k -> at.get(k).get(), (k, v) -> at.get(k).set(v))) SPEC.save();
    }
    /** For the self-check: this text as the file on disk, read and raised the way the game does it. Returns {hour cap, version}. */
    public static int[] checkFile(String toml) {
        var c = new com.electronwill.nightconfig.toml.TomlParser().parse(toml);
        SPEC.correct(c);
        raise(k -> c.<Number>get("space." + k).intValue(), (k, v) -> c.set("space." + k, v));
        String again = new com.electronwill.nightconfig.toml.TomlWriter().writeToString(c);
        var d = new com.electronwill.nightconfig.toml.TomlParser().parse(again);
        raise(k -> d.<Number>get("space." + k).intValue(), (k, v) -> d.set("space." + k, v));      // the next start
        return new int[] {d.<Number>get("space.hourCap").intValue(), d.<Number>get("space.payVersion").intValue()};
    }
    public static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    public static boolean npcLaunches() { return !SPEC.isLoaded() || NPC_LAUNCHES.get(); }
    public static boolean npcLaunchChat() { return !SPEC.isLoaded() || NPC_CHAT.get(); }
    public static int npcLaunchMin() { return SPEC.isLoaded() ? NPC_MIN.get() : 20; }
    public static int npcLaunchMax() { return SPEC.isLoaded() ? NPC_MAX.get() : 30; }
    public static double atlasMarkup() { return SPEC.isLoaded() ? ATLAS_MARKUP.get() : 1.6; }
    public static long hourCap() { return SPEC.isLoaded() ? HOUR_CAP.get() : HOUR_CAP_DEFAULT; }
    public static long assemblyBooster() { return SPEC.isLoaded() ? ASSEMBLY_BOOSTER.get() : 1_400_000; }
    public static long assemblyShip() { return SPEC.isLoaded() ? ASSEMBLY_SHIP.get() : 500_000; }
    public static int offersPerDay() { return SPEC.isLoaded() ? OFFERS_PER_DAY.get() : 3; }
    /** The fee of a government job of this kind (moon2/Kinds, Big.HEAVY, or a satellite: weather, network, navigation, observation, science). */
    public static long fee(String kind) {
        var v = FEES.get(kind);
        return v == null ? 0 : SPEC.isLoaded() ? v.get() : FEE.get(kind);
    }
}
