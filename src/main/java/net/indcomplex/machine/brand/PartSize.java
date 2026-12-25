/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

/** Part size classes: S fits in a hand, M a forearm, L a car part, XL a hull or rotor shaft. */
public enum PartSize {
    S("S", "small"), M("M", "medium"), L("L", "large"), XL("XL", "extra large");
    public final String tag, word;
    PartSize(String tag, String word) { this.tag = tag; this.word = word; }
}
