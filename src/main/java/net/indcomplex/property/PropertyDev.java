/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.core.Hooks;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Test-only helpers: when the autotest flag is set and no bank module has installed money hooks, run a tiny stand-in bank. */
final class PropertyDev {
    private PropertyDev() {}
    static final Map<UUID, Long> BANK = new ConcurrentHashMap<>();

    static void init() {
        if (System.getProperty("indcomplex.autotest") == null) return;
        Hooks.charge = (p, a, r) -> { long b = BANK.getOrDefault(p.getUUID(), 1_000_000L); if (b < a) return false; BANK.put(p.getUUID(), b - a); return true; };
        Hooks.deposit = (p, a, r) -> BANK.merge(p.getUUID(), 1_000_000L + a, (o, n) -> o + a);
        Hooks.balance = p -> BANK.getOrDefault(p.getUUID(), 1_000_000L);
    }
}
