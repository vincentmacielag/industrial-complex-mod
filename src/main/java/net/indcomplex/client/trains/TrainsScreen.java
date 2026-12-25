/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.trains;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.rail.TrainsNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The Trains app: pick a station, see its next 6 departures, buy a ticket, set a reminder, set a waypoint to the nearest station. Dark Tablet look, 400x234 (smaller windows: scaled). */
public class TrainsScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 400, H = 234, TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, GO = 0xFF1E7B4C, GO_HI = 0xFF27A064;
    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private final List<Zone> zones = new ArrayList<>();
    private CompoundTag st = new CompoundTag();
    private String status = "";
    private int px, py;
    private final net.indcomplex.client.news.Scroll stations = new net.indcomplex.client.news.Scroll(), departures = new net.indcomplex.client.news.Scroll();

    public TrainsScreen() { super(Component.literal("Trains")); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public boolean keyPressed(int key, int sc, int mod) { if (key == 256) { TabletApps.home(); return true; } return super.keyPressed(key, sc, mod); }

    public void apply(CompoundTag t) { st = t; String m = t.getString("msg"); if (!m.isEmpty()) status = m; }

    private void act(String a, CompoundTag t) { PacketDistributor.sendToServer(new TrainsNet.Act(a, t)); }

    @Override
    protected void draw(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        g.fill(px - 2, py - 2, px + W + 2, py + H + 2, 0xFF0B1018);
        g.fill(px, py, px + W, py + H, 0xFF141B26);
        g.fill(px, py, px + W, py + 24, 0xFF1D2838);
        g.drawString(font, "Trains", px + 10, py + 8, AMBER, false);
        int clk = (int) st.getDouble("clk");
        g.drawString(font, String.format("%02d:%02d", clk / 60 % 24, clk % 60), px + W - 38, py + 8, TEXT, false);
        button(g, mx, my, px + W - 92, py + 4, 46, 16, "Home", false, TabletApps::home);
        ListTag ss = st.getList("stations", Tag.TAG_COMPOUND);
        if (ss.isEmpty()) { g.drawString(font, "No train stations yet.", px + 14, py + 40, DIM, false); return; }
        int sel = st.getInt("sel");
        // station list on the left
        int y = py + 30;
        g.drawString(font, "Stations", px + 10, y, DIM, false); y += 12;
        int fitS = (H - 26 - 42) / 18;
        for (int i = stations.set(ss.size(), fitS); i < ss.size() && i < stations.off + fitS; i++) {
            CompoundTag c = ss.getCompound(i); int id = c.getInt("id");
            boolean on = id == sel;
            int yy = y;
            g.fill(px + 8, y, px + 138, y + 16, on ? 0xFF2F4468 : (inside(mx, my, px + 8, y, 130, 16) ? 0xFF243246 : 0xFF1B2636));
            g.drawString(font, font.plainSubstrByWidth(c.getString("name"), 124), px + 12, y + 4, on ? TEXT : DIM, false);
            CompoundTag a = new CompoundTag(); a.putInt("st", id);
            zones.add(new Zone(px + 8, yy, 130, 16, () -> act("open", a)));
            y += 18;
        }
        stations.bar(g, px + 141, py + 42, fitS * 18 - 2);
        // nearest station waypoint
        CompoundTag near = nearest(ss);
        if (near != null) button(g, mx, my, px + 8, py + H - 22, 130, 16, "Waypoint: nearest station", false, () -> {
            RealtyClient.setWaypoint(new BlockPos(near.getInt("x"), near.getInt("y"), near.getInt("z")), near.getString("name"));
            status = "Waypoint set to " + near.getString("name") + ".";
        });
        // departures on the right
        int rx = px + 148;
        CompoundTag selC = null; for (int i = 0; i < ss.size(); i++) if (ss.getCompound(i).getInt("id") == sel) selC = ss.getCompound(i);
        g.drawString(font, selC == null ? "" : "Departures from " + selC.getString("name"), rx, py + 30, TEXT, false);
        g.drawString(font, "Time", rx, py + 44, DIM, false); g.drawString(font, "To", rx + 36, py + 44, DIM, false); g.drawString(font, "Status", rx + 130, py + 44, DIM, false);
        ListTag rows = st.getList("rows", Tag.TAG_COMPOUND);
        int ry = py + 56;
        for (int i = departures.set(rows.size(), 6); i < rows.size() && i < departures.off + 6; i++) {
            CompoundTag r = rows.getCompound(i);
            g.fill(rx - 3, ry - 2, px + W - 6, ry + 23, i % 2 == 0 ? 0xFF1A2332 : 0xFF161E2B);
            int col = switch (r.getInt("col")) { case 1 -> GREEN; case 2 -> RED; default -> AMBER; };
            g.drawString(font, r.getString("t"), rx, ry + 2, AMBER, false);
            g.drawString(font, font.plainSubstrByWidth((r.getBoolean("f") ? "Freight: " : "") + r.getString("dest"), 92), rx + 36, ry + 2, TEXT, false);
            g.drawString(font, r.getString("status"), rx + 130, ry + 2, col, false);
            int lineId = r.getInt("line"), k = r.getInt("k");
            if (!r.getBoolean("f") && r.getInt("price") > 0) button(g, mx, my, rx, ry + 11, 70, 11, "Ticket $" + r.getInt("price"), true, () -> { CompoundTag a = new CompoundTag(); a.putInt("st", sel); a.putInt("line", lineId); act("buy", a); });
            button(g, mx, my, rx + 76, ry + 11, 70, 11, r.getBoolean("rem") ? "Reminder on" : "Remind me", false, () -> { CompoundTag a = new CompoundTag(); a.putInt("st", sel); a.putInt("line", lineId); a.putInt("k", k); act("remind", a); });
            ry += 27;
        }
        departures.bar(g, px + W - 5, py + 54, 6 * 27 - 4);
        if (!status.isEmpty()) g.drawString(font, font.plainSubstrByWidth(status, W - 160), rx, py + H - 14, GREEN, false);
    }

    private CompoundTag nearest(ListTag ss) {
        if (minecraft == null || minecraft.player == null) return null;
        CompoundTag best = null; double bd = 1e18;
        for (int i = 0; i < ss.size(); i++) { CompoundTag c = ss.getCompound(i); double d = Math.hypot(c.getInt("x") - minecraft.player.getX(), c.getInt("z") - minecraft.player.getZ()); if (d < bd) { bd = d; best = c; } }
        return best;
    }
    private boolean inside(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, Runnable r) {
        boolean hi = inside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, go ? (hi ? GO_HI : GO) : (hi ? BTN_HI : BTN));
        g.drawString(font, font.plainSubstrByWidth(label, w - 4), x + 4, y + (h - 8) / 2 + 1, TEXT, false);
        zones.add(new Zone(x, y, w, h, r));
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) { (mx < px + 146 ? stations : departures).wheel(dy, 1); return true; }
    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (int i = zones.size() - 1; i >= 0; i--) { Zone z = zones.get(i); if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; } }
        return super.click(mx, my, b);
    }
}
