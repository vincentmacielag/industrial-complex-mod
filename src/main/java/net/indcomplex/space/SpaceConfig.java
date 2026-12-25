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

/** config/indcomplex-space.toml. enabled=false: no new flights or deliveries; records stay and running flights finish. */
public final class SpaceConfig {
    private SpaceConfig() {}
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.DoubleValue ATLAS_MARKUP;
    private static final ModConfigSpec.IntValue HOUR_CAP, OFFERS_PER_DAY, FEE_WEATHER, FEE_NETWORK, FEE_NAVIGATION, FEE_OBSERVATION, FEE_SCIENCE;
    private static final ModConfigSpec.IntValue ASSEMBLY_BOOSTER, ASSEMBLY_SHIP;
    private static final ModConfigSpec.BooleanValue NPC_LAUNCHES, NPC_CHAT;
    private static final ModConfigSpec.IntValue NPC_MIN, NPC_MAX;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("space");
        ENABLED = b.comment("Rockets and launch sites. false = no new flights; everything you own stays.").define("enabled", true);
        ATLAS_MARKUP = b.comment("Price of 'Order from Atlas Aerospace' = base price x this.").defineInRange("atlasMarkup", 1.6, 1.0, 10.0);
        HOUR_CAP = b.comment("Most satellite pay per real hour per player, his companies together. The rest is paid in later hours.").defineInRange("hourCap", 3_000_000, 1_000, 10_000_000);
        OFFERS_PER_DAY = b.defineInRange("offersPerDay", 3, 1, 12);
        FEE_WEATHER = b.defineInRange("feeWeather", 180_000, 0, 10_000_000);
        FEE_NETWORK = b.defineInRange("feeNetwork", 220_000, 0, 10_000_000);
        FEE_NAVIGATION = b.defineInRange("feeNavigation", 220_000, 0, 10_000_000);
        FEE_OBSERVATION = b.defineInRange("feeObservation", 280_000, 0, 10_000_000);
        FEE_SCIENCE = b.defineInRange("feeScience", 200_000, 0, 10_000_000);
        ASSEMBLY_BOOSTER = b.comment("Paid when the Anvil booster's build is started on the mount, on top of its parts.").defineInRange("assemblyBooster", 1_400_000, 0, 10_000_000);
        ASSEMBLY_SHIP = b.comment("Paid when the Argosy ship's build is started on the mount, on top of its parts.").defineInRange("assemblyShip", 500_000, 0, 10_000_000);
        NPC_LAUNCHES = b.comment("NPC companies launch rockets from their own sites while somebody is near.").define("npcLaunches", true);
        NPC_CHAT = b.comment("A chat line to players near, two minutes before a company launch.").define("npcLaunchChat", true);
        NPC_MIN = b.comment("Minutes between two launches of one company site, at least and at most.").defineInRange("npcLaunchMinMinutes", 20, 5, 600);
        NPC_MAX = b.defineInRange("npcLaunchMaxMinutes", 30, 5, 600);
        b.pop();
        SPEC = b.build();
    }
    public static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    public static boolean npcLaunches() { return !SPEC.isLoaded() || NPC_LAUNCHES.get(); }
    public static boolean npcLaunchChat() { return !SPEC.isLoaded() || NPC_CHAT.get(); }
    public static int npcLaunchMin() { return SPEC.isLoaded() ? NPC_MIN.get() : 20; }
    public static int npcLaunchMax() { return SPEC.isLoaded() ? NPC_MAX.get() : 30; }
    public static double atlasMarkup() { return SPEC.isLoaded() ? ATLAS_MARKUP.get() : 1.6; }
    public static long hourCap() { return SPEC.isLoaded() ? HOUR_CAP.get() : 3_000_000; }
    public static long assemblyBooster() { return SPEC.isLoaded() ? ASSEMBLY_BOOSTER.get() : 1_400_000; }
    public static long assemblyShip() { return SPEC.isLoaded() ? ASSEMBLY_SHIP.get() : 500_000; }
    public static int offersPerDay() { return SPEC.isLoaded() ? OFFERS_PER_DAY.get() : 3; }
    /** kind: weather, network, navigation, observation, science. */
    public static long fee(String kind) {
        boolean l = SPEC.isLoaded();
        return switch (kind) {
            case "weather" -> l ? FEE_WEATHER.get() : 180_000;
            case "network" -> l ? FEE_NETWORK.get() : 220_000;
            case "navigation" -> l ? FEE_NAVIGATION.get() : 220_000;
            case "observation" -> l ? FEE_OBSERVATION.get() : 280_000;
            case "science" -> l ? FEE_SCIENCE.get() : 200_000;
            default -> 0;
        };
    }
}
