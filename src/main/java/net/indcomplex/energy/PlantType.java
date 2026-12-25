/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy;

import java.util.List;
import java.util.Map;

public enum PlantType {
    NUCLEAR("nuclear", "Nuclear Power Plant", 2.0, 144, true),
    COAL("coal", "Coal Power Plant", 1.0, 128, false),
    GAS("gas", "Gas Turbine Plant", 1.25, 96, false),
    HYDRO("hydro", "Hydro Power Plant", 1.5, 112, false),
    WIND("wind", "Wind Farm", 1.1, 128, false),
    SOLAR("solar", "Solar Farm", 0.7, 96, false),
    GEOTHERMAL("geothermal", "Geothermal Plant", 1.3, 96, false),
    OIL("oil", "Oil Power Plant", 0.8, 72, false),
    BIOMASS("biomass", "Biomass Plant", 0.75, 72, false);

    public final String id, title;
    public final double priceFactor;
    public final int size;
    /** Only takes parts with an inspection certificate. */
    public final boolean certifiedOnly;

    PlantType(String id, String title, double priceFactor, int size, boolean certifiedOnly) {
        this.id = id; this.title = title; this.priceFactor = priceFactor; this.size = size; this.certifiedOnly = certifiedOnly;
    }

    /** Key in Hooks.siteBuilders / Hooks.siteSizes and in the nations map, e.g. "plant_nuclear". */
    public String site() { return "plant_" + id; }

    /** First = main plant, second = smaller second plant. Nation ids as in factions/Nation. */
    public static final Map<String, List<PlantType>> BY_NATION = Map.of(
        "tarnfell", List.of(HYDRO, WIND),
        "ostrand", List.of(COAL, NUCLEAR),
        "ironhaven", List.of(WIND, GAS),
        "red_mesa", List.of(SOLAR, OIL),
        "verdant", List.of(HYDRO, BIOMASS),
        "sunreach", List.of(NUCLEAR, WIND),
        "kaldera", List.of(GEOTHERMAL, NUCLEAR),
        "brinehold", List.of(OIL, WIND),
        "saltmarsh", List.of(GAS, BIOMASS),
        "valemont", List.of(GAS, SOLAR));

    public static PlantType of(String id) {
        for (PlantType t : values()) if (t.id.equals(id) || t.site().equals(id)) return t;
        return null;
    }
}
