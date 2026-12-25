/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.map;

import com.mojang.math.Axis;
import net.indcomplex.map.MapPaint;
import net.minecraft.client.gui.GuiGraphics;

/** maptrue: draws the roads that stand, on any map picture. */
public final class MapPen {
    private MapPen() {}

    public static void roads(GuiGraphics g, double scale, double ox, double oz, int x0, int y0, int x1, int y1) {
        g.drawManaged(() -> MapPaint.roads((ax, ay, bx, by, thick, color) -> {
            double len = Math.hypot(bx - ax, by - ay);
            if (len < 0.2) return;
            g.pose().pushPose();
            g.pose().translate(ax, ay, 0);
            g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(by - ay, bx - ax)));
            g.pose().translate(0, -thick / 2, 0);
            g.pose().scale((float) len, (float) thick, 1);
            g.fill(0, 0, 1, 1, color);
            g.pose().popPose();
        }, MapData.roads(), scale, ox, oz, x0, y0, x1, y1));
    }
}
