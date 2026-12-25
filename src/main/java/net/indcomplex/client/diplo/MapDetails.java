/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.diplo;

import net.indcomplex.client.map.MapData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

final class MapDetails {
    private MapDetails() {}
    record Line(FormattedCharSequence text, int color) {}

    static void wrap(Font font, List<Line> out, String s, int width, int color) {
        for (String part : s.split("\n")) for (FormattedCharSequence c : font.split(Component.literal(part), width)) out.add(new Line(c, color));
    }

    static List<Line> of(Font font, MapData.Mark m, int width) { return of(font, m, width, false); }

    /** brief: for the small panel of the Nations app (no layer name, travel advice or coordinates). */
    static List<Line> of(Font font, MapData.Mark m, int width, boolean brief) {
        List<Line> l = new ArrayList<>();
        wrap(font, l, m.name, width, m.color | 0xFF000000);
        String layer = m.layer.equals(NationsMapView.TOWNS) ? "Town" : "";
        for (MapData.Layer x : MapData.layers()) if (x.id.equals(m.layer)) layer = x.name;
        if (!brief && !layer.isEmpty()) wrap(font, l, layer, width, NationsScreen.DIM);
        if (!m.text.isEmpty()) wrap(font, l, m.text, width, NationsScreen.TEXT);
        var me = Minecraft.getInstance().player;
        if (me != null) {
            int d = (int) Math.round(Math.hypot(m.x - me.getX(), m.z - me.getZ()));
            wrap(font, l, String.format("%,d m away", d), width, NationsScreen.TEXT);
            int secs = (int) Math.round(d / NationsMapView.PICKUP_BPS);
            if (!brief) wrap(font, l, "Pickup: " + (secs >= 120 ? secs / 60 + " min" : secs + " s") + " by road. Across sea take a ferry or flight.", width, NationsScreen.AMBER);
        }
        if (!brief) wrap(font, l, "x " + m.x + ", z " + m.z, width, NationsScreen.DIM);
        return l;
    }
}
