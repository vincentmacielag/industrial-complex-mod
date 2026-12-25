/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.material;

/** The mod's metals. Colors are ARGB used for chips, stock rendering and tooltips. */
public enum Metal {
    STEEL("steel", "Steel", false, true, true, 0xFF8A9099, 12),
    ALUMINUM("aluminum", "Aluminum", true, true, true, 0xFFC8CED6, 10),
    TITANIUM("titanium", "Titanium", true, true, true, 0xFF9A96A8, 40),
    NICKEL("nickel", "Nickel", true, false, false, 0xFFC9C4A8, 15),
    INCONEL("inconel", "Inconel", false, true, true, 0xFF7D7466, 70);

    public final String id, display;
    public final boolean hasOre, hasPlate, hasGear;
    public final int color;
    /** Base market price of one ingot, in credits. */
    public final int ingotPrice;

    Metal(String id, String display, boolean hasOre, boolean hasPlate, boolean hasGear, int color, int ingotPrice) {
        this.id = id; this.display = display; this.hasOre = hasOre; this.hasPlate = hasPlate; this.hasGear = hasGear;
        this.color = color; this.ingotPrice = ingotPrice;
    }
}
