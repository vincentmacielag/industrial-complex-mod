/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo;

import net.indcomplex.cargo.DeskSnapshot;
import net.indcomplex.cargo.SeaLanes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * The map tab: the nations map with ports, yards, airports, bays, and one dot per vehicle. Dots move by the clock between
 * the two places of a trip. Square view; wheel zooms, drag moves. Only the things in the snapshot are used.
 */
final class DeskMap {
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");
    private static final double ORG = net.indcomplex.map.NationMap.ORG, SPAN = net.indcomplex.map.NationMap.N * net.indcomplex.map.NationMap.CELL;
    private static int texW = -2, texH;
    private double cx, cz, zoom = 1;
    private int x0, y0, size = 1;

    /** A thing under the pointer: title and one sentence. */
    record Hover(String title, String detail) {}

    private static void loadTexture() {
        if (texW != -2) return;
        texW = -1;
        try {
            var res = Minecraft.getInstance().getResourceManager().getResource(TEX);
            if (res.isPresent()) try (var in = res.get().open(); var img = com.mojang.blaze3d.platform.NativeImage.read(in)) { texW = img.getWidth(); texH = img.getHeight(); }
        } catch (Exception ignored) {}
    }

    boolean inside(double mx, double my) { return mx >= x0 && mx < x0 + size && my >= y0 && my < y0 + size; }
    private void clamp() {
        zoom = Math.max(1, Math.min(16, zoom));
        double h = SPAN / zoom / 2;
        cx = Math.max(ORG + h, Math.min(ORG + SPAN - h, cx));
        cz = Math.max(ORG + h, Math.min(ORG + SPAN - h, cz));
    }
    void wheel(double dy) { zoom *= dy > 0 ? 1.5 : 1 / 1.5; clamp(); }
    void drag(double dx, double dy) { cx -= dx * SPAN / zoom / size; cz -= dy * SPAN / zoom / size; clamp(); }
    void all() { zoom = 1; clamp(); }
    void me() {
        var p = Minecraft.getInstance().player;
        if (p != null) { cx = p.getX(); cz = p.getZ(); zoom = Math.max(zoom, 4); clamp(); }
    }

    private int sx(double wx) { return x0 + (int) Math.round((wx - (cx - SPAN / zoom / 2)) / (SPAN / zoom) * size); }
    private int sy(double wz) { return y0 + (int) Math.round((wz - (cz - SPAN / zoom / 2)) / (SPAN / zoom) * size); }

    private static DeskSnapshot.PlaceRow place(DeskSnapshot s, String id) {
        for (DeskSnapshot.PlaceRow p : s.places()) if (p.id().equals(id)) return p;
        return null;
    }

    /** Where a trip is now, or null when the screen does not know the places. */
    private static double[] position(DeskSnapshot s, DeskSnapshot.JobRow j, long now) {
        DeskSnapshot.PlaceRow a = place(s, j.from()), b = place(s, j.to());
        if (a == null || b == null) return null;
        double f = Math.max(0, Math.min(1, (now - j.stepStart()) / (double) Math.max(1, j.stepEnd() - j.stepStart())));
        return switch (j.step()) {
            case "TRAVEL", "RETURN" -> {
                List<int[]> path = a.type().equals("PORT") && b.type().equals("PORT") ? new ArrayList<>(SeaLanes.path(a.id(), b.id())) : new ArrayList<>();
                if (path.size() < 2) path = List.of(new int[]{a.x(), a.z()}, new int[]{b.x(), b.z()});
                yield SeaLanes.point(path, j.step().equals("RETURN") ? 1 - f : f);
            }
            case "POSITION", "LOAD" -> new double[]{a.x(), a.z()};
            default -> new double[]{b.x(), b.z()};
        };
    }

    private static int colour(String type) {
        return type.equals("PORT") ? 0xFF38BDF8 : type.equals("YARD") ? 0xFFD6A15C : type.equals("AIRPORT") ? 0xFFE5E7EB : type.equals("MINE") ? 0xFFF97316 : 0xFF4ADE80;
    }

