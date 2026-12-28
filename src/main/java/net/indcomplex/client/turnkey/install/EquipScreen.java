/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.install;

import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.install.InstallNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

public final class EquipScreen extends FitScreen {
    private static final int W = 420, H = 234, LEFT = 120, TOP = 57, BOTTOM = H - 24;
    private final BuyUi ui = new BuyUi();
    private final net.minecraft.client.gui.screens.Screen prev;
    private CompoundTag page = new CompoundTag();
    private final String first;
    private boolean gens = true;
    private int scroll, side, ticks, content;
    private String tip = "", say = "";
    /** the card whose button was pressed last: a refusal is shown on it */
    private String last = "";

    private String focus = "", framed = "";

    private EquipScreen(String key) { super(Component.literal("Equipment")); first = key; prev = Minecraft.getInstance().screen; }
    public static void open(String key, String spot) {
        EquipScreen s = new EquipScreen(key);
        s.focus = spot;
        Minecraft.getInstance().setScreen(s);
    }

    public static void open(String key) {
        Minecraft.getInstance().setScreen(new EquipScreen(key));
    }

    @Override protected void init() { fit(W, H); ask("open", new CompoundTag()); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0xAA000000); }
    @Override public void tick() { if (++ticks % 40 == 0) ask("refresh", new CompoundTag()); }

    private void ask(String action, CompoundTag d) {
        if (!d.contains("key")) d.putString("key", page.contains("key") ? page.getString("key") : page.contains("asked") ? page.getString("asked") : first);
        d.putBoolean("gens", gens);
        PacketDistributor.sendToServer(new InstallNet.Req(action, d));
    }
    void got(CompoundTag t) {
        if (!t.getString("key").equals(page.getString("key"))) {
            scroll = 0;
            if (page.contains("key")) { say = ""; last = ""; framed = ""; ui.forget(); }
        }
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
        page = t;
    }

    private static String money(long v) { return Money.fmt(v); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        tip = "";
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        ui.button(g, font, x + 4, y + 3, 44, 13, "< Back", true, TXT, mx, my, () -> {
            if (prev != null) Minecraft.getInstance().setScreen(prev);
            else net.indcomplex.client.news.TabletApps.home();
        });
        g.drawString(font, cut(font, "Equipment: bought and installed for you", W - 138), x + 52, y + 5, TXT, false);
        ui.button(g, font, x + W - 80, y + 3, 36, 13, "Home", true, TXT, mx, my, net.indcomplex.client.news.TabletApps::home);
        ui.button(g, font, x + W - 40, y + 3, 36, 13, "Close", true, TXT, mx, my, this::onClose);
        ListTag list = page.getList("list", Tag.TAG_COMPOUND);
        if (list.isEmpty()) g.drawString(font, !page.contains("on") ? "Asking the builders..." : "No building of yours has places for equipment yet.", x + 8, y + 26, DIM, false);
        side = Math.max(0, Math.min(side, list.size() - 12));
        for (int i = side; i < list.size() && i < side + 12; i++) {
            CompoundTag c = list.getCompound(i);
            String key = c.getString("key");
            boolean here = key.equals(page.getString("key"));
            int ry = y + 19 + (i - side) * 16;
            ui.button(g, font, x + 4, ry, LEFT, 15, c.getString("label"), true, here ? 0xFFFFFFFF : DIM, mx, my,
                    () -> { CompoundTag d = new CompoundTag(); d.putString("key", key); ask("open", d); });
            if (here) g.fill(x + 4, ry, x + 6, ry + 15, ACC);
        }
        if (page.contains("label")) right(g, x + LEFT + 8, y, W - LEFT - 14, mx, my);
        text(g, font, say, x + 6, y + H - 20, W - 12, 2, ACC);
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 220), mx, my);
    }

    private void right(GuiGraphics g, int x, int y, int w, int mx, int my) {
        g.drawString(font, cut(font, page.getString("label"), w - 118), x, y + 22, 0xFFFFD27F, false);
        ui.button(g, font, x + w - 114, y + 18, 114, 15, (gens ? "[x]" : "[ ]") + " Own generators", true, TXT, mx, my,
                () -> { gens = !gens; ui.forget(); ask("refresh", new CompoundTag()); });
        String power = page.getString("power");
        int told = text(g, font, power.isEmpty() ? "Without own generators the site runs on the town grid." : "Power: " + power, x, y + 36, w, 4, DIM);

        int top = Math.max(y + TOP, y + 38 + told), end = y + BOTTOM, shown = end - top;
        scroll = Math.max(0, Math.min(scroll, content - shown));
        int row = top - scroll;
        clip(g, x, top, x + w, end);
        ui.clip(top, end);
        boolean inside = my >= top && my < end;
        int want = -1;
        boolean on = page.getBoolean("on");
        if (page.contains("why")) for (var l : font.split(Component.literal(page.getString("why")), w)) { g.drawString(font, l, x, row, WARN, false); row += 10; }
        String off = on ? "" : "The equipment service is switched off.";
        for (Tag t : page.getList("packs", Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) t;
            int n = p.getInt("n");
            String set = p.getString("set");
            long total = p.getLong("list") + p.getLong("fee");
            int left = p.getInt("left");
            String sub = left > 0 ? n + " fit, " + left + " have no free spot and are not charged." : n == 0 ? "Nothing left to buy." : "Everything this building needs: " + n + " items.";
            row = card(g, x, row, w, p.getString("label") + " package", sub, "pack:" + set, n == 0 && left == 0 ? "Complete" : "Buy all", n == 0 ? 0 : total,
                    n == 0 ? "" : off, on && n > 0, p.getLong("list"), p.getLong("fee"), inside, mx, my,
                    () -> { CompoundTag d = new CompoundTag(); d.putString("set", set); d.putLong("shown", total); ask("pack", d); });
        }
        for (Tag t : page.getList("spots", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            String state = s.getString("state"), id = s.getString("id"), why = s.getString("why");
            String name = s.getString("name") + (s.getBoolean("needed") && s.getBoolean("inset") ? " (" + s.getString("set") + ")" : "");
            long price = s.getLong("price"), fee = s.getLong("fee");
            int from = row;
            if (id.equals(focus)) want = row + scroll - top;
            Runnable buy = () -> { CompoundTag d = new CompoundTag(); d.putString("spot", id); d.putLong("shown", price + fee); ask("buy", d); };
            switch (state) {
                case "filled" -> row = card(g, x, row, w, name, "Installed.", "spot:" + id, "Installed", 0, "", false, 0, 0, inside, mx, my, buy);
                case "ordered" -> {
                    g.fill(x, row, x + w, row + 28, PANEL);
                    g.drawString(font, cut(font, name, w - 90), x + 6, row + 4, TXT, false);
                    g.drawString(font, cut(font, why.isEmpty() ? "Paid, waiting to be installed." : why, w - 90), x + 6, row + 15, ACC, false);
                    ui.button(g, font, x + w - 78, row + 5, 72, 17, "Refund", true, TXT, mx, my, () -> {
                        CompoundTag d = new CompoundTag(); d.putInt("line", s.getInt("line")); last = ""; ask("refund", d);
                    });
                    row += 30;
                }
                case "blocked" -> row = card(g, x, row, w, name, why, "spot:" + id, "Buy", price + fee, "Something stands in its spot.", false, price, fee, inside, mx, my, buy);
                case "no free place" -> row = card(g, x, row, w, name, "", "spot:" + id, "Buy", price + fee, why.isEmpty() ? "No free place in this building." : why, false, price, fee, inside, mx, my, buy);
                default -> row = card(g, x, row, w, name, (s.getBoolean("needed") ? "" : "Optional. ") + "One, set up by a crew.", "spot:" + id, "Buy", price + fee, off, on, price, fee, inside, mx, my, buy);
            }
            if (id.equals(framed)) g.renderOutline(x, from, w, 28, ACC);
        }
        ui.unclip();
        g.disableScissor();
        content = row - (top - scroll);
        if (want >= 0) { scroll = want; framed = focus; focus = ""; }
        if (content > shown) {
            int th = Math.max(10, shown * shown / content);
            int ty = top + (shown - th) * Math.min(scroll, content - shown) / (content - shown);
            g.fill(x + w + 1, ty, x + w + 3, ty + th, 0xFF5A6A80);
        }
    }

    /** One thing to buy: name, one line under it, the full price and one button. Returns where the next card starts. */
    private int card(GuiGraphics g, int x, int y, int w, String name, String sub, String key, String label, long total, String why,
            boolean on, long list, long fee, boolean inside, int mx, int my, Runnable run) {
        if (on && key.equals(last) && !say.isEmpty() && !say.startsWith("Bought")) why = say;
        String line = why.isEmpty() ? sub : why;
        g.fill(x, y, x + w, y + 28, PANEL);
        String cost = total > 0 ? money(total) : "";
        int cw = font.width(cost);
        g.drawString(font, cut(font, name, w - 100 - cw), x + 6, y + 4, TXT, false);
        g.drawString(font, cost, x + w - 90 - cw, y + 4, GOOD, false);
        g.drawString(font, cut(font, line, w - 90), x + 6, y + 15, why.isEmpty() ? label.equals("Installed") ? GOOD : DIM : WARN, false);
        ui.buy(g, font, x + w - 84, y + 5, 80, 17, label, key, total, on, mx, my, () -> { last = key; say = ""; run.run(); });
        if (inside && mx >= x && mx < x + w - 86 && my >= y && my < y + 28) {
            if (total > 0) tip = money(list) + " for the items + " + money(fee) + " installation = " + money(total) + ".";
            if (font.width(line) > w - 90) tip = (tip.isEmpty() ? "" : tip + " ") + line;
        }
        return y + 30;
    }

    @Override protected boolean click(double mx, double my, int b) {
        return b == 0 && ui.click(mx, my) || super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (mx < (width - W) / 2 + LEFT + 6) side = Math.max(0, side - (int) Math.signum(dy));
        else scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy) * 16, content - (BOTTOM - TOP)));
        return true;
    }
}
