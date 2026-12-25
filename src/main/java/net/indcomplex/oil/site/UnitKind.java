/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

public enum UnitKind {
    CRUDE_UNIT("oil_crude_unit", "Main Refinery Unit", Product.CRUDE, Product.REFINED, 2400, 200_000),
    CRACKER("oil_gas_unit", "Gasoline Unit", Product.REFINED, Product.GASOLINE, 600, 180_000),
    HYDRO("oil_diesel_unit", "Diesel Unit", Product.REFINED, Product.DIESEL, 1800, 200_000),
    JET_UNIT("oil_jet_unit", "Jet Fuel Unit", Product.DIESEL, Product.JET, 900, 240_000),
    FILLER("oil_barrel_filler", "Barrel Filler", null, null, 3600, 40_000),
    /** not an item: built by the builders, ordered at the desk */
    TANK(null, "Storage Tank", null, null, 0, 50_000);

    public static final int TANK_BARRELS = 6000;

    public final String item, title;
    public final Product in, out;
    /** barrels a real hour, one for one */
    public final int perHour;
    public final int price;

    UnitKind(String item, String title, Product in, Product out, int perHour, int price) {
        this.item = item; this.title = title; this.in = in; this.out = out; this.perHour = perHour; this.price = price;
    }
}
