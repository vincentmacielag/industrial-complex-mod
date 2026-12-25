/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/** Satellite GPS overlay: coordinates, heading, and bearing + distance to the nearest mod structure. */
public final class GpsHud {
    private GpsHud() {}

    static String arrow(double deg) {
        String[] a = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return a[(int) Math.floorMod(Math.round(deg / 45.0), 8)];
    }

    public static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || !DefenseClient.hasPerk("gps")) return;
        var p = mc.player;
        Direction d = p.getDirection();
        String face = d.getName().substring(0, 1).toUpperCase() + d.getName().substring(1);
        int x = 6, y = net.indcomplex.client.map.MiniMap.visible() ? net.indcomplex.client.map.MiniMap.bottom() + 8 : 6, w = 150, h = DefenseClient.gpsValid ? 48 : 36;
        g.fill(x - 3, y - 3, x + w, y + h, 0x99000000);
        g.fill(x - 3, y - 3, x - 1, y + h, 0xFF38C06A);
        g.drawString(mc.font, "SAT-GPS", x + 2, y, 0xFF38C06A, false);
        g.drawString(mc.font, String.format("X %d  Y %d  Z %d", p.getBlockX(), p.getBlockY(), p.getBlockZ()), x + 2, y + 11, 0xFFFFFFFF, false);
        g.drawString(mc.font, "Facing " + face + String.format("  (%d\u00b0)", (int) Mth.wrapDegrees(p.getYRot() + 180)), x + 2, y + 22, 0xFFCCCCCC, false);
        if (DefenseClient.gpsValid) {
            double dx = DefenseClient.gpsX + 0.5 - p.getX(), dz = DefenseClient.gpsZ + 0.5 - p.getZ();
            double dist = Math.hypot(dx, dz);
            double bearing = Math.toDegrees(Math.atan2(-dx, dz));      // MC yaw of the target
            double rel = Mth.wrapDegrees(bearing - p.getYRot());
            String dir = Math.abs(rel) < 22 ? "ahead" : rel > 0 ? (rel > 135 ? "behind" : "right") : (rel < -135 ? "behind" : "left");
            String lbl = DefenseClient.gpsLabel.length() > 22 ? DefenseClient.gpsLabel.substring(0, 22) : DefenseClient.gpsLabel;
            g.drawString(mc.font, String.format("%s %.0fm %s %s", lbl, dist, arrow(Mth.wrapDegrees(bearing + 180)), dir), x + 2, y + 33, 0xFFFFD060, false);
        }
    }
}
