/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.core.Reg;
import net.indcomplex.naval.FleetSale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** "Ships for sale" at the harbor master: paginated catalog with bloc filters, ship artwork or tactical card, price, who pays and why it does not work. */
public final class FleetScreen extends Screen {
    private CompoundTag st;
    private String sure = "";   // the ship whose button was pressed once
    private int page = 0;       // 2 ships per page; page 0 always starts with FFG_W & DDG_W when bloc == 0
    private int bloc = 0;       // 0 = All, 1 = US Navy, 2 = Europe, 3 = East
    private static final String[] BLOC_LABEL = {"All", "US Navy", "Europe", "East"};
    private static final String[] BLOC_KEY = {"", "US", "EUROPE", "EAST"};
    private record Hit(int x, int y, int w, int h, Runnable r) {}
    private final List<Hit> hits = new ArrayList<>();

    private FleetScreen(CompoundTag t) { super(Component.literal("Ships for sale")); st = t; }
    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof FleetScreen s) { s.st = t; s.sure = ""; } else mc.setScreen(new FleetScreen(t));
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean mouseClicked(double mx, double my, int b) {
        for (Hit h : List.copyOf(hits)) if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) { h.r.run(); return true; }
        return super.mouseClicked(mx, my, b);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int pages = Math.max(1, (filtered().size() + 1) / 2);
        if (sy < 0 && page + 1 < pages) { page++; sure = ""; return true; }
        if (sy > 0 && page > 0) { page--; sure = ""; return true; }
        return super.mouseScrolled(mx, my, sx, sy);
    }
    /** Test runs: presses button n of the page (0 = close, 1..2 = buy buttons on current page). */
    public void press(int n) { if (n < hits.size()) hits.get(n).r.run(); }
    private static String money(long v) { return String.format(java.util.Locale.ROOT, "$%,d", v); }
    private int text(GuiGraphics g, String s, int x, int y, int w, int max, int colour) {
        for (var line : font.split(Component.literal(s), w)) { if (max-- <= 0) break; g.drawString(font, line, x, y, colour, false); y += 10; }
        return y;
    }
    private List<CompoundTag> filtered() {
        ListTag all = st.getList("ships", Tag.TAG_COMPOUND);
        List<CompoundTag> out = new ArrayList<>();
        String want = BLOC_KEY[bloc];
        for (int i = 0; i < all.size(); i++) {
            CompoundTag s = all.getCompound(i);
            if (want.isEmpty() || want.equals(s.getString("bloc"))) out.add(s);
        }
        return out;
    }
    private static int blocAccent(String b) {
        return "US".equals(b) ? 0xFF3A78D8 : "EUROPE".equals(b) ? 0xFF2E9A68 : 0xFFC0483A;
    }
    private static String blocTag(String b) {
        return "US".equals(b) ? "US NAVY" : "EUROPE".equals(b) ? "EUROPE" : "EASTERN";
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        renderBackground(g, mx, my, pt);
        int pw = Math.min(444, width - 6), ph = Math.min(266, height - 6), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "SHIPS FOR SALE", px + 6, py + 3, 0xFFE8B84A, false);
        String pay = st.getString("payer") + ": " + money(st.getLong("balance"));
        g.drawString(font, pay, px + pw - 40 - font.width(pay), py + 3, 0xFF6BD68A, false);
        g.drawString(font, "Close", px + pw - 32, py + 3, 0xFFFFFFFF, false);
        hits.add(new Hit(px + pw - 36, py, 36, 14, this::onClose)); // index 0 = Close (test contract)

        List<CompoundTag> ships = filtered();
        int pages = Math.max(1, (ships.size() + 1) / 2);
        if (page >= pages) page = pages - 1;
        if (page < 0) page = 0;

        int barY = py + 16;
        int cardY = py + 30;
        int cw = (pw - 12) / 2, iw = cw - 8, ih = Math.min(iw * 352 / 640, ph - 156), bottom = cardY + ih + 90;
        int start = page * 2;
        for (int slot = 0; slot < 2 && start + slot < ships.size(); slot++) {
            CompoundTag s = ships.get(start + slot);
            int x = px + 4 + slot * (cw + 4), y = cardY;
            g.fill(x, y, x + cw, bottom, 0xFF111A2A);
            String id = s.getString("id"), b = s.getString("bloc");
            int acc = blocAccent(b);
            g.fill(x, y, x + cw, y + 2, acc);
            int w = Math.min(iw, ih * 640 / 352);
            ResourceLocation tex = Reg.id("textures/gui/ships/" + id + ".png");
            boolean hasImg = minecraft != null && minecraft.getResourceManager().getResource(tex).isPresent();
            if (hasImg) {
                g.blit(tex, x + (cw - w) / 2, y + 4, w, ih, 0, 0, 640, 352, 640, 352);
            } else {
                int bx = x + 4, by = y + 4, bw = cw - 8, bh = ih;
                g.fillGradient(bx, by, bx + bw, by + bh, 0xFF0E1D33, 0xFF08101C);
                g.renderOutline(bx, by, bw, bh, acc);
                // Tactical hull silhouette strip + key specs
                int sy = by + bh / 2 + 4;
                g.fill(bx + 18, sy, bx + bw - 14, sy + 7, 0xFF283C58);
                g.fill(bx + 44, sy - 11, bx + bw - 48, sy, 0xFF364E70);
                g.fill(bx + bw / 2 - 4, sy - 20, bx + bw / 2 + 4, sy - 11, 0xFF4A6890);
                g.fill(bx + 4, sy + 7, bx + bw - 4, sy + 9, 0xFF1D4A78);
                g.drawString(font, blocTag(b), bx + 5, by + 4, acc, false);
                if (s.contains("radar")) {
                    String rad = "Radar " + s.getInt("radar") + "m";
                    g.drawString(font, rad, bx + bw - 5 - font.width(rad), by + 4, 0xFF8FD0A8, false);
                }
                if (s.contains("stealth") && s.getFloat("stealth") < 0.78f) {
                    g.drawString(font, "STEALTH", bx + 5, by + bh - 12, 0xFF60D0FF, false);
                }
            }
            if (hasImg && !b.isEmpty()) {
                g.fill(x + 5, y + 5, x + 9 + font.width(blocTag(b)), y + 15, 0xC00A101A);
                g.drawString(font, blocTag(b), x + 7, y + 6, acc, false);
            }
            y += ih + 7;
            g.drawString(font, s.getString("name"), x + 4, y, 0xFFFFFFFF, false);
            String p = money(s.getLong("price"));
            g.drawString(font, p, x + cw - 4 - font.width(p), y, 0xFFE8B84A, false);
            y = text(g, s.getString("size"), x + 4, y + 11, cw - 8, 2, 0xFF8FA3BC);
            text(g, s.getString("text"), x + 4, y, cw - 8, 2, 0xFFB8C4D4);
            String why = s.getString("why");
            y = bottom - 30;
            if (!why.isEmpty()) { text(g, why, x + 4, y, cw - 8, 3, 0xFFE07A6A); continue; }
            boolean ask = sure.equals(id), hov = mx >= x + 4 && mx < x + cw - 4 && my >= y + 10 && my < y + 26;
            g.fill(x + 4, y + 10, x + cw - 4, y + 26, ask ? 0xFFB07A20 : hov ? 0xFF3FA05A : 0xFF2E7D46);
            g.drawCenteredString(font, ask ? "Click again to pay " + p : "Buy", x + cw / 2, y + 14, 0xFFFFFFFF);
            hits.add(new Hit(x + 4, y + 10, cw - 8, 16, () -> { if (!sure.equals(id)) sure = id; else { sure = ""; PacketDistributor.sendToServer(new FleetSale.BuyPayload(id, s.getLong("price"))); } }));
        }

        // Bloc filter tabs + pagination (added after ship Buy hits so hits[0..2] stay Close/Buy1/Buy2 for checks)
        int tx = px + 4;
        for (int i = 0; i < BLOC_LABEL.length; i++) {
            int bi = i;
            String lbl = BLOC_LABEL[i];
            int bw = font.width(lbl) + 10;
            boolean sel = bloc == i, hov = mx >= tx && mx < tx + bw && my >= barY && my < barY + 12;
            g.fill(tx, barY, tx + bw, barY + 12, sel ? 0xFF2E5C94 : hov ? 0xFF243A5C : 0xFF131D2E);
            g.drawCenteredString(font, lbl, tx + bw / 2, barY + 2, sel ? 0xFFFFFFFF : 0xFFB8C4D4);
            hits.add(new Hit(tx, barY, bw, 12, () -> { bloc = bi; page = 0; sure = ""; }));
            tx += bw + 3;
        }
        String pg = (page + 1) + " / " + pages + " (" + ships.size() + ")";
        int nx = px + pw - 4;
        int nextW = 34, prevW = 34;
        boolean canNext = page + 1 < pages, canPrev = page > 0;
        g.fill(nx - nextW, barY, nx, barY + 12, canNext ? 0xFF243C60 : 0xFF141B28);
        g.drawCenteredString(font, "Next>", nx - nextW / 2, barY + 2, canNext ? 0xFFFFFFFF : 0xFF556070);
        if (canNext) hits.add(new Hit(nx - nextW, barY, nextW, 12, () -> { page++; sure = ""; }));
        int pgW = font.width(pg) + 8;
        g.drawCenteredString(font, pg, nx - nextW - pgW / 2, barY + 2, 0xFFE8B84A);
        int prevX = nx - nextW - pgW - prevW;
        g.fill(prevX, barY, prevX + prevW, barY + 12, canPrev ? 0xFF243C60 : 0xFF141B28);
        g.drawCenteredString(font, "<Prev", prevX + prevW / 2, barY + 2, canPrev ? 0xFFFFFFFF : 0xFF556070);
        if (canPrev) hits.add(new Hit(prevX, barY, prevW, 12, () -> { page--; sure = ""; }));

        int y = bottom + 4;
        if (!st.getString("msg").isEmpty()) y = text(g, st.getString("msg"), px + 6, y, pw - 12, 2, 0xFFE8B84A);
        var mine = st.getList("mine", Tag.TAG_COMPOUND);
        for (int i = 0; i < mine.size() && y < py + ph - 10; i++, y += 10) g.drawString(font, "Yours: " + mine.getCompound(i).getString("s"), px + 6, y, 0xFFB8C4D4, false);
        if (mine.isEmpty() && y < py + ph - 10) text(g, "She is delivered to deep water near this harbor. Right-click her to take the wheel, sneak and right-click to go on deck.", px + 6, y, pw - 12, 2, 0xFF8892A0);
    }
}
