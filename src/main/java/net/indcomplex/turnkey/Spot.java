/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.turnkey;

import java.util.List;

public record Spot(String id, String item, int u, int y, int v, int w, int d, int h, String facing, boolean needed, String set, List<String> any) {
    public boolean auto() { return u < 0; }
    /** A generator spot: what stands here powers the whole site. */
    public boolean generator() { return item.startsWith("indcomplex:gen_"); }
    public boolean takes(String itemId) { return item.equals(itemId) || any.contains(itemId); }
}
