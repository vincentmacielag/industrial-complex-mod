/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

/**
 * The one place for "which name is this nation's art filed under". The map calls the first nation "ostrand"; its hand-made designs were written under the
 * old name "ostmark" (data/indcomplex/arch/ostmark.json). ostrand.json only has the town houses and shops of the nation plans, so landmark lookups
 * (hangar, workshop, dealer, airport buildings, pharmacy ...) must ask for {@link #landmarks}. Every other nation is filed under its own name.
 */
public final class NationArt {
    private NationArt() {}

    public static String landmarks(String nation) { return "ostrand".equals(nation) ? "ostmark" : nation; }
    /** The name a player knows for a design folder (the builders' style button). */
    public static String shown(String folder) { return "ostmark".equals(folder) ? "ostrand" : folder; }
}
