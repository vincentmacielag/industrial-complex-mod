/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.space.flight.Outcome;
import net.minecraft.nbt.CompoundTag;

import java.util.Random;

/**
 * What happens to a big flight, drawn once from the saved seed at launch. The odds are the Heron's numbers
 * ({@link Outcome.Odds}); only what can go wrong differs. Tag: {fail: "", "abort", "ascent" (broke up in the air),
 * "miss" (came down short) or "hard" (struck the arms: TowerDamage bends them), failAt,
 * out: engine number or -1, outAt}.
 */
public final class BigOutcome {
    private BigOutcome() {}

    /** The ascent: the engines can end it (pad abort or breakup), then the booster's catch can fail. */
    public static CompoundTag ascent(Outcome.Odds o, long seed) {
        Random r = new Random(seed);
        double engine = r.nextDouble(), where = r.nextDouble(), land = r.nextDouble(), one = r.nextDouble();
        boolean short_ = r.nextBoolean();
        int when = r.nextInt(BigPath.MECO - BigPath.MAX_Q - 60), spare = 13 + r.nextInt(20), at = r.nextInt(BigPath.MAX_Q - BigPath.LIFTOFF - 60);
        String fail = "";
        int failAt = 0, out = -1, outAt = 0;
        if (engine < o.engineFailure()) {
            if (where < 0.4) { fail = "abort"; failAt = BigPath.LIFTOFF / 2; }
            else { fail = "ascent"; failAt = BigPath.MAX_Q + when; }
        } else if (land >= o.landing()) {   // half come down short of the tower, half strike the arms and bend them
            if (short_) { fail = "miss"; failAt = BigPath.LAND; } else { fail = "hard"; failAt = BigPath.CATCH - BigPath.HARD_EARLY; }
        }
        if (one < 0.10) { out = spare; outAt = BigPath.LIFTOFF + 40 + at; }   // one of the 20 outer engines stops
        return tag(fail, failAt, out, outAt);
    }

    /** The ship coming home: it can break up in the entry, or miss the flip and the catch. */
    public static CompoundTag descent(Outcome.Odds o, long seed) {
        Random r = new Random(seed);
        double land = r.nextDouble(), how = r.nextDouble();
        int when = r.nextInt(500);
        boolean short_ = r.nextBoolean();
        if (land < o.landing()) return tag("", 0, -1, 0);
        if (how < 0.4) return tag("ascent", BigPath.ENTRY + 300 + when, -1, 0);
        return short_ ? tag("miss", BigPath.FLIP, -1, 0) : tag("hard", BigPath.R_CATCH - BigPath.HARD_EARLY, -1, 0);
    }

    private static CompoundTag tag(String fail, int failAt, int out, int outAt) {
        CompoundTag t = new CompoundTag();
        t.putString("fail", fail); t.putInt("failAt", failAt); t.putInt("out", out); t.putInt("outAt", outAt);
        return t;
    }
}
