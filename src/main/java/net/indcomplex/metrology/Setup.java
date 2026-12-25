/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metrology;

import net.minecraft.core.BlockPos;

/** One indicating job: offsets in hundredths of a mm. Lathe: 4-jaw, x = jaws 1-3, y = jaws 2-4. Mill: x = how far the vise's right end is out. */
public final class Setup {
    final BlockPos pos;
    final String job;
    final boolean lathe;
    int x, y;

    Setup(BlockPos pos, String job, boolean lathe, long seed) {
        this.pos = pos; this.job = job; this.lathe = lathe;
        var r = new java.util.Random(seed);
        int lo = lathe ? 5 : 8, hi = lathe ? 15 : 20;
        x = (r.nextBoolean() ? 1 : -1) * (lo + r.nextInt(hi - lo + 1));
        y = lathe ? (r.nextBoolean() ? 1 : -1) * (lo + r.nextInt(hi - lo + 1)) : 0;
    }

    /** Lathe: jaw 1..4 tightened by 1 or 5 hundredths. Mill: jaw 1 taps the right end away, 3 toward. */
    void adjust(int jaw, int step) {
        int s = step >= 5 ? 5 : 1;
        if (jaw == 1) x -= s; else if (jaw == 3) x += s; else if (lathe && jaw == 2) y -= s; else if (lathe && jaw == 4) y += s;
        x = Math.max(-50, Math.min(50, x));
        y = Math.max(-50, Math.min(50, y));
    }

    /** Lathe: total indicator reading (twice the offset) 0.02 or less on both pairs. Mill: end within 0.02. */
    boolean within() { return lathe ? Math.abs(2 * x) <= 2 && Math.abs(2 * y) <= 2 : Math.abs(x) <= 2; }
}
