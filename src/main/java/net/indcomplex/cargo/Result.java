/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/** The answer to an action: ok, and one plain sentence for the player. */
public record Result(boolean ok, String message) {
    public static Result ok(String m) { return new Result(true, m); }
    public static Result no(String m) { return new Result(false, m); }
}
