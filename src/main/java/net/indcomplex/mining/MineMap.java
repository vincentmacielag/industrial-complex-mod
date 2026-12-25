/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.map.MapLayers;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

final class MineMap {
    private MineMap() {}

    private static final String LAYER = "mines";

    static void init() {
        MapLayers.layer(new MapLayers.Layer(LAYER, "Mines and quarries", MapLayers.Icon.YARD, 0xFFD97706, true));
        MapLayers.add(LAYER, (p, out) -> marks(p.server, out));
    }

    static void marks(net.minecraft.server.MinecraftServer server, Consumer<MapLayers.Mark> out) {
        if (!OreApi.on()) return;
        Map<String, Claim> claims = new HashMap<>();
        for (Claim c : PropertyData.get(server.overworld()).exts) if (OreWork.mineClaim(c)) claims.put(c.key, c);
        for (MineSites.Site s : MineSites.all()) {
            int free = 0, all = 0;
            for (MineSites.Pad pad : s.pads()) {
                Claim c = claims.get(pad.id());
                if (c != null) { all++; if (c.owner == null) free++; }
            }
            int[] w = OreApi.warehouse(s);
            out.accept(MapLayers.Mark.at("mine_" + s.id, s.name, w[0], w[1]).text((s.quarry() ? "Quarry" : "Mine") + ". Site access " + OreWork.money(OreApi.accessPrice(s))
                    + " once, then a plot " + OreWork.money(s.claimPrice()) + " or " + OreWork.money(OreApi.rentPerDay(s)) + " a day. " + free + " of " + all + " plots free."));
        }
    }
}
