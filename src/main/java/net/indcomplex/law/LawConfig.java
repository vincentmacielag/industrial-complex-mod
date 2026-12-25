/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-law.toml */
public final class LawConfig {
    private LawConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue POLICE;
    public static final ModConfigSpec.IntValue SENTENCE_SECONDS, BAIL_PER_STAR, FINE_PER_STAR, MAX_POLICE, SEARCH_SECONDS;
    private static final ModConfigSpec.IntValue DEFAULTS_VERSION;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("law");
        POLICE = b.comment("Police respond to 3+ wanted stars (cruisers, helicopter, roadblocks, arrests).").define("policeEnabled", true);
        SENTENCE_SECONDS = b.comment("Jail sentence at 3 stars, in real seconds (scales with stars: seconds x stars / 3, min 60).")
                .defineInRange("sentenceSeconds", 180, 20, 3600);
        BAIL_PER_STAR = b.comment("Bail = this x stars, paid at the cell intercom.").defineInRange("bailPerStar", 2000, 0, 1000000);
        FINE_PER_STAR = b.comment("Fine at the front desk to clear 1-2 wanted stars = this x stars.").defineInRange("finePerStar", 1500, 0, 1000000);
        MAX_POLICE = b.comment("Most police entities (cruisers, vans, helicopters, officers) alive in a world at once.").defineInRange("maxPolice", 48, 4, 200);
        SEARCH_SECONDS = b.comment("Seconds police keep searching after losing sight of you before they stand down (stars still fade on their own timer).")
                .defineInRange("searchSeconds", 40, 15, 600);
        DEFAULTS_VERSION = b.comment("Set by the mod. Old default amounts are replaced once; numbers you set yourself stay.")
                .defineInRange("defaultsVersion", 0, 0, 1000);
        b.pop();
        SPEC = b.build();
    }
    /** {bail, fine} after the move to the new defaults: only a value still at the old default changes, and only once. */
    public static int[] upgraded(int bail, int fine, int version) {
        return version >= 1 ? new int[]{bail, fine} : new int[]{bail == 500 ? 2000 : bail, fine == 400 ? 1500 : fine};
    }
    static void onLoad(net.neoforged.fml.event.config.ModConfigEvent.Loading e) {
        if (e.getConfig().getSpec() != SPEC || DEFAULTS_VERSION.get() >= 1) return;
        int[] v = upgraded(BAIL_PER_STAR.get(), FINE_PER_STAR.get(), DEFAULTS_VERSION.get());
        BAIL_PER_STAR.set(v[0]); FINE_PER_STAR.set(v[1]); DEFAULTS_VERSION.set(1);
        SPEC.save();
    }
    public static boolean police() { return !SPEC.isLoaded() || POLICE.get(); }
    public static int sentenceSecs(int stars) { return Math.max(60, (SPEC.isLoaded() ? SENTENCE_SECONDS.get() : 180) * Math.max(1, stars) / 3); }
    public static int bail(int stars) { return (SPEC.isLoaded() ? BAIL_PER_STAR.get() : 2000) * Math.max(1, stars); }
    public static int fine(int stars) { return (SPEC.isLoaded() ? FINE_PER_STAR.get() : 1500) * Math.max(1, stars); }
    public static int maxPolice() { return SPEC.isLoaded() ? MAX_POLICE.get() : 48; }
    public static int searchTicks() { return (SPEC.isLoaded() ? SEARCH_SECONDS.get() : 40) * 20; }
}
