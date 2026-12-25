/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.hq;

import net.indcomplex.campus.CampusNet;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.HqNet;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.Tab;
import net.indcomplex.landsale.LandNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class HqScreen extends FitScreen {
    private static final int W = 430, H = 262, SIDE = 148, HEAD = 20, FOOT = 26;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216, GOLD = 0xFFE8A428,
            TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F;

    private CompoundTag data;
    private final List<Row> rows = new ArrayList<>();
    private final Scroll scroll = new Scroll();
    private String say = "";
    private boolean sayOk = true;
    private String tab = "";
    private int ticks;
    /** A button that waits for "yes". */
    private Row askRow;
    private Action ask;

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    public HqScreen(CompoundTag data) {
        super(Component.literal("Headquarters"));
        update(data);
    }

    void update(CompoundTag d) {
        data = d;
        if (!d.getString("tab").equals(tab)) { tab = d.getString("tab"); scroll.off = 0; ask = null; }
        rows.clear();
        for (Tag t : d.getList("rows", Tag.TAG_COMPOUND)) rows.add(Row.fromTag((CompoundTag) t));
        if (!d.getString("say").isEmpty()) say(d.getString("say"), d.getBoolean("ok"));
    }

    void say(String text, boolean ok) { say = text; sayOk = ok; }

    @Override protected void init() { fit(W, H); }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (++ticks % 60 == 0 && ask == null) send("tab", tab, null, null);
    }

    private void send(String action, String toTab, Row row, Action a) {
        CompoundTag t = new CompoundTag();
        t.putLong("desk", data.getLong("desk"));
        t.putString("tab", toTab);
        if (a != null) {
            t.putString("provider", row.provider());
            t.putString("do", a.id());
            t.put("args", a.args());
        }
        PacketDistributor.sendToServer(new HqNet.Req(action, t));
    }

    private void press(Row row, Action a) {
        if (a.id().equals("client:my")) { net.indcomplex.client.hq.my.MyClient.fromDesk(data.getLong("desk"), a.args().getString("account")); return; }
        if (a.id().equals("client:land")) { PacketDistributor.sendToServer(new LandNet.Req("open", new CompoundTag())); return; }
        if (a.id().equals("client:crew")) { PacketDistributor.sendToServer(new CampusNet.Req(a.args().contains("id") ? "detail" : "open", a.args().copy())); return; }
        if (a.id().equals("client:shop")) {
            net.indcomplex.client.shop.ShopScreen.openAutomate((int) a.args().getLong("x"), (int) a.args().getLong("y"), (int) a.args().getLong("z"));
            return;
        }
        if (a.confirm()) { askRow = row; ask = a; return; }
        say("", true);
        send("act", tab, row, a);
    }

    private static Tab tabOf(String name) {
        for (Tab t : Tab.values()) if (t.name().equals(name)) return t;
        return Tab.ATTENTION;
    }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), w); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        g.drawString(font, "HEADQUARTERS", x + 7, y + 6, GOLD, false);
        boolean mine = net.indcomplex.core.Lanes.on("manage");
        int room = W - (mine ? 200 : 110);
        String sum = ": " + Money.fmt(data.getLong("bal"));
        String money = "Paying with " + data.getString("who");
        if (font.width(money + sum) > room) money = font.plainSubstrByWidth(money, room - font.width(sum + "...")) + "...";
        money += sum;
        if (mine) {
            boolean over = mx >= x + 96 && mx < x + 180 && my >= y + 3 && my < y + 17 && ask == null;
            button(g, x + 96, y + 3, 84, "My businesses", over);
            hits.add(new Hit(x + 96, y + 3, 84, 14, () -> net.indcomplex.client.hq.my.MyClient.fromDesk(data.getLong("desk"), "")));
        }
        g.drawString(font, money, x + W - 7 - font.width(money), y + 6, TXT, false);

        ListTag tabs = data.getList("tabs", Tag.TAG_STRING);
        int ty = y + HEAD + 4;
        int step = Math.min(19, (H - HEAD - FOOT - 4) / Math.max(1, tabs.size()));
        for (int i = 0; i < tabs.size(); i++) {
            String name = tabs.getString(i);
            boolean sel = name.equals(tab), over = mx >= x + 4 && mx < x + SIDE - 4 && my >= ty && my < ty + 17 && ask == null;
            g.fill(x + 4, ty, x + SIDE - 4, ty + 17, sel ? 0xFF2C3742 : over ? 0xFF252E37 : PANEL);
            if (sel) g.fill(x + 4, ty, x + 6, ty + 17, GOLD);
            String label = tabOf(name).label;
            int n = data.getInt("attention");
            g.drawString(font, font.plainSubstrByWidth(label, SIDE - (tabOf(name) == Tab.ATTENTION ? 34 : 18)), x + 9, ty + 5, sel ? TXT : DIM, false);
            if (tabOf(name) == Tab.ATTENTION && n > 0) {
                String c = n > 99 ? "99+" : Integer.toString(n);
                g.fill(x + SIDE - 9 - font.width(c), ty + 3, x + SIDE - 5, ty + 14, RED);
                g.drawString(font, c, x + SIDE - 7 - font.width(c), ty + 5, TXT, false);
            }
            hits.add(new Hit(x + 4, ty, SIDE - 8, 17, () -> { say("", true); send("tab", name, null, null); }));
            ty += step;
        }

        int lx = x + SIDE, ly = y + HEAD + 4, lw = W - SIDE - 9, lh = H - HEAD - FOOT - 6;
        drawRows(g, lx, ly, lw, lh, mx, my);

        g.fill(x, y + H - FOOT, x + W, y + H, BAR);
        String foot = say;
        int colour = sayOk ? GREEN : RED;
        if (foot.isEmpty()) {
            int q = data.getInt("queued");
            foot = q > 0 ? q + (q == 1 ? " change waits" : " changes wait") + " until that place is loaded." : "Places far away are shown as they were last seen.";
            colour = DIM;
        }
        List<FormattedCharSequence> lines = wrap(foot, W - 14);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x + 7, y + H - FOOT + (lines.size() == 1 ? 9 : 4) + i * 11, colour, false);

        if (ask != null) drawAsk(g, x, y, mx, my);
    }

    private void drawRows(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        if (rows.isEmpty()) {
            String none = tab.equals(Tab.ATTENTION.name()) ? "Nothing needs attention." : "Nothing here yet.";
            g.drawString(font, none, x + 6, y + 8, DIM, false);
            return;
        }
        int[] heights = new int[rows.size()];
        int total = 0;
        for (int i = 0; i < rows.size(); i++) total += heights[i] = height(rows.get(i), w - 12) + 3;
        int more = data.getInt("more");
        if (more > 0) total += 14;
        int off = scroll.set(total, h);
        clip(g, x, y, x + w + 4, y + h);
        int cy = y - off;
        for (int i = 0; i < rows.size(); i++) {
            if (cy + heights[i] > y && cy < y + h) card(g, rows.get(i), x, cy, w, heights[i] - 3, mx, my, y, y + h);
            cy += heights[i];
        }
        if (more > 0) g.drawString(font, more + " more lines are not shown.", x + 6, cy + 3, DIM, false);
        g.disableScissor();
        scroll.bar(g, x + w + 2, y, h);
    }

    /** The second red sentence is only drawn on the Needs attention tab or when it says more than the detail does. */
    private String warning(Row r) { return r.detail().equals(r.alert()) ? "" : r.alert(); }

    private int height(Row r, int w) {
        int h = 5 + 11 + wrap(r.detail(), w).size() * 10;
        if (!warning(r).isEmpty()) h += wrap(warning(r), w).size() * 10 + 1;
        if (!r.actions().isEmpty()) h += buttonLines(r, w) * 16 + 2;
        return h + 2;
    }

    private int buttonLines(Row r, int w) {
        int lines = 1, used = 0;
        for (Action a : r.actions()) {
            int bw = Math.min(w, font.width(a.label()) + 12);
            if (used > 0 && used + bw > w) { lines++; used = 0; }
            used += bw + 4;
        }
        return lines;
    }

    private void card(GuiGraphics g, Row r, int x, int y, int w, int h, int mx, int my, int top, int bottom) {
        g.fill(x, y, x + w, y + h, PANEL);
        g.fill(x, y, x + 2, y + h, r.alert().isEmpty() ? EDGE : RED);
        int in = x + 7, iw = w - 12, cy = y + 4;
        g.drawString(font, font.plainSubstrByWidth(r.title(), iw), in, cy, TXT, false);
        cy += 12;
        for (FormattedCharSequence line : wrap(r.detail(), iw)) { g.drawString(font, line, in, cy, DIM, false); cy += 10; }
        if (!warning(r).isEmpty()) {
            cy += 1;
            for (FormattedCharSequence line : wrap(warning(r), iw)) { g.drawString(font, line, in, cy, RED, false); cy += 10; }
        }
        if (r.actions().isEmpty()) return;
        cy += 2;
        int bx = in;
        for (Action a : r.actions()) {
            int bw = Math.min(iw, font.width(a.label()) + 12);
            if (bx > in && bx + bw > in + iw) { bx = in; cy += 16; }
            boolean seen = cy >= top && cy + 14 <= bottom;
            button(g, bx, cy, bw, a.label(), seen && ask == null && mx >= bx && mx < bx + bw && my >= cy && my < cy + 14);
            if (seen) hits.add(new Hit(bx, cy, bw, 14, () -> press(r, a)));
            bx += bw + 4;
        }
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, boolean over) {
        g.fill(x, y, x + w, y + 14, over ? GOLD : EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, over ? 0xFF3A4652 : 0xFF2A333D);
        String s = font.plainSubstrByWidth(label, w - 6);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 3, TXT, false);
    }

    private void drawAsk(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();                       // only the two answers can be clicked
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 260, bx = x + (W - bw) / 2, by = y + 80;
        List<FormattedCharSequence> lines = wrap(ask.label() + ": " + askRow.title().trim() + "?", bw - 20);
        int bh = 46 + lines.size() * 11;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        int cy = by + 10;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 11; }
        cy += 10;
        Row row = askRow;
        Action a = ask;
        button(g, bx + 30, cy, 90, "Yes, do it", mx >= bx + 30 && mx < bx + 120 && my >= cy && my < cy + 14);
        button(g, bx + bw - 120, cy, 90, "No", mx >= bx + bw - 120 && mx < bx + bw - 30 && my >= cy && my < cy + 14);
        hits.add(new Hit(bx + 30, cy, 90, 14, () -> { ask = null; say("", true); send("act", tab, row, a); }));
        hits.add(new Hit(bx + bw - 120, cy, 90, 14, () -> ask = null));
        g.pose().popPose();
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            h.run().run();
            return true;
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (ask == null) scroll.wheel(dy, 24);
        return true;
    }
}
