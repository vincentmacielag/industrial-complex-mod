/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Registry of the regional places (markets + biome industry) and their metadata. */
public final class Places {
    private Places() {}

    /**
     * @param kind "market" or "industry"
     * @param depth blocks below the floor the piece may dig (canals, quarry pit)
     * @param coastal true = needs the sea on one side (the builder's local +z side faces the water)
     * @param rumor "sells cheap glass" style fragment used by NPC rumors
     */
    public record Place(String id, String name, String kind, String biome, String sells, String rumor, int sx, int sz, int height, int depth,
                        boolean coastal, int spacing, int sep, int salt, Consumer<Canvas> build) {
        public boolean market() { return kind.equals("market"); }
    }
    public static final Map<String, Place> ALL = new LinkedHashMap<>();
    private static void add(String id, String name, String kind, String biome, String sells, String rumor, int sx, int sz, int h, int depth,
                            boolean coastal, int spacing, int sep, int salt, Consumer<Canvas> b) {
        ALL.put(id, new Place(id, name, kind, biome, sells, rumor, sx, sz, h, depth, coastal, spacing, sep, salt, b));
    }
    public static Place get(String id) { return ALL.get(id); }

    static {
        add("sandreach_bazaar", "Sandreach Bazaar", "market", "Desert", "glass, sand, dyes, spices, metals; black-market arms",
                "has a market with cheap glass and spices, and a back alley where you can buy guns", 104, 88, 40, 6, false, 64, 24, 70112001, Bazaar::build);
        add("frostpine_post", "Frostpine Trading Post", "market", "Snowy taiga", "timber, furs, ores, coal, cold-weather gear",
                "trades timber, furs and coal cheap to anyone who walks in from the cold", 76, 66, 26, 4, false, 64, 24, 70112002, Outposts::frostpine);
        add("mangrove_landing", "Mangrove Landing", "market", "Jungle", "bauxite, aluminum, rare goods; black-market arms",
                "is a smugglers' river port on stilts: cheap bauxite, rare goods and no questions", 92, 76, 26, 6, false, 64, 24, 70112003, Outposts::mangrove);
        add("copperhead_gulch", "Copperhead Gulch", "market", "Badlands", "gold, copper, titanium, explosives; black-market arms",
                "is a frontier mining town selling gold, copper, titanium and blasting powder", 92, 76, 36, 8, false, 64, 24, 70112004, Outposts::copperhead);
        add("crossroads_market", "Crossroads Truck Stop & Farm Market", "market", "Plains / forest", "food, wool, wood, crops, vehicle parts",
                "is a truck stop with a farm market: fresh food, wool and truck parts", 100, 84, 24, 4, false, 64, 24, 70112005, Outposts::crossroads);
        add("gull_harbor", "Gull Harbor", "market", "Beach / coast", "fish, boat parts, cheap shipping",
                "is a fishing harbor with fresh fish, boat parts and cheap shipping", 96, 72, 26, 8, true, 64, 24, 70112006, Outposts::harbor);
        add("lumber_mill", "Pinewood Lumber Mill", "industry", "Taiga / forest", "lumber (small shop)",
                "is a working lumber mill, stacks of cut planks and a log pond", 68, 58, 24, 4, false, 40, 14, 70112007, Industry::lumberMill);
        add("quarry_works", "Granite Ridge Quarry & Cement Works", "industry", "Windswept hills", "stone and cement (small shop)",
                "is a quarry cut into the hillside with a cement works next to it", 104, 90, 52, 26, false, 48, 16, 70112008, Industry::quarry);
        add("oil_field", "Black Mesa Oil Field", "industry", "Desert / shore", "fuel and crude (small shop)",
                "is an oil field full of pumpjacks and storage tanks", 88, 76, 42, 4, false, 48, 16, 70112009, Industry::oilField);
    }
}
