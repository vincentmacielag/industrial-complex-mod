/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.war;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

public class CampaignScreen extends FitScreen {
    private static final int W = 340, H = 220, ROWS = 6;
    private static final int GREY = 0xFF9CA3AF, WHITE = 0xFFFFFFFF, RED = 0xFFF87171, GREEN = 0xFF86EFAC, GOLD = 0xFFFBBF24;
    private final Screen back;
    private final Scroll list = new Scroll();
    private int x, y, tab;
    private String sure = "";
    private long got;

    public CampaignScreen(Screen back) { super(Component.literal("Country war")); this.back = back; got = System.currentTimeMillis(); }
    void refresh() { got = System.currentTimeMillis(); rebuildWidgets(); }

    private static CompoundTag d() { return WarClient.data.getCompound("camp"); }
    private static String money(long v) { return (v < 0 ? "-$" : "$") + String.format("%,d", Math.abs(v)); }
    private Button btn(String label, int bx, int by, int bw, String tip, Runnable r) {
        Button b = Button.builder(Component.literal(label), q -> r.run()).bounds(bx, by, bw, 16).build();
        if (!tip.isEmpty()) b.setTooltip(Tooltip.create(Component.literal(tip)));
        return addRenderableWidget(b);
    }

    @Override protected void init() {
        fit(W, H);
        x = (width - W) / 2; y = (height - H) / 2;
        CompoundTag t = d();
        int stage = t.getInt("stage");
        btn("Back", x + W - 52, y + 4, 48, "", () -> minecraft.setScreen(back));
        if (stage == 4) {
            String[] n = {"War", "Log", "Treaty"};
            for (int i = 0; i < 3; i++) { int k = i; btn(n[i], x + 126 + i * 52, y + 4, 50, "", () -> { tab = k; list.off = 0; rebuildWidgets(); }).active = tab != i; }
        }
        long[] fix = t.getLongArray("fix");
        if (fix.length == 2 && fix[0] > 0 && !(stage == 4 && tab == 2)) btn("Repair everything " + money(fix[1]), x + W - 158, y + H - 20, 150, fix[0] + " machines and wall blocks are broken", () -> WarClient.send("c_fix", ""));
        if (stage == 0) {
            ListTag ns = t.getList("nations", Tag.TAG_COMPOUND);
            list.set(ns.size(), ROWS);
            for (int i = 0; i < ROWS && list.off + i < ns.size(); i++) {
                CompoundTag n = ns.getCompound(list.off + i);
                String id = n.getString("id"), no = n.getString("no");
                Button b = btn(sure.equals(id) ? "Really? War!" : "Declare war", x + W - 90, y + 86 + i * 18, 78, no.isEmpty() ? "They and their friends will hate you. The war ends by treaty." : no, () -> {
                    if (sure.equals(id)) { sure = ""; WarClient.send("c_war", id); } else { sure = id; rebuildWidgets(); }
                });
                b.active = no.isEmpty();
            }
        } else if (stage < 4) {
            int by = y + 128;
            btn("Pay " + money(t.getLong("pay")), x + 8, by, 104, "They leave you alone for 7 days", () -> WarClient.send("c_pay", ""));
            btn("Stop the arms", x + 118, by, 104, "You sell no arms to their enemies for " + t.getInt("stopDays") + " days. Breaking it brings strikes at once.", () -> WarClient.send("c_stop", ""));
            btn("Stay out", x + 228, by, 104, "You stay out of their country for " + t.getInt("leaveDays") + " days. Breaking it brings strikes at once.", () -> WarClient.send("c_leave", ""));
        } else if (tab == 0) {
            String no = t.getString("fight");
            btn("Call them out", x + 8, y + H - 20, 100, no.isEmpty() ? "Their forces come to meet you where you are" : no, () -> WarClient.send("c_fight", "")).active = no.isEmpty();
        } else if (tab == 2) {
            int[] k = t.getIntArray("tally");
            if (t.contains("offer")) {
                btn("Sign", x + W - 104, y + 44, 46, "Sign their offer", () -> WarClient.send("c_sign", ""));
                btn("Refuse", x + W - 56, y + 44, 48, "", () -> WarClient.send("c_refuse", ""));
            }
            int by = y + 84;
            btn("-", x + 180, by, 20, "Less from you, more from them", () -> WarClient.send("c_draft", "less"));
            btn("+", x + 202, by, 20, "More from you", () -> WarClient.send("c_draft", "more"));
            btn("What they want", x + 228, by, 104, "Sets the sum they would sign for", () -> WarClient.send("c_draft", "ask"));
            btn("Change", x + 228, by + 18, 104, "", () -> WarClient.send("c_draft", "stop"));
            btn("Change", x + 228, by + 36, 104, k.length > 7 && k[7] > 0 ? "" : "You hold no prisoners", () -> WarClient.send("c_draft", "free")).active = k.length > 7 && k[7] > 0;
            btn("Change", x + 228, by + 54, 104, k.length > 8 && k[8] > 0 ? "" : "You lost no ship", () -> WarClient.send("c_draft", "gear")).active = k.length > 8 && k[8] > 0;
            btn("Change", x + 228, by + 72, 104, "", () -> WarClient.send("c_draft", "days"));
            btn("Offer this treaty", x + W - 128, y + H - 20, 120, "", () -> WarClient.send("c_send", "")).active = t.getBoolean("signs");
        }
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(x, y, x + W, y + H, 0xF0101418);
        g.fill(x, y, x + W, y + 24, 0xFF3B1114);
    }
    private void text(GuiGraphics g, String s, int tx, int ty, int w, int c) { g.drawString(font, font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + "..", tx, ty, c, false); }
    private int wrap(GuiGraphics g, String s, int tx, int ty, int w, int c) {
        for (var l : font.split(Component.literal(s), w)) { g.drawString(font, l, tx, ty, c, false); ty += 10; }
        return ty;
    }
    private void row(GuiGraphics g, String a, String b, int ry, int c) { text(g, a, x + 8, ry, 80, GREY); text(g, b, x + 92, ry, W - 104, c); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        super.draw(g, mx, my, pt);
        CompoundTag t = d();
        int stage = t.getInt("stage"), cy = y + 30;
        text(g, stage == 4 ? "War: " + t.getString("short") : "Country war", x + 8, y + 8, stage == 4 ? 114 : 200, WHITE);
        if (!t.getBoolean("on")) { text(g, "Switched off on this server.", x + 8, cy, W - 16, GREY); return; }
        long[] w = t.getLongArray("worth"); int[] f = t.getIntArray("fleet");
        if (w.length < 7 || f.length < 5) return;
        if (stage == 0) {
            cy = wrap(g, "Can a country attack you? " + t.getString("mayWhy"), x + 8, cy, W - 16, t.getBoolean("may") ? GOLD : GREEN);
            ListTag p = t.getList("pledges", Tag.TAG_STRING);
            text(g, "You own " + money(w[5]) + "  |  Warships " + f[0] + " of " + f[3] + ", combat aircraft " + f[1] + " of " + f[4], x + 8, y + 52, W - 16, WHITE);
            StringBuilder s = new StringBuilder();
            for (Tag q : t.getList("sites", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) q; if (s.length() < 200) s.append(s.isEmpty() ? "" : ", ").append(c.getString("n")).append(' ').append(c.getInt("a")); }
            text(g, p.isEmpty() ? s.isEmpty() ? "You have no site with land of your own." : "Defence (needs " + t.getInt("need") + "): " + s : p.getString((int) (System.currentTimeMillis() / 4000 % p.size())), x + 8, y + 63, W - 16, p.isEmpty() ? GREY : GOLD);
            g.fill(x + 8, y + 76, x + W - 8, y + 77, 0xFF374151);
            ListTag ns = t.getList("nations", Tag.TAG_COMPOUND);
            for (int i = 0; i < ROWS && list.off + i < ns.size(); i++) {
                CompoundTag n = ns.getCompound(list.off + i); int ry = y + 90 + i * 18; String a = n.getString("a");
                text(g, n.getString("n"), x + 8, ry, 62, WHITE);
                text(g, "standing " + n.getInt("st"), x + 72, ry, 66, n.getInt("st") <= -40 ? RED : GREY);
                text(g, a, x + 138, ry, 110, n.getBoolean("bad") ? RED : GREEN);
            }
            list.bar(g, x + W - 6, y + 86, ROWS * 18 - 2);
            if (mx > x && mx < x + W - 8 && my > y + 28 && my < y + 74)
                g.renderTooltip(font, java.util.List.of(line("Money", w[0]), line("Your part of companies", w[1]), line("Land, sale value", w[2]), line("Machines", w[3]), line("Vehicles and ships", w[4]), line("A country needs a target of", w[6])), java.util.Optional.empty(), mx, my);
            return;
        }
        if (stage < 4) {
            long left = Math.max(0, t.getInt("left") - (System.currentTimeMillis() - got) / 1000);
            String when = String.format("%d:%02d", left / 60, left % 60);
            text(g, t.getString("enemy"), x + 8, cy, W - 16, WHITE);
            text(g, stage == 1 ? "WARNING. Their terms follow in " + when : stage == 2 ? "ULTIMATUM. Your answer within " + when : "STRIKES. You held " + t.getInt("held") + ", they hit " + t.getInt("lost"), x + 8, cy + 13, W - 16, stage == 1 ? GOLD : RED);
            cy = wrap(g, "Why: " + t.getString("why") + ".", x + 8, cy + 28, W - 16, GREY);
            cy = wrap(g, stage == 3 ? "They hit one site at a time, always with a warning first. Hold two strikes and they stop. After " + t.getInt("strikes") + " it is over anyway. You can still settle:"
                    : "Choose one of three ways out. Do nothing and they strike your defended sites, one at a time, each with a warning. Time only runs while you are online.", x + 8, cy + 2, W - 16, WHITE);
            wrap(g, stage == 1 ? "Paying now costs half of what they will ask later." : "Your sites are hit only while you play. Machines and walls can be repaired. Goods, money, land and buildings are never taken.", x + 8, y + 150, W - 16, GREY);
            String in = WarClient.data.getString("incoming");
            if (!in.isEmpty()) wrap(g, in + ".", x + 8, y + 176, W - 16, RED);
            return;
        }
        int[] e = t.getIntArray("theirs"), k = t.getIntArray("tally");
        if (e.length < 6 || k.length < 9) return;
        if (tab == 1) {
            ListTag log = t.getList("log", Tag.TAG_STRING);
            int rows = 15;
            list.set(log.size(), rows);
            for (int i = 0; i < rows && list.off + i < log.size(); i++) { String s = log.getString(list.off + i); text(g, s, x + 8, cy + i * 11, W - 20, s.startsWith("+") || s.startsWith("Held") ? GREEN : s.startsWith("-") || s.startsWith("Hit") ? RED : WHITE); }
            list.bar(g, x + W - 6, cy, rows * 11 - 2);
            return;
        }
        if (tab == 2) {
            if (t.contains("offer")) wrap(g, "They offer: " + t.getString("offer") + ".", x + 8, cy, W - 120, GOLD);
            else wrap(g, "They have made no offer. They make one when somebody is clearly ahead. You can send yours now:", x + 8, cy, W - 16, GREY);
            CompoundTag o = t.getCompound("draft"); long m = o.getLong("m"); int by = y + 88;
            text(g, m >= 0 ? "You pay " + money(m) : "They pay " + money(-m), x + 8, by, 168, WHITE);
            text(g, o.getInt("s") == 0 ? "Arms to their enemies: free to sell" : "No arms to their enemies: " + o.getInt("s") + " days", x + 8, by + 18, 216, WHITE);
            text(g, "Prisoners (" + k[7] + "): " + (o.getBoolean("f") ? "you free them" : "you keep them"), x + 8, by + 36, 216, WHITE);
            text(g, "Your lost ships (" + k[8] + "): " + (o.getBoolean("g") ? "they return them" : "stay lost"), x + 8, by + 54, 216, WHITE);
            text(g, "Peace for " + o.getInt("d") + " days", x + 8, by + 72, 216, WHITE);
            wrap(g, t.getString("verdict"), x + 8, y + 178, W - 16, t.getBoolean("signs") ? GREEN : RED);
            text(g, "Land is never part of it.", x + 8, y + H - 15, W - 142, GREY);
            return;
        }
        int sc = (int) Math.round(t.getDouble("score"));
        text(g, "Score " + (sc > 0 ? "+" : "") + sc + (sc >= 10 ? ", you are ahead" : sc <= -10 ? ", they are ahead" : ", even"), x + 8, cy, 160, sc >= 10 ? GREEN : sc <= -10 ? RED : WHITE);
        int bx = x + 172, bw = W - 180, mid = bx + bw / 2;
        g.fill(bx, cy, bx + bw, cy + 8, 0xFF1F2937);
        g.fill(Math.min(mid, mid + sc * bw / 200), cy, Math.max(mid, mid + sc * bw / 200), cy + 8, sc >= 0 ? 0xFF22C55E : 0xFFDC2626);
        g.fill(mid, cy - 1, mid + 1, cy + 9, 0xFFE5E7EB);
        cy += 15;
        text(g, "You", x + 92, cy, 100, GREY); text(g, t.getString("short") + (t.getString("ally").isEmpty() ? "" : " + " + t.getString("ally")), x + 212, cy, 120, GREY);
        String[][] r = {{"Warships", f[0] + "", e[0] + " of " + e[1] + (e[4] > 0 ? " + " + e[4] : "")}, {"Aircraft", f[1] + "", e[2] + " of " + e[3] + (e[5] > 0 ? " + " + e[5] : "")},
                {"Destroyed", k[0] + " ships, " + k[1] + " aircraft", k[4] + " ships, " + k[5] + " aircraft"}, {"Land", k[3] + " held, " + k[2] + " bases", k[6] + " sites hit"}};
        for (String[] q : r) { cy += 11; text(g, q[0], x + 8, cy, 80, GREY); text(g, q[1], x + 92, cy, 118, WHITE); text(g, q[2], x + 212, cy, 120, WHITE); }
        cy += 16;
        text(g, "Your defence " + f[2] + (t.getString("helper").isEmpty() ? ". Nobody helps you." : ". " + t.getString("helper") + " sends you soldiers.") + " Prisoners: " + k[7], x + 8, cy, W - 16, GREY);
        String in = WarClient.data.getString("incoming");
        text(g, in.isEmpty() ? "No strike is on the way." : in + ".", x + 8, cy + 12, W - 16, in.isEmpty() ? GREY : RED);
        text(g, "Targets: their ships, aircraft and bases", x + 8, cy + 28, W - 16, WHITE);
        ListTag bs = t.getList("bases", Tag.TAG_STRING);
        if (bs.isEmpty()) text(g, "No base of theirs is known in this world.", x + 8, cy + 40, W - 16, GREY);
        for (int i = 0; i < bs.size(); i++) text(g, "- " + bs.getString(i), x + 8, cy + 40 + i * 11, W - 16, bs.getString(i).endsWith("out") ? GREEN : GREY);
        text(g, t.getString("fight").isEmpty() ? "You can call their forces out now." : t.getString("fight"), x + 8, y + H - 34, W - 16, GOLD);
        if (t.getLongArray("fix").length != 2 || t.getLongArray("fix")[0] == 0) text(g, "Ends by itself after " + t.getInt("quiet") + " quiet min", x + 116, y + H - 15, W - 124, GREY);
    }
    private static Component line(String a, long v) { return Component.literal(a + ": " + money(v)); }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) { list.wheel(dy, 1); if (d().getInt("stage") == 0) rebuildWidgets(); return true; }
    @Override public boolean isPauseScreen() { return false; }
}
