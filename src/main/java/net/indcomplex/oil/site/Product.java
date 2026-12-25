/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

public enum Product {
    CRUDE("crude_oil_barrel", 42, 200, 1000),
    REFINED("refined_oil_barrel", 68, 800, 500),
    GASOLINE("fuel_barrel", 100, 800, 500),
    DIESEL("diesel_barrel", 115, 600, 500),
    JET("jet_fuel_barrel", 135, 600, 500);

    /** item id without namespace */
    public final String item;
    /** list price a barrel; the existing three are unchanged */
    public final int list;
    /** barrels the hired driver may sell per owner and game day */
    public final int perDay;
    /** barrels held without any bought tank */
    public final int buffer;

    Product(String item, int list, int perDay, int buffer) { this.item = item; this.list = list; this.perDay = perDay; this.buffer = buffer; }
}
