/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.indcomplex.property.Claim;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

public final class Busy {
    private Busy() {}
    private static final List<Function<Claim, String>> HOLDERS = new CopyOnWriteArrayList<>();
    /** holder: null = free, else one sentence saying what to do first. */
    public static void add(Function<Claim, String> holder) { HOLDERS.add(holder); }
    public static String why(Claim c) {
        for (var h : HOLDERS) { String s = h.apply(c); if (s != null) return s; }
        return null;
    }
}
