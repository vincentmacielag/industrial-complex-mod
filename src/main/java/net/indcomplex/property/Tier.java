/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

/** Property tiers sold by Cornerstone Commercial Realty. w = building width (x), d = depth, wh = wall height, count = lots in the park. */
public enum Tier {
    GARAGE("garage", "Garage", 12, 12, 5, 6, 2500),
    SHOP("shop", "Small Shop", 20, 16, 6, 5, 9000),
    WORKSHOP("workshop", "Workshop", 28, 24, 9, 4, 30000),
    FACTORY("factory", "Factory", 40, 32, 11, 3, 110000),
    COMPLEX("complex", "Industrial Complex", 64, 48, 11, 2, 900000);

    public static final int MARGIN = 3;
    public final String id, label;
    public final int w, d, wh, count;
    public final long basePrice;

    Tier(String id, String label, int w, int d, int wh, int count, long basePrice) {
        this.id = id; this.label = label; this.w = w; this.d = d; this.wh = wh; this.count = count; this.basePrice = basePrice;
    }
    public int plotW() { return w + 2 * MARGIN; }
    public int plotD() { return d + 2 * MARGIN; }

    public static Tier byId(String s) {
        for (Tier t : values()) if (t.id.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) return t;
        return null;
    }
}