    private void dot(GuiGraphics g, int x, int y, int r, int col) {
        g.fill(x - r - 1, y - r - 1, x + r + 2, y + r + 2, 0xFF000000);
        g.fill(x - r, y - r, x + r + 1, y + r + 1, col);
    }

    Hover draw(GuiGraphics g, Font font, DeskSnapshot s, int x, int y, int side, int mx, int my) {
        loadTexture();
        x0 = x; y0 = y; size = Math.max(1, side);
        if (cx == 0 && cz == 0) { cx = ORG + SPAN / 2; cz = ORG + SPAN / 2; }
        clamp();
        double view = SPAN / zoom;
        if (texW > 0) {
            int u = (int) Math.round((cx - view / 2 - ORG) / SPAN * texW), v = (int) Math.round((cz - view / 2 - ORG) / SPAN * texH);
            int uw = Math.max(1, (int) Math.round(view / SPAN * texW)), vh = Math.max(1, (int) Math.round(view / SPAN * texH));
            g.blit(TEX, x, y, size, size, Math.max(0, Math.min(texW - uw, u)), Math.max(0, Math.min(texH - vh, v)), uw, vh, texW, texH);
        } else g.fill(x, y, x + size, y + size, 0xFF1E293B);
        net.indcomplex.client.map.MapData.poll();   // maptrue: the roads that stand (the picture has none)
        net.indcomplex.client.map.MapPen.roads(g, size / view, x - (cx - view / 2) * size / view, y - (cz - view / 2) * size / view, x, y, x + size, y + size);
        Hover hover = null;
        if (inside(sx(0), sy(0))) {
            dot(g, sx(0), sy(0), 2, 0xFFFDE047);
            if (Math.abs(mx - sx(0)) <= 4 && Math.abs(my - sy(0)) <= 4) hover = new Hover("Spawn", "Industrial Exchange");
        }
        for (DeskSnapshot.PlaceRow p : s.places()) {
            int px = sx(p.x()), py = sy(p.z());
            if (!inside(px, py)) continue;
            int r = p.type().equals("YARD") ? 1 : 2;
            dot(g, px, py, r, p.open() ? colour(p.type()) : 0xFF6B7280);
            if (p.own()) g.renderOutline(px - 5, py - 5, 11, 11, 0xFF4ADE80);
            if (Math.abs(mx - px) <= 4 && Math.abs(my - py) <= 4)
                hover = new Hover(p.name(), !p.open() ? p.why() : p.own() ? "Your own berth or stand" : p.type().equals("YARD") ? "Company loads start here"
                        : p.type().equals("PORT") ? "Sea port" : p.type().equals("AIRPORT") ? "Cargo airport" : p.type().equals("MINE") ? "Your ore warehouse" : "Loading Bay");
        }
        long now = Minecraft.getInstance().level == null ? s.time() : Minecraft.getInstance().level.getGameTime();
        for (DeskSnapshot.JobRow j : s.jobs()) {
            double[] at = position(s, j, now);
            if (at == null) continue;
            int px = sx(at[0]), py = sy(at[1]);
            if (!inside(px, py)) continue;
            dot(g, px, py, 2, 0xFFFBBF24);
            if (Math.abs(mx - px) <= 5 && Math.abs(my - py) <= 5) hover = new Hover(DeskScreen.vehicleName(s, j), j.status());
        }
        for (DeskSnapshot.VehicleRow v : s.vehicles()) {
            if (v.job() != 0) continue;
            DeskSnapshot.PlaceRow p = place(s, v.place());
            if (p == null) continue;
            int px = sx(p.x()) + 5, py = sy(p.z()) - 5;
            if (!inside(px, py)) continue;
            dot(g, px, py, 1, 0xFFF472B6);
            if (Math.abs(mx - px) <= 3 && Math.abs(my - py) <= 3) hover = new Hover(v.name(), v.status());
        }
        var me = Minecraft.getInstance().player;
        if (me != null && inside(sx(me.getX()), sy(me.getZ()))) dot(g, sx(me.getX()), sy(me.getZ()), 1, 0xFFFF4444);
        return hover;
    }
}
