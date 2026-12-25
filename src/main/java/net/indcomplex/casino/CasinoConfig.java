/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-casino.toml */
public final class CasinoConfig {
    private CasinoConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.IntValue DAILY_LOSS;
    public static final ModConfigSpec.DoubleValue HOUSE_EDGE;
    public static final ModConfigSpec.IntValue VIP_WAGER;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("casino");
        ENABLED = b.comment("false = every game and the cashier are closed (the building still generates).").define("casinoEnabled", true);
        DAILY_LOSS = b.comment("Max net chips a player may lose per in-game day before the casino stops taking bets. 0 = no limit.")
                .defineInRange("dailyLossLimit", 0, 0, 100_000_000);
        HOUSE_EDGE = b.comment("Target house edge for slots, draw poker and roulette payouts (0.03 .. 0.08). Blackjack/craps use their own rules.")
                .defineInRange("houseEdge", 0.04, 0.03, 0.08);
        VIP_WAGER = b.comment("Total chips wagered before the VIP gate opens.").defineInRange("vipWager", 10000, 0, 1_000_000_000);
        b.pop();
        SPEC = b.build();
    }
    public static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    public static long dailyLoss() { return SPEC.isLoaded() ? DAILY_LOSS.get() : 0; }
    public static double edge() { return SPEC.isLoaded() ? HOUSE_EDGE.get() : 0.04; }
    public static long vipWager() { return SPEC.isLoaded() ? VIP_WAGER.get() : 10000; }
}
