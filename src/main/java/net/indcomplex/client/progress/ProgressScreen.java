/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.progress;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.progress.ProgressNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Company level, goals and customers. Every row is two lines; the list scrolls. */
public class ProgressScreen extends Screen {
    private static final String[] TABS = {"Company", "Marks", "Research", "Goals", "Customers"};
    private static final int[] TIER_COLOR = {0xFFCD8B52, 0xFFD8DEE6, 0xFFF2C94C, 0xFF9BE7F5};
    private static final int ROW = 24;

    private record Row(String title, String sub, int color, int bar, String button, Runnable press, String button2, Runnable press2) {}

    private CompoundTag data = new CompoundTag();
    private final List<Row> rows = new ArrayList<>();
    private int tab, scroll, left, top, w, h;

    public ProgressScreen() { super(Component.literal("Progress")); }

    public void apply(CompoundTag t) {
        if (t.getString("tab").equals("marks")) { tab = 1; scroll = 0; }
        if (t.getString("tab").equals("research")) { tab = 2; scroll = 0; }
        data = t; if (minecraft != null) rebuildWidgets(); }

    private static void act(String action, int id, String goal) { PacketDistributor.sendToServer(new ProgressNet.Act(action, id, goal)); }

    private static Row text(String title, String sub, int color) { return new Row(title, sub, color, -1, null, null, null, null); }

