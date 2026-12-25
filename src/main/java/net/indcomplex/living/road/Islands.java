/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.road;

import net.indcomplex.IndComplex;
import net.indcomplex.cargo.Places;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.NationMap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;

public final class Islands {
    private Islands() {}

    /** Road groups of islands with no map site on them start here: no truck gets on or off them. */
    private static final int LONE = 1_000_000;

    private static BufferedImage img;
    private static boolean read;
    private static int[] siteIsland;

    private static synchronized BufferedImage img() {
        if (read) return img;
        read = true;
        // through the class loader: in the split server the picture sits in the oldbuildings jar
        try (InputStream in = Islands.class.getClassLoader().getResourceAsStream("data/indcomplex/nations_map/island.png")) {
            if (in != null) img = ImageIO.read(in);
            else IndComplex.LOG.error("[living] island.png is missing: islands are not told apart");
        } catch (Exception ex) { IndComplex.LOG.error("[living] island.png not read", ex); }
        return img;
    }

    private static int at(int i, int j) {
        BufferedImage g = img();
        return g == null || i < 0 || j < 0 || i >= g.getWidth() || j >= g.getHeight() ? 0 : g.getRaster().getSample(i, j, 0);
    }

    /** The island at x z, else of the nearest land within 48 blocks (a dock or a bay on the water line). 0 = open sea. */
    public static int near(int x, int z) {
        int i = Math.floorDiv(x - NationMap.ORG, 8), j = Math.floorDiv(z - NationMap.ORG, 8), found = at(i, j);
        for (int r = 1; found == 0 && r <= 6; r++) {
            int best = Integer.MAX_VALUE;
            for (int di = -r; di <= r; di++) for (int dj = -r; dj <= r; dj++) {
                int k = at(i + di, j + dj), far = di * di + dj * dj;
                if (k != 0 && far < best) { best = far; found = k; }
            }
        }
        return found;
    }

    private static synchronized int[] sites() {
        if (siteIsland == null) siteIsland = NationMap.get().sites.stream().mapToInt(s -> near(s.x(), s.z())).toArray();
        return siteIsland;
    }

    /** The road group of the map site on this island that is nearest to x z. */
    public static int roadGroup(int island, int x, int z) {
        int[] on = sites();
        NationMap.Site best = null;
        double bd = Double.MAX_VALUE;
        for (int n = 0; n < on.length; n++) {
            if (on[n] != island) continue;
            NationMap.Site s = NationMap.get().sites.get(n);
            double d = Math.hypot(s.x() - x, s.z() - z);
            if (d < bd) { bd = d; best = s; }
        }
        return best == null ? LONE + island : NationMap.get().roadGroup(best.landmass());
    }

    static void init() {
        Checks.add("living_islands", r -> {
            // also without the nations map: these two must be found wherever the jar split put them
            r.check("island.png is read", img() != null);
            r.check("the highway list and height picture are read", LivingRoads.read());
            if (!Lanes.on("living") || !NationMap.mapMode) { r.check("lane off or not the nations map, nothing to check", true); r.done(); return; }
            StringBuilder bad = new StringBuilder();
            int seen = 0;
            for (var p : Places.all().values()) {
                int island = near(p.x(), p.z());
                if (island == 0) continue;
                seen++;
                if (roadGroup(island, p.x(), p.z()) != p.landmass()) bad.append(p.id()).append(' ');
            }
            r.check("a bay on any fixed place gets that place's island (" + seen + " places)", bad.length() == 0, bad);
            r.done();
        });
    }
}
