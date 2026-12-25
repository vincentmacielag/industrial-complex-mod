/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;

final class NationMapData {
    private NationMapData() {}
    private static byte[] biome;
    static synchronized byte[] biomeRaster() {
        if (biome == null) {
            try (InputStream in = NationMapData.class.getClassLoader().getResourceAsStream("data/indcomplex/nations_map/biome.png")) {
                BufferedImage img = ImageIO.read(in);
                int n = NationMap.N; byte[] out = new byte[n * n]; int[] row = new int[n];
                for (int j = 0; j < n; j++) { img.getRaster().getSamples(0, j, n, 1, 0, row); for (int i = 0; i < n; i++) out[j * n + i] = (byte) row[i]; }
                biome = out;
            } catch (Exception e) { throw new IllegalStateException("nations map biome.png missing", e); }
        }
        return biome;
    }
}
