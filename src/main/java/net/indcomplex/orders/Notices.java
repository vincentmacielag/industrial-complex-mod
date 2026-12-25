/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What one player has been told about stuck orders and robots. Troubles are keys ("o:order:kind", "w:place"): a new key makes
 * one short line, the same key stays quiet, and while anything lasts there is one reminder every ten minutes.
 */
public final class Notices {
    static final long SETTLE = 5_000, AGAIN = 600_000;   // ms: several at once make one line; reminder

    Object login;
    private final Map<String, Long> seen = new HashMap<>();
    private final Set<String> fresh = new HashSet<>();
    private int added;
    private String addedText = "";
    private long since, said;

    /** Item -> the stuck orders that "where its finished parts are" has covered. */
    private final Map<String, Set<Integer>> parts = new HashMap<>();

    public Notices() {}

    boolean partsSaid(String item, Set<Integer> stuck) {
        Set<Integer> told = parts.get(item);
        if (told == null) return false;
        if (told.stream().anyMatch(id -> stuck.contains(id) || seen.keySet().stream().anyMatch(k -> k.startsWith("o:" + id + ":")))) return true;
        parts.remove(item);
        return false;
    }

    void partsTold(String item, int order) { parts.computeIfAbsent(item, k -> new HashSet<>()).add(order); }

    void added(String text, long now) { added++; addedText = text; since = now; }

    /** The line to say now, or null. */
    String step(Set<String> now, long t) {
        seen.values().removeIf(last -> t - last >= AGAIN);   // gone for ten minutes: forgotten
        for (String k : now) {
            if (!seen.containsKey(k)) { fresh.add(k); since = t; }
            seen.put(k, t);
        }
        fresh.retainAll(now);
        boolean news = added > 0 || !fresh.isEmpty();
        if (news ? t - since < SETTLE : now.isEmpty() || t - said < AGAIN) return null;
        long orders = now.stream().filter(k -> k.startsWith("o:")).map(k -> k.split(":")[1]).distinct().count();
        long ways = now.stream().filter(k -> k.startsWith("w:")).count();
        String line;
        if (orders + ways == 0) line = added == 1 ? addedText : "[Robots] " + added + " orders added. See them with /robots check";
        else {
            String what = orders > 0 ? orders + (orders == 1 ? " order" : " orders") : "";
            if (ways > 0) what += (what.isEmpty() ? "" : " and ") + ways + (ways == 1 ? " robot path" : " robot paths");
            line = "[Robots] " + (added > 0 ? added + (added == 1 ? " order added. " : " orders added. ") : "")
                    + what + (orders + ways == 1 ? " needs" : " need") + " something. Type /robots check";
        }
        added = 0;
        fresh.clear();
        said = t;
        return line;
    }
}
