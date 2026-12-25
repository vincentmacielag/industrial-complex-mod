/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

public enum Carrier {
    LINE("line", "shipping line", Mode.SEA), AIRFIRM("airfirm", "air cargo firm", Mode.AIR), HAULIER("haulier", "haulage firm", Mode.TRUCK);
    public final String id, label;
    public final Mode mode;
    Carrier(String id, String label, Mode mode) { this.id = id; this.label = label; this.mode = mode; }
    public static Carrier of(String id) {
        for (Carrier c : values()) if (c.id.equals(id)) return c;
        return null;
    }
}