    private void fill() {
        rows.clear();
        if (tab == 0) {
            rows.add(text("Level " + data.getInt("level") + ": " + data.getString("levelName"), data.getString("totals"), 0xFFFFFFFF));
            ListTag needs = data.getList("needs", 10);
            if (needs.isEmpty()) rows.add(text("Top level reached.", "", 0xFF86EFAC));
            else rows.add(text("Next: " + data.getString("next"), "Levels are a record of your shop. Nothing is locked behind them.", 0xFFFCD34D));
            for (int i = 0; i < needs.size(); i++) {
                CompoundTag n = needs.getCompound(i);
                rows.add(text((n.getBoolean("ok") ? "[x] " : "[ ] ") + n.getString("text"), "", n.getBoolean("ok") ? 0xFF86EFAC : 0xFFD1D5DB));
            }
        } else if (tab == 1 || tab == 2) {
            ListTag list = data.getList(tab == 1 ? "marks" : "research", 10);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag x = list.getCompound(i);
                String a = x.getString("a"), g = x.getString("g"), a2 = x.getString("a2"), g2 = x.getString("g2");
                rows.add(new Row(x.getString("title"), x.getString("sub"), x.getInt("color"), -1,
                        x.contains("b") ? x.getString("b") : null, () -> act(a, 0, g), x.contains("b2") ? x.getString("b2") : null, () -> act(a2, 0, g2)));
            }
        } else if (tab == 3) {
            ListTag goals = data.getList("goals", 10);
            for (boolean done : new boolean[] {true, false})
                for (int i = 0; i < goals.size(); i++) {
                    CompoundTag g = goals.getCompound(i);
                    if (g.getBoolean("got") != done) continue;
                    String id = g.getString("id");
                    rows.add(new Row((done ? "[x] " : "[ ] ") + g.getString("name"), g.getString("hint"), done ? TIER_COLOR[g.getInt("tier") & 3] : 0xFF9CA3AF, -1,
                            done && !g.getBoolean("claimed") ? "Trophy" : null, () -> act("claim", 0, id), null, null));
                }
        } else {
            ListTag offers = data.getList("offers", 10), deals = data.getList("deals", 10), cust = data.getList("customers", 10);
            boolean commit = data.getBoolean("commit");
            for (int i = 0; i < offers.size(); i++) {
                CompoundTag o = offers.getCompound(i);
                int id = o.getInt("id");
                rows.add(new Row(o.getString("title"), "Offer: " + o.getString("terms"), 0xFFFCD34D, -1,
                        commit ? "Accept" : null, () -> act("accept", id, ""), commit ? "No" : null, () -> act("decline", id, "")));
            }
            for (int i = 0; i < deals.size(); i++) {
                CompoundTag o = deals.getCompound(i);
                int id = o.getInt("id");
                rows.add(new Row(o.getString("title"), o.getString("terms"), 0xFF93C5FD, -1, commit ? "Cancel" : null, () -> act("cancel", id, ""), null, null));
            }
            for (int i = 0; i < cust.size(); i++) {
                CompoundTag c = cust.getCompound(i);
                int next = c.getInt("next"), trust = c.getInt("trust");
                String sub = "Trust " + trust + (next > 0 ? " of " + next : "") + (c.getInt("bonus") > 0 ? ", +" + c.getInt("bonus") + "% on their orders" : "");
                rows.add(new Row(c.getString("name") + ": " + c.getString("level"), sub, 0xFFE5E7EB, next > 0 ? Math.min(100, trust * 100 / next) : -1, null, null, null, null));
            }
        }
    }

    private int[] heights = new int[0];
    private int room(Row r) { return w - 16 - (r.button() != null ? 54 : 0) - (r.button2() != null ? 30 : 0); }
    private int space() { return h - (data.getString("note").isEmpty() ? 60 : 68); }
    private int visible() { return Rows.fit(heights, scroll, space()); }
    private int maxScroll() { return Rows.maxScroll(heights, space()); }

    @Override protected void init() {
        w = Math.min(width - 16, 380);
        h = Math.min(height - 16, 240);
        left = (width - w) / 2;
        top = (height - h) / 2;
        fill();
        heights = new int[rows.size()];
        for (int i = 0; i < heights.length; i++) {
            Row r = rows.get(i);
            heights[i] = Math.max(ROW, 4 + 10 * (Rows.wrap(font, r.title(), room(r)).size() + Rows.wrap(font, r.sub(), room(r)).size()) + (r.bar() >= 0 ? 3 : 0));
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            addRenderableWidget(Button.builder(Component.literal(TABS[i]), b -> { tab = n; scroll = 0; rebuildWidgets(); })
                    .bounds(left + 6 + i * (w - 12) / TABS.length, top + 20, (w - 12) / TABS.length - 2, 18).build()).active = tab != i;
        }
        if (net.indcomplex.core.Lanes.on("careers")) net.indcomplex.client.prog3.CareerScreen.titleTabs(this::addRenderableWidget, left, top + 0, w, "");
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> TabletApps.home()).bounds(left + w - 52, top + 2, 46, 14).build());
        for (int i = 0, y0 = top + 44, n = visible(); i < n; y0 += heights[scroll + i], i++) {
            Row r = rows.get(scroll + i);
            int y = y0, x = left + w - 8;
            if (r.button2() != null) addRenderableWidget(Button.builder(Component.literal(r.button2()), b -> r.press2().run()).bounds(x -= 30, y + 3, 28, 16).build());
            if (r.button() != null) addRenderableWidget(Button.builder(Component.literal(r.button()), b -> r.press().run()).bounds(x - 52, y + 3, 50, 16).build());
        }
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int was = scroll;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy)));
        if (scroll != was) rebuildWidgets();
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(left, top, left + w, top + h, 0xF0141821);
        g.fill(left, top, left + w, top + 17, 0xFF4C1D95);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawString(font, title, left + 6, top + 5, 0xFFFFFFFF);
        for (int i = 0, y = top + 44, n = visible(); i < n; y += heights[scroll + i], i++) {
            Row r = rows.get(scroll + i);
            int end = Rows.draw(g, font, Rows.wrap(font, r.title(), room(r)), left + 8, y + 2, r.color());
            end = Rows.draw(g, font, Rows.wrap(font, r.sub(), room(r)), left + 8, end, 0xFF9CA3AF);
            if (r.bar() >= 0) {
                int by = y + heights[scroll + i] - 3;
                g.fill(left + 8, by, left + 108, by + 2, 0xFF374151);
                g.fill(left + 8, by, left + 8 + r.bar(), by + 2, 0xFF8B5CF6);
            }
        }
        String note = data.getString("note");
        if (!note.isEmpty()) {
            var lines = font.split(Component.literal(note), w - 16);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), left + 8, top + h - 20 + i * 10, 0xFFFCA5A5);
        }
        else if (maxScroll() > 0) g.drawString(font, "Scroll for more (" + (scroll + 1) + "-" + Math.min(rows.size(), scroll + visible()) + " of " + rows.size() + ")", left + 8, top + h - 13, 0xFF6B7280);
    }

    @Override public boolean isPauseScreen() { return false; }
}
