/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.war;

import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** War Room: threats and standings, declare / accept / peace, surrender terms, repair bill, history. 340 x 220. */
public class WarScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 340, H = 220, ROWS = 6;
    private int x, y;
    private final net.indcomplex.client.news.Scroll list = new net.indcomplex.client.news.Scroll(), past = new net.indcomplex.client.news.Scroll();
    private boolean history;

    public WarScreen() { super(Component.literal("War Room")); }

    void refresh() { rebuildWidgets(); }

    private Button btn(String label, int bx, int by, int bw, Runnable r) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> r.run()).bounds(bx, by, bw, 16).build());
    }
    /** Sources worth a row: anything live first, then by how badly they dislike us. */
    private List<CompoundTag> rows() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : WarClient.data.getList("src", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        out.sort((a, b) -> Integer.compare(rank(a), rank(b)));
        return out;
    }
    private static int rank(CompoundTag c) {
        return c.getBoolean("war") ? -1000 : c.getBoolean("prop") ? -900 : c.getBoolean("threat") ? -500 + c.getInt("st") : c.getInt("st");
    }

    @Override protected void init() {
        fit(W, H);
        x = (width - W) / 2; y = (height - H) / 2;
        btn("Home", x + W - 52, y + 4, 48, TabletApps::home);
        btn(history ? "Threats" : "History", x + W - 104, y + 4, 50, () -> { history = !history; rebuildWidgets(); });
        CompoundTag d = WarClient.data;
        if (d.getCompound("camp").getBoolean("on")) btn("Country war", x + W - 178, y + 4, 72, () -> minecraft.setScreen(new CampaignScreen(this)));   // 043 war
        if (!d.getString("terms").isEmpty()) btn("Accept surrender", x + 8, y + H - 20, 100, () -> WarClient.send("surrender", ""));
        if (d.getLong("bill") > 0) btn("Pay repairs $" + String.format("%,d", d.getLong("bill")), x + 112, y + H - 20, 130, () -> WarClient.send("repair", ""));
        if (d.getLong("bill") == 0 && DamageScreen.data.getBoolean("on")) {
            int broken = DamageScreen.data.getInt("count") + d.getList("broken", Tag.TAG_COMPOUND).size();
            btn(broken > 0 ? "Damage (" + broken + ")" : "Damage", x + W - 98, y + H - 20, 90, () -> { minecraft.setScreen(new DamageScreen(this)); DamageScreen.send("open", "", 0); });
        }
        ListTag held = d.getList("held", Tag.TAG_COMPOUND);
        if (!held.isEmpty()) {
            int hx = d.getLong("bill") > 0 ? x + 246 : x + 112, hw = d.getLong("bill") > 0 ? 86 : 126;
            StringBuilder what = new StringBuilder("Held goods:");
            for (int i = 0; i < held.size() && i < 8; i++) what.append(' ').append(held.getCompound(i).getInt("c")).append("x ").append(held.getCompound(i).getString("n")).append(';');
            btn("Goods back $" + String.format("%,d", d.getLong("heldPrice")), hx, y + H - 20, hw, () -> WarClient.send("t_buy", ""))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(what.toString())));
        }
        if (history) return;
        List<CompoundTag> rows = rows();
        list.set(rows.size(), ROWS);
        for (int i = 0; i < ROWS && list.off + i < rows.size(); i++) {
            CompoundTag c = rows.get(list.off + i);
            String id = c.getString("id");
            int ry = y + 46 + i * 21;
            if (c.getBoolean("prop")) {
                btn("Accept", x + 190, ry, 44, () -> WarClient.send("accept", id));
                btn("Decline", x + 236, ry, 46, () -> WarClient.send("decline", id));
            } else if (c.getBoolean("declare")) btn("Declare war", x + 204, ry, 78, () -> WarClient.send("declare", id));
            long peace = c.getLong("peace");
            if (peace > 0) btn("Peace", x + 286, ry, 46, () -> WarClient.send("peace", id))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Pay $" + String.format("%,d", peace) + " for peace")));
        }
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(x, y, x + W, y + H, 0xF0101418);
        g.fill(x, y, x + W, y + 24, 0xFF3B1114);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        super.draw(g, mx, my, pt);
        CompoundTag d = WarClient.data;
        g.drawString(font, "War Room", x + 8, y + 8, 0xFFFFFFFF, false);
        g.drawString(font, fit(d.getString("record"), 90), x + 68, y + 8, 0xFF9CA3AF, false);
        String status = d.getBoolean("land") || d.getCompound("camp").getInt("stage") > 0 ? d.getString("status") : "No deed land: nobody can attack you.";
        g.drawString(font, fit(status, W - 16), x + 8, y + 30, 0xFFFBBF24, false);
        String terms = d.getString("terms");
        if (history) {
            ListTag h = d.getList("hist", Tag.TAG_STRING);
            if (h.isEmpty()) g.drawString(font, "No battles yet.", x + 8, y + 46, 0xFF9CA3AF, false);
            int room = ((terms.isEmpty() ? H - 22 : H - 42) - 44) / 11;
            for (int i = past.set(h.size(), room); i < h.size() && i < past.off + room; i++) g.drawString(font, fit(h.getString(i), W - 20), x + 8, y + 44 + (i - past.off) * 11, 0xFFE5E7EB, false);
            past.bar(g, x + W - 6, y + 44, room * 11 - 2);
        } else {
            List<CompoundTag> rows = rows();
            list.bar(g, x + W - 5, y + 46, ROWS * 21 - 5);
            for (int i = 0; i < ROWS && list.off + i < rows.size(); i++) {
                CompoundTag c = rows.get(list.off + i);
                int ry = y + 46 + i * 21, st = c.getInt("st");
                g.drawString(font, fit(c.getString("name"), 176), x + 8, ry, 0xFFFFFFFF, false);
                String note = c.getBoolean("war") ? "AT WAR" : c.getBoolean("prop") ? "wants war" : c.getLong("truce") > 0 ? "truce " + c.getLong("truce") + " d" : c.getBoolean("threat") ? "may raid you" : "";
                g.drawString(font, "standing " + st + (note.isEmpty() ? "" : "  " + note), x + 8, ry + 9, st <= -40 || c.getBoolean("threat") ? 0xFFF87171 : 0xFF9CA3AF, false);
            }
        }
        if (!terms.isEmpty()) {
            int ty = y + H - 40;
            for (var line : font.split(Component.literal(terms), W - 16)) { if (ty > y + H - 26) break; g.drawString(font, line, x + 8, ty, 0xFF86EFAC, false); ty += 10; }
        }
    }
    private String fit(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + ".."; }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (history) past.wheel(dy, 3); else { list.wheel(dy, 1); rebuildWidgets(); }
        return true;
    }
    @Override public boolean isPauseScreen() { return false; }
}
