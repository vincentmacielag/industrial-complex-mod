/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import net.indcomplex.construct.Catalogue;

public enum Facility {
    HQ_SMALL("Small headquarters", "hq_small", 17, 13),
    HQ_MEDIUM("Headquarters", "hq_medium", 33, 25),
    HQ_LARGE("Large headquarters", "hq_large", 49, 33),
    MACHINE_SHOP("Machine shop and factory", "factory", 40, 32),
    COMPLEX("Industrial complex", "complex", 64, 48),
    WAREHOUSE("Warehouse", "estate_warehouse_a", 49, 33),
    SHIPPING_YARD("Shipping company yard", "estate_yard", 48, 36),
    PHARMA("Pharma factory", "med_works", 38, 30),
    CHIP_FACTORY("Chip factory", "estate_chip_factory", 40, 32),
    CHIP_FAB("Chip fab", "chip_fab_shell", 51, 37),
    COMPUTER_FACTORY("Computer factory", "computer_factory", 49, 39),
    DATA_CENTER("Data center", "data_hall", 49, 36),
    COMMAND_CENTER("Command center", "command_center_hall", 45, 34),
    ROCKET_FACTORY("Rocket factory", "estate_rocket_factory", 64, 48),
    MISSION_CONTROL("Mission control", "space_mission_control", 21, 17),
    LAUNCH_PAD("Launch pad", "space_orbit_site", 35, 23),
    ENGINE_TEST_SITE("Engine test site", "test_site", 48, 48),
    JET_PLANT("Jet engine plant", "estate_jet_a", 65, 49),
    AIRCRAFT_PLANT("Aircraft plant", "estate_aircraft_a", 97, 65),
    // 043 defense_industry: below (add at the end only)
    ARMOR_PLANT("Armor plant", "estate_armor_plant", 65, 49),
    WEAPONS_PLANT("Weapons plant", "estate_weapons_plant", 51, 39);

    /** Size classes: what "Fits N facilities" counts. A class holds any building up to its box, turned either way. */
    public enum Size {
        SMALL("small", 33, 25), MEDIUM("medium", 51, 39), BIG("big", 97, 65);
        public final String word; public final int w, d;
        Size(String word, int w, int d) { this.word = word; this.w = w; this.d = d; }
    }

    public final String label, piece;
    private final int w, d;

    Facility(String label, String piece, int w, int d) { this.label = label; this.piece = piece; this.w = w; this.d = d; }

    /** {width, depth}: the largest style of the catalogue piece, else the planned size. */
    public int[] footprint() {
        Catalogue.Piece p = Catalogue.piece(piece);
        if (p == null) return new int[]{w, d};
        int a = 0, b = 0;
        for (int[] s : p.sizes()) { a = Math.max(a, s[0]); b = Math.max(b, s[1]); }
        return new int[]{a, b};
    }

    public Size size() {
        int[] f = footprint();
        int lo = Math.min(f[0], f[1]), hi = Math.max(f[0], f[1]);
        for (Size s : Size.values()) if (hi <= s.w && lo <= s.d) return s;
        return Size.BIG;
    }

    /** The facility a finished catalogue building counts as, or null. Looks _a.._d count as one. */
    public static Facility ofPiece(String id) {
        if (id == null) return null;
        String k = id.matches("estate_(warehouse|jet|aircraft)_[b-d]") ? id.substring(0, id.length() - 1) + "a" : id;
        for (Facility f : values()) if (f.piece.equals(k)) return f;
        return null;
    }
}
