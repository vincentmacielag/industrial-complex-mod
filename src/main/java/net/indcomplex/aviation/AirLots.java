/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.indcomplex.world.Arch;
import net.indcomplex.world.NationArt;
import java.util.List;

/**
 * The lots an international airport with a park puts up for sale, and the design each one carries. AirLayout.park() builds and registers from this table
 * and the build's lot check (dev/LotCheck) reads the same one, so a lot cannot be sold without a design. No game classes here.
 */
public final class AirLots {
    private AirLots() {}

    /** u/v = lot corners in the airport's own frame; signU/signV = the sale board. */
    public record Spec(String id, String kind, String design, int u0, int u1, int v0, int v1, int signU, int signV) {
        public int w() { return u1 - u0 + 1; }
        public int d() { return v1 - v0 + 1; }
    }

    public static final List<Spec> PARK = List.of(
            new Spec("aero1", "aerospace", "aerospace_works", 4, 163, -144, -49, 6, -48),
            new Spec("aero2", "aerospace", "aerospace_works", 172, 331, -144, -49, 174, -48),
            new Spec("hangar1", "hangar", "hangar", 4, 99, -218, -155, 6, -154),
            new Spec("hangar2", "hangar", "hangar", 172, 267, -218, -155, 174, -154),
            new Spec("test1", "test_site", "test_site", 104, 151, -202, -155, 106, -154),
            new Spec("test2", "test_site", "test_site", 275, 322, -202, -155, 277, -154));

    /** what a park on its own has (AirPark): the three of them that lie in u 4..171 */
    public static final List<Spec> HALF = PARK.stream().filter(s -> s.id().equals("aero1") || s.id().equals("hangar1") || s.id().equals("test1")).toList();

    /** The nation folder the game takes this lot's design from, or null when there is none of the lot's size (the lot is then a bare pad). */
    public static String design(String nation, Spec s) {
        String folder = NationArt.landmarks(switch (nation) {   // lands with no nation of their own borrow one, as LivingTowns does
            case "freeport", "" -> "valemont";
            case "spacecoast" -> "sunreach";
            case "quarryland" -> "ironhaven";
            default -> nation;
        });
        int[] sz = Arch.landmarkSize(folder, s.design());
        return sz == null || sz[0] != s.w() || sz[1] != s.d() ? null : folder;
    }
}
