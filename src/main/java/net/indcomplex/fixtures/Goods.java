/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.minecraft.util.StringRepresentable;

/** What a fixture has on show. Scenery only: fixtures hold nothing. */
public enum Goods implements StringRepresentable {
    EMPTY, TOOLS, PARTS, STEEL, FOOD, DRINKS, BOXES, PAINT, ELECTRONICS, CLOTHING, OUTDOOR, MEDICINE, BOOKS, ARMS, JEWELRY;
    private final String key = name().toLowerCase(java.util.Locale.ROOT);
    @Override public String getSerializedName() { return key; }
}
