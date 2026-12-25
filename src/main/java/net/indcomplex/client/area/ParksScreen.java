/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.area;

import net.indcomplex.area.Parks;
import net.indcomplex.landsale.LandNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class ParksScreen extends Screen {
    private static final int W = 300, H = 216;
    private CompoundTag data = new CompoundTag();
    private int page;

    public ParksScreen() { super(Component.literal("Industrial parks")); }

    public void apply(CompoundTag t) {
        data = t;
        if (minecraft != null) rebuildWidgets();
    }

    private ListTag parks() { return data.getList("parks", Tag.TAG_COMPOUND); }

    private static void send(String action, CompoundTag t) { PacketDistributor.sendToServer(new LandNet.Req(action, t)); }

    private void buy(String area, String plot, long price) {
        CompoundTag t = new CompoundTag();
        t.putString("area", area);
        t.putString("plot", plot);
        t.putLong("price", price);
        send("park_buy", t);
    }

    @Override protected void init() {
        int x = (width - W) / 2, y = (height - H) / 2;
        home();
        ListTag parks = parks();
        if (!parks.isEmpty()) {
            page = Math.floorMod(page, parks.size());
            CompoundTag park = parks.getCompound(page);
            ListTag plots = park.getList("plots", Tag.TAG_COMPOUND);
            String area = park.getString("area");
            long all = 0;
            for (int i = 0; i < plots.size(); i++) {
                CompoundTag e = plots.getCompound(i);
                if (!e.getString("owner").isEmpty()) continue;
                long price = e.getLong("price");
                all += price;
                addRenderableWidget(net.indcomplex.client.MenuUi.sure("Buy", "Sure?", x + W - 58, y + 34 + i * 22, 50, 18, () -> buy(area, e.getString("id"), price)));
            }
            long sum = all;
            addRenderableWidget(net.indcomplex.client.MenuUi.why(net.indcomplex.client.MenuUi.sure(sum > 0 ? "Buy all free: " + Parks.money(sum) : "All sold", "Press again: " + Parks.money(sum), x + 70, y + H - 26, 160, 18, () -> buy(area, "", sum)), sum > 0, "Every plot here has an owner."));
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); }).bounds(x + 8, y + 6, 20, 18).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); }).bounds(x + W - 28, y + 6, 20, 18).build());
        }
    }

    private void home() {
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> net.indcomplex.client.news.TabletApps.home()).bounds((width - W) / 2 + 8, (height - H) / 2 + H - 26, 56, 18).build());
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0101418);
        ListTag parks = parks();
        if (parks.isEmpty()) {
            g.drawCenteredString(font, "There are no industrial parks on this map.", width / 2, y + 90, 0xFFFFFFFF);
            return;
        }
        CompoundTag park = parks.getCompound(Math.floorMod(page, parks.size()));
        g.drawCenteredString(font, park.getString("name"), width / 2, y + 11, 0xFFFFFFFF);
        ListTag plots = park.getList("plots", Tag.TAG_COMPOUND);
        for (int i = 0; i < plots.size(); i++) {
            CompoundTag e = plots.getCompound(i);
            String owner = e.getString("owner");
            String line = "Plot " + (i + 1) + "  192x192 at " + e.getInt("x") + ", " + e.getInt("z");
            g.drawString(font, line, x + 8, y + 39 + i * 22, 0xFFE5E7EB);
            String right = owner.isEmpty() ? Parks.money(e.getLong("price")) : e.getBoolean("mine") ? "Yours" : "Sold";
            g.drawString(font, right, x + W - 64 - font.width(right), y + 39 + i * 22, owner.isEmpty() ? 0xFFA3E635 : 0xFF9CA3AF);
        }
        g.drawCenteredString(font, "Paying: " + data.getString("paying"), width / 2, y + H - 50, 0xFF9CA3AF);
        String say = data.getString("say");
        if (!say.isEmpty()) {
            int line = 0;
            for (var part : font.split(Component.literal(say), W - 16)) g.drawString(font, part, x + 8, y + H + 4 + 10 * line++, 0xFFFFFFFF);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
