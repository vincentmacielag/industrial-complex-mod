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
    private static final java.util.Map<Function<Claim, String>, Function<Claim, String>> MOVES = new java.util.concurrent.ConcurrentHashMap<>();
    public static void add(Function<Claim, String> sell, Function<Claim, String> move) { MOVES.put(sell, move); HOLDERS.add(sell); }
    /** 042: for a move to or from a company; why() is for a sale. */
    public static String whyMove(Claim c) {
        for (var h : HOLDERS) { String s = MOVES.getOrDefault(h, h).apply(c); if (s != null) return s; }
        return null;
    }
    /** holder: null = free, else one sentence saying what to do first. */
    public static void add(Function<Claim, String> holder) { HOLDERS.add(holder); }
    public static String why(Claim c) {
        for (var h : HOLDERS) { String s = h.apply(c); if (s != null) return s; }
        return null;
    }
}
