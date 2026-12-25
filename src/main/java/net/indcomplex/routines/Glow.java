/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** The schedule: which lights are on at a given time of day. Per-block thresholds come from the position hash, so a street comes alive one lamp at a time. */
public final class Glow {
    private Glow() {}
    static int hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h ^= h >>> 13; h *= 0x5bd1e995; h ^= h >>> 15;
        return h & 0x7fffffff;
    }
    /** Street lamp: on at dusk (12300-13200), off after sunrise (6:00-6:40 plus a stagger). */
    public static boolean lampOn(long tod, BlockPos p) {
        int h = hash(p.getX(), 0, p.getZ());
        int on = 12200 + h % 1000, off = 150 + (h >> 10) % 600;
        return tod >= on || tod < off;
    }
    /** Window: some are on from dusk, ~35% go dark between 23:00 and 2:00 (sleepers) and light again before dawn. h groups 2x2x2 so one window stays together. */
    public static boolean windowOn(long tod, BlockPos p) {
        int h = hash(p.getX() >> 1, p.getY() >> 1, p.getZ() >> 1);
        int on = 11800 + h % 2200;
        int offDawn = ((h >> 8) % 700) - 500;                  // -500..199 relative to dawn
        boolean sleeper = ((h >> 16) % 100) < 35;
        int sleepAt = 17000 + (h >> 20) % 3000, wake = 22800 + (h >> 12) % 600;
        if (tod >= on) return !(sleeper && tod >= sleepAt && tod < wake) && tod < 24000 + Math.min(0, offDawn);
        return tod < Math.max(0, offDawn);
    }
    /** Window pass: ~55% of building glass becomes a lit window, in whole 2x2x2 groups. */
    public static boolean convertGlass(BlockPos p) { return hash((p.getX() >> 1) + 11, (p.getY() >> 1) + 5, (p.getZ() >> 1) + 3) % 100 < 55; }
    /** 0 day, 1 dusk window, 2 night, 3 dawn window: chunks are re-synced every pass during windows and once per steady stretch. */
    public static int epoch(Level l) {
        long t = Hours.tod(l), day = net.indcomplex.core.Days.of(l);
        int seg = (t >= 11800 && t < 14100) ? 1 : (t >= 14100 && t < 22800) ? 2 : (t >= 22800 || t < 700) ? 3 : 0;
        return (int) (day * 4 + seg);
    }
    public static boolean transition(int epoch) { int s = epoch & 3; return s == 1 || s == 3; }
}
