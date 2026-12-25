/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.oil;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.oil.site.OilPlantNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public final class OilPlantScreen extends FitScreen {
    private static final int W = 400, H = 232;
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, AMBER = 0xFFFBBF24, BLUE = 0xFF9FE8FF;
    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private final List<Zone> zones = new ArrayList<>();
    private CompoundTag view = new CompoundTag();
    private boolean products;
    private int wait;
    private String say = "";

    public OilPlantScreen() { super(Component.literal("Refinery machines")); }

    void got(CompoundTag t) {
        view = t;
        if (!t.getString("say").isEmpty()) say = t.getString("say");
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++wait % 40 == 0) OilPlantClient.open(view.getString("plot"), false); }

    private void send(String action, CompoundTag d) {
        d.putString("plot", view.getString("plot"));
        PacketDistributor.sendToServer(new OilPlantNet.Act(action, d));
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (Zone z : zones) if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        return super.click(mx, my, b);
    }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable r) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, on ? (hov ? 0xFF27A064 : 0xFF1E7B4C) : (hov ? 0xFF3D5270 : 0xFF2C3A4E));
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
        zones.add(new Zone(x, y, w, h, r));
    }

    private void text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        g.drawString(font, font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + "..", x, y, colour, false);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        zones.clear();
        g.fill(0, 0, width, height, 0xAA000000);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fillGradient(x, y, x + W, y + H, 0xFF16263F, 0xFF0B1220);
        g.fill(x, y, x + W, y + 22, 0xFF0C1016);
        g.drawString(font, "Refinery machines", x + 8, y + 7, 0xFFFFD27F, false);
        button(g, mx, my, x + 150, y + 3, 56, 16, "Units", !products, () -> products = false);
        button(g, mx, my, x + 208, y + 3, 56, 16, "Products", products, () -> products = true);
        button(g, mx, my, x + W - 60, y + 3, 54, 16, "Back", false, () -> {
            minecraft.setScreen(new OilDeskScreen());
            CompoundTag d = new CompoundTag();
            d.putString("plot", view.getString("plot"));
            d.putBoolean("first", true);
            PacketDistributor.sendToServer(new net.indcomplex.oil.site.DeskNet.Act("open", d));
        });
        if (!view.contains("units")) {
            text(g, view.contains("say") ? "You own no oil plot yet." : "Loading...", x + 130, y + 100, 200, TEXT);
            return;
        }
        if (products) productPage(g, mx, my, x, y);
        else unitPage(g, mx, my, x, y);
        text(g, say, x + 8, y + H - 12, W - 16, BLUE);
    }

    private void unitPage(GuiGraphics g, int mx, int my, int x, int y) {
        ListTag units = view.getList("units", Tag.TAG_COMPOUND);
        for (int i = 0; i < units.size(); i++) {
            CompoundTag u = units.getCompound(i);
            int ry = y + 26 + i * 19;
            g.fill(x + 4, ry, x + W - 4, ry + 18, 0x60000000);
            int lamp = u.getInt("lamp");
            g.fill(x + 6, ry + 2, x + 10, ry + 16, lamp == 1 ? GREEN : lamp == 2 ? AMBER : lamp == 3 ? 0xFFF87171 : 0xFF55606E);
            boolean has = u.getBoolean("has");
            text(g, u.getString("name"), x + 14, ry + 1, 128, has ? TEXT : DIM);
            text(g, u.getString("flow"), x + 146, ry + 1, 150, DIM);
            text(g, u.getInt("rate") + "/h", x + 300, ry + 1, 40, DIM);
            text(g, u.getString("status"), x + 14, ry + 10, W - 66, lamp == 1 ? GREEN : lamp == 2 ? AMBER : DIM);
            if (has) button(g, mx, my, x + W - 46, ry + 2, 40, 14, u.getBoolean("off") ? "Off" : "On", !u.getBoolean("off"), () -> {
                CompoundTag d = new CompoundTag();
                d.putString("spot", u.getString("spot"));
                send("onoff", d);
            });
        }
    }

    private void productPage(GuiGraphics g, int mx, int my, int x, int y) {
        text(g, "Product", x + 8, y + 28, 70, DIM);
        text(g, "In tanks", x + 82, y + 28, 100, DIM);
        text(g, "Make until", x + 190, y + 28, 70, DIM);
        text(g, "Barrel it", x + 264, y + 28, 50, DIM);
        text(g, "Price", x + 320, y + 28, 36, DIM);
        text(g, "Depot", x + 362, y + 28, 34, DIM);
        ListTag stock = view.getList("stock", Tag.TAG_COMPOUND);
        for (int i = 0; i < stock.size(); i++) {
            CompoundTag s = stock.getCompound(i);
            int ry = y + 40 + i * 24, p = i;
            g.fill(x + 4, ry, x + W - 4, ry + 22, 0x60000000);
            g.fill(x + 6, ry + 3, x + 10, ry + 19, OilUnitModels.PRODUCT[i % OilUnitModels.PRODUCT.length] | 0xFF000000);
            text(g, s.getString("name"), x + 14, ry + 7, 64, TEXT);
            long cap = Math.max(1, s.getLong("cap"));
            g.fill(x + 82, ry + 5, x + 184, ry + 17, 0x90000000);
            g.fill(x + 82, ry + 5, x + 82 + (int) (102 * Math.min(cap, s.getLong("tank")) / cap), ry + 17, 0xFF8A6A3A);
            text(g, s.getLong("tank") + "/" + s.getLong("cap"), x + 85, ry + 7, 98, TEXT);
            int limit = s.getInt("limit");
            for (int k = -1; k <= 1; k += 2) {
                int dir = k;
                button(g, mx, my, x + (k < 0 ? 186 : 252), ry + 4, 14, 14, k < 0 ? "-" : "+", false, () -> {
                    CompoundTag d = new CompoundTag();
                    d.putInt("product", p);
                    d.putInt("dir", dir);
                    send("limit", d);
                });
            }
            String upTo = limit < 0 ? "All" : limit == 0 ? "Stop" : "" + limit;
            text(g, upTo, x + 226 - font.width(upTo) / 2, ry + 7, 50, limit == 0 ? AMBER : TEXT);
            button(g, mx, my, x + 270, ry + 4, 36, 14, s.getBoolean("barrel") ? "Yes" : "No", s.getBoolean("barrel"), () -> {
                CompoundTag d = new CompoundTag();
                d.putInt("product", p);
                send("barrel", d);
            });
            text(g, "$" + s.getLong("price"), x + 320, ry + 7, 38, GREEN);
            text(g, "" + (s.getInt("depot") + s.getInt("filler")), x + 362, ry + 7, 34, TEXT);
        }
        int ry = y + 164;
        text(g, view.getString("account") + ": $" + String.format("%,d", view.getLong("money")), x + 8, ry, 220, GREEN);
        text(g, String.format("Wages: $%,d a game day", view.getInt("wages")), x + 232, ry, 160, TEXT);
        text(g, "Sold today:", x + 8, ry + 12, 66, DIM);
        for (int i = 0; i < stock.size(); i++) {
            CompoundTag s = stock.getCompound(i);
            // three products on the first line, two on the second, each with its name
            text(g, s.getString("name") + " " + s.getInt("sold") + "/" + s.getInt("day"),
                    x + 76 + i % 3 * 106, ry + 12 + i / 3 * 10, 104, s.getInt("sold") >= s.getInt("day") ? AMBER : TEXT);
        }
        String last = view.getString("lastSale");
        if (!last.isEmpty()) text(g, "Last sale: " + last, x + 8, ry + 33, W - 16, DIM);
        String pipe = view.getString("pipeline");
        text(g, pipe.isEmpty() ? "Make until = tank level. Barrel it No = stays in the tank, not sold." : pipe, x + 8, ry + 43, W - 16, pipe.isEmpty() ? DIM : GREEN);
    }
}
