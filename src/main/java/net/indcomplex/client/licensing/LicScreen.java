/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.licensing;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.licensing.Licensing;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Tablet "Licenses" page: what you hold, what each nation charges, and where you are. */
public final class LicScreen extends Screen {
    private CompoundTag st = new CompoundTag();
    private int scroll;
    private final net.indcomplex.client.news.Scroll bar = new net.indcomplex.client.news.Scroll();
    private record Hit(int x, int y, int w, int h, Runnable r) {}
    private final List<Hit> hits = new ArrayList<>();
    private int top, bottom;

    public LicScreen() { super(Component.literal("Licenses")); }
    private String msg = "";
    public void apply(CompoundTag t) { st = t; if (!t.getString("msg").isEmpty()) msg = t.getString("msg"); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { TabletApps.home(); }
    private void send(String a, String arg) { PacketDistributor.sendToServer(new Licensing.ActPayload(a, arg)); }

    @Override public boolean mouseClicked(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) { Hit h = hits.get(i); if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h && my >= top && my < bottom) { h.r.run(); return true; } }
        return super.mouseClicked(mx, my, b);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) (sy * 14)); return true; }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, String label, boolean on, Runnable r) {
        boolean hov = on && mx >= x && mx < x + w && my >= y && my < y + 12 && my >= top && my < bottom;
        g.fill(x, y, x + w, y + 12, !on ? 0xFF222A36 : hov ? 0xFF3FA05A : 0xFF2E7D46);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 2, on ? 0xFFFFFFFF : 0xFF6A7484, false);
        if (on) hits.add(new Hit(x, y, w, 12, r));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        renderBackground(g, mx, my, pt);
        int pw = Math.min(430, width - 6), ph = Math.min(262, height - 6), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "LICENSES", px + 6, py + 3, 0xFFE8B84A, false);
        g.drawString(font, "$" + st.getLong("balance"), px + 70, py + 3, 0xFF6BD68A, false);
        int ml = msg.isEmpty() ? 0 : Math.min(3, font.split(Component.literal(msg), pw - 12).size());
        top = py + 16; bottom = py + ph - 4 - (ml > 0 ? ml * 10 + 3 : 0);
        if (ml > 0) { int yy = bottom + 2, n = 0; g.fill(px + 3, bottom, px + pw - 3, py + ph - 2, 0xFF0C1016);
            for (var line : font.split(Component.literal(msg), pw - 12)) { if (n++ >= ml) break; g.drawString(font, line, px + 6, yy, 0xFFE8B84A, false); yy += 10; } }
        g.drawString(font, "Home", px + pw - 30, py + 3, 0xFFFFFFFF, false);
        hits.add(new Hit(px + pw - 34, py, 34, 14, this::onClose));
        if (st.isEmpty()) { g.drawString(font, "Loading...", px + 8, top + 6, 0xFF8892A0, false); return; }
        String here = st.getString("here");
        g.enableScissor(px, top, px + pw, bottom);
        int y = top + 4 - scroll;
        String intro = "Gun parts, guns and ammo can only be made with the license of the nation the machine stands in. Apply while you are inside that nation (standing 0+, not wanted). You are in: " + (here.isEmpty() ? "no nation (lawless: no license needed)" : here);
        for (var line : font.split(Component.literal(intro), pw - 16)) { g.drawString(font, line, px + 6, y, 0xFFB8C4D4, false); y += 10; }
        y += 4;
        var ns = st.getList("nations", Tag.TAG_COMPOUND);
        for (int i = 0; i < ns.size(); i++) {
            CompoundTag n = ns.getCompound(i); String id = n.getString("id"); boolean here1 = id.equals(here);
            g.fill(px + 4, y - 2, px + pw - 4, y + 26, here1 ? 0xFF1E3A2A : 0xFF111A2A);
            g.drawString(font, n.getString("name") + (here1 ? "  (you are here)" : ""), px + 8, y, 0xFFFFFFFF, false);
            g.drawString(font, "standing " + n.getInt("st"), px + pw - 70, y, n.getInt("st") >= 0 ? 0xFF6BD68A : 0xFFE06060, false);
            int by = y + 12;
            g.drawString(font, "Firearms $" + n.getLong("pf"), px + 8, by + 2, 0xFFE8B84A, false);
            if (n.getBoolean("hf")) g.drawString(font, "HELD", px + 120, by + 2, 0xFF6BD68A, false);
            else button(g, mx, my, px + 120, by, 40, "Buy", true, () -> send("buy", "firearms:" + id));
            g.drawString(font, "Ammunition $" + n.getLong("pa"), px + 190, by + 2, 0xFFE8B84A, false);
            if (n.getBoolean("ha")) g.drawString(font, "HELD", px + 320, by + 2, 0xFF6BD68A, false);
            else button(g, mx, my, px + 320, by, 40, "Buy", true, () -> send("buy", "ammo:" + id));
            y += 32;
        }
        g.disableScissor();
        bar.off = scroll; scroll = bar.set(y + scroll - top, bottom - top); bar.bar(g, px + pw - 3, top, bottom - top);
    }
}
