/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

public record Outcome(boolean ok, String say) {
    public static Outcome yes(String say) { return new Outcome(true, say); }
    public static Outcome no(String say) { return new Outcome(false, say); }
}
