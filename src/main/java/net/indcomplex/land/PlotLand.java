/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.land;

import net.indcomplex.landsale.LandData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Which deeds and lots were sold as empty land: land parcels (big land, industrial parks, site extensions, launch ground), bare town lots,
 * mine and quarry claims and shipyards. City lots and shops with a building are not. Oil plots are added by their own code.
 */
public final class PlotLand {
    private PlotLand() {}

    /** Three claims of one player that no crew and no road may ever touch, as {x0, z0, x1, z1}. */
    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};

    public static boolean never(int x, int z) {
        for (int[] r : NEVER) if (x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3]) return true;
        return false;
    }

    public static boolean never(BoundingBox b) {
        for (int[] r : NEVER) if (b.maxX() >= r[0] && b.minX() <= r[2] && b.maxZ() >= r[1] && b.minZ() <= r[3]) return true;
        return false;
    }

    private static boolean bare(Claim c) { return c.land || "mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind) || "drydock".equals(c.lotKind); }

    /** Every owned plot of empty land (not the oil plots). */
    public static List<Claim> owned(MinecraftServer s) {
        PropertyData d = PropertyData.get(s.overworld());
        LandData land = LandData.get(s);
        List<Claim> out = new ArrayList<>();
        for (Claim c : d.deeds) if (c.owner != null && land.isParcel(c.id)) out.add(c);
        for (Claim c : d.exts) if (c.owner != null && bare(c)) out.add(c);
        return out;
    }
}
