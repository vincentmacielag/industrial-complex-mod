/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.drones;

import com.mojang.blaze3d.systems.RenderSystem;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/** Drone-feed overlay: battery, signal, distance home, altitude, speed, reticle, static that grows near the range limit. F1 hides everything but the video noise. */
public final class DroneHud {
    private DroneHud() {}
    private static final int TXT = 0xFFE6FFE9, DIM = 0xFF9ABFA0, WARN = 0xFFFF5040, AMBER = 0xFFFFC030, GOOD = 0xFF55FF77;

    public static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!DroneClient.active() || mc.player == null || mc.level == null) return;
        DroneEntity d = DroneClient.drone;
        DroneType t = d.droneType();
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        float bat = d.battery();
        double dist = d.distanceTo(mc.player);
        int range = Math.max(1, d.range());
        float q = (float) Mth.clamp(1.0 - dist / range, 0.0, 1.0);          // 1 = at home, 0 = at the range limit
        float noise = Mth.clamp((0.45f - q) / 0.45f, 0f, 1f);
        noise = noise * noise;
        if (bat < 0.1f && bat > 0) noise = Math.max(noise, 0.18f * (1f - bat / 0.1f));
        if (bat <= 0.001f) noise = Math.max(noise, 0.25f);
        if (d.hurtTime > 0) noise = Math.max(noise, 0.5f);
        drawNoise(g, w, h, noise);
        if (mc.options.hideGui) return;

        Font f = mc.font;
        RenderSystem.enableBlend();
        // corner brackets (camera frame)
        int m = Math.max(10, h / 28), L = Math.max(10, h / 18), c = 0xAAE6FFE9;
        for (int sx = 0; sx < 2; sx++) for (int sy = 0; sy < 2; sy++) {
            int x = sx == 0 ? m : w - m, y = sy == 0 ? m : h - m, dx = sx == 0 ? 1 : -1, dy = sy == 0 ? 1 : -1;
            g.fill(Math.min(x, x + dx * L), y, Math.max(x, x + dx * L) + 1, y + 1, c);
            g.fill(x, Math.min(y, y + dy * L), x + 1, Math.max(y, y + dy * L) + 1, c);
        }
        // reticle
        reticle(g, t, cx, cy, h, d);
        // telemetry block
        int x0 = m + 8, y0 = m + 8, lh = 11;
        int batCol = bat < 0.2f ? WARN : bat < 0.4f ? AMBER : GOOD;
        g.drawString(f, "BAT", x0, y0, DIM, true);
        bar(g, x0 + 26, y0 + 1, 64, 7, bat, batCol);
        g.drawString(f, Math.round(bat * 100) + "%", x0 + 96, y0, batCol, true);
        g.drawString(f, "SIG", x0, y0 + lh, DIM, true);
        int segs = Math.round(q * 5f + 0.35f);
        for (int i = 0; i < 5; i++) {
            int hh = 3 + i * 2;
            g.fill(x0 + 26 + i * 8, y0 + lh + 8 - hh, x0 + 31 + i * 8, y0 + lh + 8, i < segs ? (q < 0.3f ? WARN : q < 0.55f ? AMBER : GOOD) : 0x55FFFFFF);
        }
        double agl = Math.max(0, d.getY() - mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(d.getX()), Mth.floor(d.getZ())));
        g.drawString(f, "DST", x0, y0 + lh * 2, DIM, true);
        g.drawString(f, Math.round(dist) + " m / " + range, x0 + 26, y0 + lh * 2, q < 0.25f ? WARN : TXT, true);
        g.drawString(f, "ALT", x0, y0 + lh * 3, DIM, true);
        g.drawString(f, Math.round(agl) + " m", x0 + 26, y0 + lh * 3, TXT, true);
        g.drawString(f, "SPD", x0, y0 + lh * 4, DIM, true);
        g.drawString(f, Math.round(d.speedMs) + " m/s", x0 + 26, y0 + lh * 4, TXT, true);
        float yaw = t.fixedWing ? d.getYRot() : mc.player.getYRot();
        int hdg = Math.floorMod(Math.round(yaw + 180f), 360);
        g.drawString(f, "HDG", x0, y0 + lh * 5, DIM, true);
        g.drawString(f, String.format("%03d", hdg) + (t.fixedWing ? "   PIT " + Math.round(-d.getXRot()) : ""), x0 + 26, y0 + lh * 5, TXT, true);
        if (t.fixedWing) {
            g.drawString(f, "THR", x0, y0 + lh * 6, DIM, true);
            bar(g, x0 + 26, y0 + lh * 6 + 1, 64, 7, d.throttle(), 0xFF66CCFF);
        }
        if (t == DroneType.QUAD) g.drawString(f, "ZOOM x" + String.format("%.1f", DroneClient.zoom), x0, y0 + lh * 6, TXT, true);

        // top centre: model + REC
        boolean rec = (DroneClient.tick / 12) % 2 == 0;
        String title = t.title();
        g.drawCenteredString(f, title, cx, m + 6, TXT);
        if (rec) g.fill(cx - f.width(title) / 2 - 12, m + 8, cx - f.width(title) / 2 - 6, m + 14, 0xFFFF3030);
        // warnings
        int wy = cy - h / 4;
        if (bat <= 0.001f) g.drawCenteredString(f, "BATTERY EMPTY: GLIDING DOWN", cx, wy, WARN);
        else if (bat < 0.2f && rec) g.drawCenteredString(f, "LOW BATTERY", cx, wy, WARN);
        if (d.autoReturn() && bat > 0.001f) g.drawCenteredString(f, "AUTOPILOT: RETURNING TO PILOT", cx, wy + 12, AMBER);
        if (q < 0.3f && rec) g.drawCenteredString(f, "WEAK SIGNAL: RETURN", cx, wy + (d.autoReturn() ? 24 : 12), WARN);
        if (t.fixedWing && agl < 10 && !d.autoReturn() && bat > 0.001f) g.drawCenteredString(f, "LANDING: throttle down (S), nose level, wings level", cx, wy + 36, DIM);
        // bottom: key hints
        String key = DroneClient.EXIT.getTranslatedKeyMessage().getString();
        String hint = "[" + key + "] EXIT   [" + DroneClient.VIEW.getTranslatedKeyMessage().getString() + "] CHASE CAM" + switch (t) {
            case QUAD -> "   WASD move   SPACE/SHIFT up/down   LMB mark   SCROLL zoom";
            case FPV -> "   WASD fly where you look   SPACE/SHIFT up/down   LMB DETONATE";
            case UAV -> "   A/D bank   mouse pitch   W/S throttle";
        };
        g.drawCenteredString(f, hint, cx, h - m - 12, DIM);
        RenderSystem.disableBlend();
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float v, int col) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0x99000000);
        g.fill(x, y, x + Math.round(w * Mth.clamp(v, 0, 1)), y + h, col);
    }

    private static void reticle(GuiGraphics g, DroneType t, int cx, int cy, int h, DroneEntity d) {
        int c = 0xDDE6FFE9, gap = Math.max(4, h / 90), len = Math.max(8, h / 40);
        switch (t) {
            case QUAD -> {
                g.fill(cx - gap - len, cy, cx - gap, cy + 1, c); g.fill(cx + gap, cy, cx + gap + len, cy + 1, c);
                g.fill(cx, cy - gap - len, cx + 1, cy - gap, c); g.fill(cx, cy + gap, cx + 1, cy + gap + len, c);
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFF4030);
            }
            case FPV -> {
                int r = Math.max(10, h / 30);
                g.fill(cx - r, cy - r, cx - r + 5, cy - r + 1, c); g.fill(cx - r, cy - r, cx - r + 1, cy - r + 5, c);
                g.fill(cx + r - 4, cy - r, cx + r + 1, cy - r + 1, c); g.fill(cx + r, cy - r, cx + r + 1, cy - r + 5, c);
                g.fill(cx - r, cy + r, cx - r + 5, cy + r + 1, c); g.fill(cx - r, cy + r - 4, cx - r + 1, cy + r + 1, c);
                g.fill(cx + r - 4, cy + r, cx + r + 1, cy + r + 1, c); g.fill(cx + r, cy + r - 4, cx + r + 1, cy + r + 1, c);
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFF4030);
            }
            case UAV -> {
                // fixed boresight: wings + nose dot (the world horizon already banks with the camera)
                g.fill(cx - gap * 6, cy, cx - gap * 2, cy + 1, c); g.fill(cx + gap * 2, cy, cx + gap * 6, cy + 1, c);
                g.fill(cx - gap * 2, cy, cx - gap * 2 + 1, cy + 4, c); g.fill(cx + gap * 2, cy, cx + gap * 2 + 1, cy + 4, c);
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, c);
            }
        }
    }

    /** analog video static: grows as the signal fades */
    private static void drawNoise(GuiGraphics g, int w, int h, float n) {
        if (n < 0.03f) return;
        RandomSource r = RandomSource.create(DroneClient.tick * 7919L + 13);
        int dots = (int) (n * 520) + 10;
        for (int i = 0; i < dots; i++) {
            int x = r.nextInt(w), y = r.nextInt(h), ww = 1 + r.nextInt(2 + (int) (n * 24)), hh = 1 + r.nextInt(2);
            int a = (int) ((0.15f + r.nextFloat() * 0.5f) * n * 255);
            int v = 150 + r.nextInt(106);
            g.fill(x, y, x + ww, y + hh, (a << 24) | (v << 16) | (v << 8) | v);
        }
        int bands = 1 + (int) (n * 5);
        for (int i = 0; i < bands; i++) {
            int y = r.nextInt(h), bh = 2 + r.nextInt(2 + (int) (n * 14));
            g.fill(0, y, w, y + bh, ((int) (n * 70) << 24) | 0xC8D8E8);
            int off = (int) ((r.nextFloat() - 0.5f) * n * 80);
            g.fill(Math.max(0, off), y + bh, w, y + bh + 1, ((int) (n * 110) << 24) | 0x40FFA0);
        }
        if (r.nextFloat() < n * 0.35f) g.fill(0, 0, w, h, ((int) (n * 40) << 24) | 0xDDDDDD);
        if (n > 0.85f) g.fill(0, 0, w, h, ((int) ((n - 0.85f) * 6 * 255) << 24));
    }
}
