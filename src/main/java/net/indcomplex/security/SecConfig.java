/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-security.toml */
public final class SecConfig {
    private SecConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue HEISTS;
    public static final ModConfigSpec.ConfigValue<String> DIFFICULTY;
    public static final ModConfigSpec.IntValue WANTED_MINUTES, DRILL_SECONDS, CRATE_RESTOCK_MIN, VAULT_RESTOCK_DAYS, CUT_SECONDS, VAULT_RESTOCK_MINS, CRATE_RESTOCK_MINS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("security");
        HEISTS = b.comment("Allow the optional heists (bank vault, secured crates). false = vault door works like a normal door and crates/shelves stay empty.")
                .define("heistsEnabled", true);
        DIFFICULTY = b.comment("easy | normal | hard: guard accuracy, damage and reinforcements.")
                .define("guardDifficulty", "normal");
        WANTED_MINUTES = b.comment("Minutes out of guard sight before one wanted star fades.")
                .defineInRange("wantedMinutes", 3, 1, 60);
        DRILL_SECONDS = b.comment("How long the thermal drill needs to crack the vault door.")
                .defineInRange("drillSeconds", 90, 10, 1200);
        CUT_SECONDS = b.comment("How long bolt cutters need on a secured crate.")
                .defineInRange("boltCutSeconds", 5, 1, 60);
        CRATE_RESTOCK_MIN = b.comment("Real minutes until an opened secured crate locks and restocks.")
                .defineInRange("crateRestockMinutes", 60, 1, 1440);
        VAULT_RESTOCK_DAYS = b.comment("In-game days until the vault door re-locks and shelves restock.")
                .defineInRange("vaultRestockDays", 10, 1, 100);
        VAULT_RESTOCK_MINS = b.comment("Real minutes until emptied vault shelves / plaque racks restock and an opened vault door re-locks (world clock; replaces vaultRestockDays).")
                .defineInRange("vaultRestockMinutes", 30, 1, 1440);
        CRATE_RESTOCK_MINS = b.comment("Real minutes until an opened secured crate re-locks and restocks (world clock; replaces crateRestockMinutes).")
                .defineInRange("crateRestockMins", 30, 1, 1440);
        b.pop();
        SPEC = b.build();
    }
    public static boolean heists() { return SPEC.isLoaded() ? HEISTS.get() : true; }
    public static int wantedMinutes() { return SPEC.isLoaded() ? WANTED_MINUTES.get() : 3; }
    public static int drillTicks() { return (SPEC.isLoaded() ? DRILL_SECONDS.get() : 90) * 20; }
    public static int cutTicks() { return (SPEC.isLoaded() ? CUT_SECONDS.get() : 5) * 20; }
    public static int vaultMinutes() { return SPEC.isLoaded() ? VAULT_RESTOCK_MINS.get() : 30; }
    public static int crateMinutes() { return SPEC.isLoaded() ? CRATE_RESTOCK_MINS.get() : 30; }
    public static int crateRestock() { return (SPEC.isLoaded() ? CRATE_RESTOCK_MIN.get() : 60) * 1200; }
    public static long vaultRestock() { return (SPEC.isLoaded() ? VAULT_RESTOCK_DAYS.get() : 10) * 24000L; }
    /** 0 easy, 1 normal, 2 hard */
    public static int difficulty() {
        String s = SPEC.isLoaded() ? DIFFICULTY.get() : "normal";
        return s.equalsIgnoreCase("easy") ? 0 : s.equalsIgnoreCase("hard") ? 2 : 1;
    }
}
