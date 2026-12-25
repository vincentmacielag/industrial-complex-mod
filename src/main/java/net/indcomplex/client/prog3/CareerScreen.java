/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.prog3;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.progress.Rows;
import net.indcomplex.prog3.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Consumer;

/** The Progress app's second set of tabs. Rows come ready from the server; two lines each, the list scrolls. */
public class CareerScreen extends Screen {
    private static final String[] LABELS = {"Skills", "Crew", "Rivals", "Loan", "Projects"};
    private static final int ROW = 24;
    private CompoundTag data = new CompoundTag();
    private int scroll, left, top, w, h;

    public CareerScreen() { super(Component.literal("Progress")); }

    public void apply(CompoundTag t) {
        if (!t.getString("tab").equals(data.getString("tab"))) scroll = 0;
        data = t;
        if (minecraft != null) rebuildWidgets();
    }

    private static void act(String tab, String action, String arg) { PacketDistributor.sendToServer(new Net.Act(tab, action, arg)); }

    /** The five buttons in the title bar, also on the version 1 screen. */
    public static void titleTabs(Consumer<Button> add, int left, int top, int w, String open) {
        int each = Math.min(52, (w - 112) / LABELS.length);
        for (int i = 0; i < LABELS.length; i++) {
            String tab = Net.TABS[i];
            Button b = Button.builder(Component.literal(LABELS[i]), x -> act(tab, "open", "")).bounds(left + 54 + i * each, top + 2, each - 1, 14).build();
            b.active = !tab.equals(open);
            add.accept(b);
        }
    }

    private ListTag rows() { return data.getList("rows", 10); }
    private int[] heights = new int[0];
    private int room(CompoundTag r) { return w - 16 - (r.contains("b1") ? 56 : 0) - (r.contains("b2") ? 56 : 0); }
    private int visible() { return Rows.fit(heights, scroll, h - 42); }
    private int maxScroll() { return Rows.maxScroll(heights, h - 42); }

    private void press(CompoundTag r, String n) { act(data.getString("tab"), r.getString("a" + n), r.getString("g" + n)); }

    @Override protected void init() {
        w = Math.min(width - 16, 380);
        h = Math.min(height - 16, 240);
        left = (width - w) / 2;
        top = (height - h) / 2;
        heights = new int[rows().size()];
        for (int i = 0; i < heights.length; i++) {
            CompoundTag r = rows().getCompound(i);
            heights[i] = Math.max(ROW, 4 + 10 * (Rows.wrap(font, r.getString("title"), room(r)).size() + Rows.wrap(font, r.getString("sub"), room(r)).size()) + (r.getInt("bar") >= 0 ? 3 : 0));
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        titleTabs(this::addRenderableWidget, left, top, w, data.getString("tab"));
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> TabletApps.home()).bounds(left + w - 46, top + 2, 42, 14).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> PacketDistributor.sendToServer(new net.indcomplex.progress.ProgressNet.Act("open", 0, "")))
                .bounds(left + 4, top + 2, 46, 14).build());
        for (int i = 0, y0 = top + 22, n0 = visible(); i < n0; y0 += heights[scroll + i], i++) {
            CompoundTag r = rows().getCompound(scroll + i);
            int y = y0, x = left + w - 8;
            for (String n : new String[] {"2", "1"}) {
                if (!r.contains("b" + n)) continue;
                x -= 56;
                addRenderableWidget(Button.builder(Component.literal(r.getString("b" + n)), b -> press(r, n)).bounds(x, y + 3, 54, 16).build());
            }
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
        g.fill(left, top, left + w, top + 18, 0xFF4C1D95);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        for (int i = 0, y = top + 22, n = visible(); i < n; y += heights[scroll + i], i++) {
            CompoundTag r = rows().getCompound(scroll + i);
            int end = Rows.draw(g, font, Rows.wrap(font, r.getString("title"), room(r)), left + 8, y + 2, r.getInt("color"));
            Rows.draw(g, font, Rows.wrap(font, r.getString("sub"), room(r)), left + 8, end, 0xFF9CA3AF);
            if (r.getInt("bar") >= 0) {
                int by = y + heights[scroll + i] - 3;
                g.fill(left + 8, by, left + 108, by + 2, 0xFF374151);
                g.fill(left + 8, by, left + 8 + Math.min(100, r.getInt("bar")), by + 2, 0xFF8B5CF6);
            }
        }
        String note = data.getString("note");
        if (!note.isEmpty()) {
            var lines = font.split(Component.literal(note), w - 16);
            g.drawString(font, lines.get(0), left + 8, top + h - 19, 0xFFFCA5A5);
            if (lines.size() > 1) g.drawString(font, lines.get(1), left + 8, top + h - 10, 0xFFFCA5A5);
        } else if (maxScroll() > 0) g.drawString(font, "Scroll for more (" + (scroll + 1) + "-" + Math.min(rows().size(), scroll + visible()) + " of " + rows().size() + ")", left + 8, top + h - 11, 0xFF6B7280);
    }

    @Override public boolean isPauseScreen() { return false; }
}
