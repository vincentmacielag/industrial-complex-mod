/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.construct;

import net.indcomplex.construct.Looks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public final class LookPictures {
    private LookPictures() {}
    /** the size of the files tools/looks/thumbs.py writes */
    private static final int TW = 128, TH = 96;

    public static void draw(GuiGraphics g, String piece, int style, int x, int y, int w, int h) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF2A3446);
        g.blit(ResourceLocation.fromNamespaceAndPath("indcomplex", Looks.picture(piece, style)), x, y, w, h, 0, 0, TW, TH, TW, TH);
    }

    static boolean has(String piece) {
        return net.minecraft.client.Minecraft.getInstance().getResourceManager()
                .getResource(ResourceLocation.fromNamespaceAndPath("indcomplex", Looks.picture(piece, 0))).isPresent();
    }

    /** a look's name short enough for a narrow button */
    static String shortName(int style) {
        String n = Looks.name(style);
        return n.length() > 18 ? n.replace(" and ", " & ") : n;
    }
}
