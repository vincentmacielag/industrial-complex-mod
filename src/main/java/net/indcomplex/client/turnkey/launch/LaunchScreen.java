/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.turnkey.launch;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.core.Reg;
import net.indcomplex.turnkey.launch.LaunchNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class LaunchScreen extends FitScreen {
    private static final int W = 420, H = 232, ROWS = 14;
    private static final String[] FRONTS = {"south", "west", "north", "east"};

    private CompoundTag state = new CompoundTag();
    private final CompoundTag pick = new CompoundTag();
    private int firm, ground, scroll;
    private boolean list;          // the equipment list instead of the order page
    private String message = "";   // the server's answer, over everything until closed

    LaunchScreen() {
        super(Component.translatable("turnkey.launch.title"));
        pick.putBoolean("equip", true);
        pick.putBoolean("gens", true);
        ask("open");
    }

    @Override public boolean isPauseScreen() { return false; }

    void show(CompoundTag t) {
        state = t;
        if (t.contains("firm")) pick.putString("firm", t.getString("firm"));
        if (t.getBoolean("on") && !t.getString("say").isEmpty()) message = t.getString("say");
        scroll = Math.min(scroll, Math.max(0, t.getList("items", Tag.TAG_COMPOUND).size() - ROWS));
        rebuildWidgets();
    }

    private void ask(String action) {
        CompoundTag d = pick.copy();
        d.putLong("shown", state.getLong("landPrice"));
        PacketDistributor.sendToServer(new LaunchNet.Req(action, d));
    }

    private void step(String key) { pick.putInt(key, pick.getInt(key) + 1); ask("open"); }
    private void flip(String key) { pick.putBoolean(key, !pick.getBoolean(key)); ask("open"); }

    private void button(int x, int y, int w, String label, Runnable run) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, 16).build());
    }

    @Override protected void init() {
        fit(W, H);
        if (net.indcomplex.core.Lanes.on("menus")) button((width + W) / 2 - 48, (height - H) / 2, 46, "Home", net.indcomplex.client.news.TabletApps::home);
        if (!state.getBoolean("on")) return;
        int left = (width - W) / 2, x = left + 8, y = (height - H) / 2;
        if (!message.isEmpty()) {
            button(left + W / 2 - 40, y + H - 30, 80, "OK", () -> { message = ""; rebuildWidgets(); });
            return;
        }
        if (list) {
            button(left + W / 2 - 40, y + H - 22, 80, "Back", () -> { list = false; rebuildWidgets(); });
            return;
        }
        button(x, y + 20, 196, "Look: " + state.getString("lookName") + " (" + (state.getInt("lookAt") + 1) + " of " + state.getInt("looks") + ")", () -> step("look"));
        button(x, y + 38, 196, state.getString("firmName") + " " + (state.getInt("firmPct") >= 0 ? "+" : "") + state.getInt("firmPct") + "% ("
                + (state.getInt("firmAt") + 1) + "/" + state.getList("firms", Tag.TAG_STRING).size() + ")", () -> {
            ListTag firms = state.getList("firms", Tag.TAG_STRING);
            if (!firms.isEmpty()) pick.putString("firm", firms.getString(++firm % firms.size()));
            ask("open");
        });
        button(x, y + 56, 196, "Gate faces " + FRONTS[pick.getInt("front") & 3], () -> step("front"));
        button(x, y + 74, 196, state.getInt("parcels") > 0 ? "Change land" : "Land: where you stand", () -> step("parcel"));
        button(x, y + 92, 196, "Equipment installed: " + (pick.getBoolean("equip") ? "yes" : "no"), () -> flip("equip"));
        button(x, y + 110, 196, "Turbine generators: " + (pick.getBoolean("equip") && pick.getBoolean("gens") ? "yes" : "no"), () -> flip("gens"));
        button(x, y + 128, 196, "Anvil pad now: " + (pick.getBoolean("anvil") ? "yes" : "no, keep the ground"), () -> flip("anvil"));
        button(x + 204, y + 124, 200, "Equipment list and prices", () -> { list = true; scroll = 0; rebuildWidgets(); });
        button(left + W - 108, y + 168, 100, "Order the site", () -> ask("order"));
        ListTag grounds = state.getList("grounds", Tag.TAG_COMPOUND);
        if (!grounds.isEmpty()) {
            CompoundTag g = grounds.getCompound(ground % grounds.size());
            if (grounds.size() > 1) button(x + 204, y + 193, 50, "Next", () -> { ground++; rebuildWidgets(); });
            button(left + W - 148, y + 193, 140, "Add the Anvil pad here", () -> { pick.putInt("site", g.getInt("site")); ask("anvil"); });
        }
    }

    private static String money(long v) { return "$" + String.format("%,d", v); }

    private void text(GuiGraphics g, String s, int x, int y, int w, int lines, int color) {
        var split = font.split(Component.literal(s), w);
        for (int i = 0; i < Math.min(lines, split.size()); i++) g.drawString(font, split.get(i), x, y + i * 9, color, false);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (!list) return super.wheel(mx, my, dx, dy);
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), state.getList("items", Tag.TAG_COMPOUND).size() - ROWS));
        return true;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0161B22);
        g.fill(x, y, x + W, y + 16, 0xFF26313F);
        g.drawString(font, title, x + 6, y + 4, 0xFFFFFF, false);
        if (!state.contains("on")) g.drawString(font, "Asking the builders...", x + 8, y + 26, 0xC0C8D0, false);
        else if (!state.getBoolean("on")) text(g, state.getString("say"), x + 8, y + 26, W - 16, 8, 0xFFD27F);
        else if (!message.isEmpty()) text(g, message, x + 20, y + 30, W - 40, 18, 0xFFD27F);
        else if (list) items(g, x, y);
        else page(g, x, y);
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    private void items(GuiGraphics g, int x, int y) {
        ListTag rows = state.getList("items", Tag.TAG_COMPOUND);
        g.drawString(font, "Item", x + 8, y + 22, 0x9FB3C8, false);
        g.drawString(font, "List price", x + 240, y + 22, 0x9FB3C8, false);
        g.drawString(font, "10% fee", x + 340, y + 22, 0x9FB3C8, false);
        if (rows.isEmpty()) g.drawString(font, "No equipment with this order: buildings only.", x + 8, y + 36, 0xC0C8D0, false);
        for (int i = scroll; i < rows.size() && i < scroll + ROWS; i++) {
            CompoundTag r = rows.getCompound(i);
            int row = y + 34 + (i - scroll) * 11;
            g.drawString(font, r.getInt("n") + " x " + r.getString("name"), x + 8, row, 0xFFFFFF, false);
            g.drawString(font, money(r.getLong("list")), x + 240, row, 0xFFFFFF, false);
            g.drawString(font, money(r.getLong("fee")), x + 340, row, 0xC0C8D0, false);
        }
        String foot = "Equipment with fee: " + money(state.getLong("equipment"))
                + (rows.size() > ROWS ? "   (mouse wheel: " + (scroll + 1) + " to " + Math.min(rows.size(), scroll + ROWS) + " of " + rows.size() + ")" : "");
        g.drawString(font, foot, x + 8, y + H - 36, 0x86EFAC, false);
    }

    private void page(GuiGraphics g, int x, int y) {
        g.blit(Reg.id(state.getString("site")), x + 212, y + 20, 0, 0, 200, 100, 200, 100);
        long land = state.getLong("landPrice"), built = state.getLong("buildings"), gear = state.getLong("equipment");
        text(g, state.contains("landNo") ? state.getString("landNo") : state.getString("land") + ". Land and equipment are paid now, buildings on Sites.",
                x + 8, y + 148, W - 16, 2, state.contains("landNo") ? 0xFF8A80 : 0x9FB3C8);
        g.drawString(font, "Land: " + (land > 0 ? money(land) : "yours already") + ", buildings about " + money(built), x + 8, y + 168, 0xFFFFFF, false);
        g.drawString(font, "Equipment " + money(gear) + ", total about " + money(land + built + gear), x + 8, y + 178, 0x86EFAC, false);
        ListTag grounds = state.getList("grounds", Tag.TAG_COMPOUND);
        if (grounds.isEmpty()) return;
        g.fill(x + 8, y + 189, x + W - 8, y + 190, 0xFF33475E);
        CompoundTag c = grounds.getCompound(ground % grounds.size());
        g.drawString(font, c.getString("name"), x + 8, y + 197, 0xFFFFFF, false);
        text(g, "Building " + money(state.getLong("anvilPrice")) + " plus site works, equipment " + money(c.getLong("equipment"))
                + (c.getBoolean("noYard") ? ". No turbines: the power yard is not standing." : ""), x + 8, y + 212, W - 16, 2, 0x9FB3C8);
    }
}
