/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.util.ArrayList;
import java.util.List;

/** Small shared text helpers (package private). */
final class GUtil {
    private GUtil() {}

    static final String NUM = "([-+]?(?:\\d+\\.?\\d*|\\.\\d+))";

    /** All comment bodies in the program: (...) groups and ; to end of line. */
    static List<String> comments(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\r?\n|\r")) {
            int n = line.length();
            int i = 0;
            while (i < n) {
                char c = line.charAt(i);
                if (c == '(') {
                    int j = line.indexOf(')', i + 1);
                    if (j < 0) j = n;
                    out.add(line.substring(i + 1, j));
                    i = j + 1;
                } else if (c == ';') {
                    out.add(line.substring(i + 1));
                    break;
                } else i++;
            }
        }
        return out;
    }

    /** Line with comments removed. */
    static String stripComments(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        int n = line.length();
        int i = 0;
        while (i < n) {
            char c = line.charAt(i);
            if (c == '(') {
                int j = line.indexOf(')', i + 1);
                if (j < 0) break;
                i = j + 1;
                sb.append(' ');
            } else if (c == ';') {
                break;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
