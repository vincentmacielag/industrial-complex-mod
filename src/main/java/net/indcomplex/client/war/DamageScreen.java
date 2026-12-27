/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.war;

import net.indcomplex.war.Repair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class DamageScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 340, H = 220, ROWS = 5, ROW = 24, TOP = 40;
    static CompoundTag data = new CompoundTag();
    private final Screen back;
    private final net.indcomplex.client.news.Scroll list = new net.indcomplex.client.news.Scroll();
    private int x, y;

    DamageScreen(Screen back) { super(Component.literal("War damage")); this.back = back; }

    static void send(String action, String key, long value) { PacketDistributor.sendToServer(new Repair.Act(action, key, value)); }

    public static void state(CompoundTag t) {
        data = t;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DamageScreen s) s.rebuildWidgets();
        else if (t.getBoolean("open")) mc.setScreen(new DamageScreen(mc.screen));
        else if (mc.screen instanceof WarScreen w) w.refresh();
    }

    /** Walls first, then damaged machines. */
    private List<CompoundTag> rows() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : data.getList("rows", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        for (Tag t : data.getList("machines", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        return out;
    }
    private static String money(long n) { return "$" + String.format("%,d", n); }
    private static String limit(long n) { return n == 0 ? "off" : n == Long.MAX_VALUE ? "no limit" : money(n); }

    private Button btn(String label, int bx, int by, int bw, Runnable r) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> r.run()).bounds(bx, by, bw, 16).build());
    }
    private Button tip(Button b, String text) { b.setTooltip(Tooltip.create(Component.literal(text))); return b; }

    @Override protected void init() {
        fit(W, H);
        x = (width - W) / 2; y = (height - H) / 2;
        btn("Back", x + W - 52, y + 4, 48, this::onClose);
        if (!data.getBoolean("on")) return;
        List<CompoundTag> rows = rows();
        list.set(rows.size(), ROWS);
        for (int i = 0; i < ROWS && list.off + i < rows.size(); i++) {
            CompoundTag c = rows.get(list.off + i);
            int ry = y + TOP + i * ROW;
            long cost = c.getLong("cost");
            String key = c.getString("k");
            if (c.contains("pos")) btn("Fix " + money(cost), x + W - 92, ry + 3, 82, () -> send("machine", "", c.getLong("pos")));
            else if (c.getBoolean("held")) {
                tip(btn(money(cost), x + W - 112, ry + 3, 52, () -> send("row", key, cost)), "You changed this part. Press to repair it anyway.");
                tip(btn("Forget", x + W - 56, ry + 3, 46, () -> send("forget", key, 0)), "Take it off the list. Money already paid for it comes back.");
            } else btn("Repair " + money(cost), x + W - 102, ry + 3, 92, () -> send("row", key, cost));
        }
        long everything = data.contains("everythingTotal") ? data.getLong("everythingTotal") : data.getLong("total");
        boolean hasOpen = data.getList("rows", Tag.TAG_COMPOUND).stream().anyMatch(t -> !((CompoundTag) t).getBoolean("held"));
        boolean hasBroken = data.getInt("brokenCount") > 0 || !data.getList("machines", Tag.TAG_COMPOUND).isEmpty();
        if (everything > 0 || hasOpen || hasBroken)
            tip(btn("Repair all " + money(everything), x + 8, y + H - 22, 110, () -> send("everything", "", everything)),
                    "One-button repair: rebuilds all broken blocks and restores all damaged machines and buried storage.");
        tip(btn("By itself: " + limit(data.getLong("auto")), x + 122, y + H - 22, 112, () -> send("auto", "", 0)),
                "After a lost fight the builders start without asking if the bill is at most this.");
        tip(btn("Own blocks: " + (data.getBoolean("own") ? "on" : "off"), x + 238, y + H - 22, 94, () -> send("own", "", 0)),
                "On: matching fort blocks from your inventory or the containers on your land are used first and cost nothing. A new block is worth more than the repair saves, so use spares.");
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(x, y, x + W, y + H, 0xF0101418);
        g.fill(x, y, x + W, y + 24, 0xFF3B1114);
        for (int i = 0; i < ROWS && list.off + i < rows().size(); i++) g.fill(x + 4, y + TOP + i * ROW, x + W - 7, y + TOP + i * ROW + ROW - 2, 0xFF1B2128);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        super.draw(g, mx, my, pt);
        g.drawString(font, "War damage", x + 8, y + 8, 0xFFFFFFFF, false);
        if (!data.getBoolean("on")) { g.drawString(font, "War damage is turned off on this server.", x + 8, y + 34, 0xFF9CA3AF, false); return; }
        List<CompoundTag> rows = rows();
        String msg = data.getString("msg");
        int queued = data.getInt("queued"), guards = data.getInt("guards");
        String head = !msg.isEmpty() ? msg : queued > 0 ? (data.getBoolean("fight") ? "Paid: " + queued + " blocks wait until the fight is over." : "Paid, building: " + queued + " blocks left.")
                : "A repair costs less than a new block.";
        g.drawString(font, fit(head, W - 16), x + 8, y + 29, msg.isEmpty() ? 0xFFFBBF24 : 0xFFF87171, false);
        if (rows.isEmpty()) g.drawString(font, queued > 0 ? "Nothing else is waiting for you." : "Nothing is broken.", x + 8, y + TOP + 8, 0xFF9CA3AF, false);
        list.bar(g, x + W - 5, y + TOP, ROWS * ROW - 4);
        for (int i = 0; i < ROWS && list.off + i < rows.size(); i++) {
            CompoundTag c = rows.get(list.off + i);
            int ry = y + TOP + i * ROW;
            g.drawString(font, fit(c.getString("t"), W - 126), x + 8, ry + 2, 0xFFFFFFFF, false);
            String sub = c.contains("pos") ? "Machine stands still until fixed"
                    : c.getBoolean("held") ? c.getInt("n") + " blocks. You changed this part."
                    : c.getInt("n") + " blocks (new " + money(c.getLong("new")) + ")  " + c.getString("who");
            g.drawString(font, fit(sub, W - 126), x + 8, ry + 12, c.getBoolean("held") ? 0xFFFBBF24 : 0xFF9CA3AF, false);
        }
        if (guards > 0) g.drawString(font, fit(guards + (guards == 1 ? " guard is" : " guards are") + " waiting at your Barracks.", W - 16), x + 8, y + H - 34, 0xFF86EFAC, false);
    }
    private String fit(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + ".."; }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) { list.wheel(dy, 1); rebuildWidgets(); return true; }
    @Override public void onClose() { minecraft.setScreen(back); if (back instanceof WarScreen) WarClient.send("open", ""); }
    @Override public boolean isPauseScreen() { return false; }
}
