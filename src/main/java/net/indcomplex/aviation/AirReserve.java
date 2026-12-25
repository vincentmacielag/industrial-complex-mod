/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import java.util.ArrayList;
import java.util.List;

/** The land of the airports that no random structure may reach into (world/NoStructures): pad with its blend ring, and the access road. */
final class AirReserve {
    private AirReserve() {}

    static List<int[]> boxes() {
        List<int[]> out = new ArrayList<>();
        int m = AirCheck.RING + 24, w = 24;
        for (Ap a : Airports.all()) {
            out.add(new int[]{a.fp[0] - m, a.fp[1] - m, a.fp[2] + m, a.fp[3] + m});
            if (a.link != null) for (int i = 1; i < a.link.length; i++) {
                int[] p = a.link[i - 1], q = a.link[i];
                out.add(new int[]{Math.min(p[0], q[0]) - w, Math.min(p[1], q[1]) - w, Math.max(p[0], q[0]) + w, Math.max(p[1], q[1]) + w});
            }
        }
        return out;
    }
}
