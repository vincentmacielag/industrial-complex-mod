/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

public final class Money {
    private Money() {}
    public static String fmt(long v) { return (v < 0 ? "-$" : "$") + String.format("%,d", Math.abs(v)); }
}
