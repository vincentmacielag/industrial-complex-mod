/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import java.util.function.Function;

public final class CompanyKind {
    private CompanyKind() {}
    /** Business id to kind. Default: no kinds exist. */
    public static volatile Function<String, String> lookup = id -> "";
    public static String of(String bizId) {
        if (bizId == null || bizId.isEmpty()) return "";
        String k = lookup.apply(bizId);
        return k == null ? "" : k;
    }
    public static boolean is(String bizId, String kind) { return kind.equals(of(bizId)); }
}
