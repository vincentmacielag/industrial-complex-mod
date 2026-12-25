/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Lines {
    private Lines() {}
    private static final Map<String, Line> LINES = new LinkedHashMap<>();

    /** The same id replaces. */
    public static void register(Line l) { LINES.put(l.id(), l); }
    public static Line get(String id) { return LINES.get(id); }
    public static List<Line> all() {
        List<Line> out = new ArrayList<>();
        for (Line l : LINES.values()) if (l.on()) out.add(l);
        return out;
    }
}
