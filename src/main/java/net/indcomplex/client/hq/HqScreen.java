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
import java.util.Locale;

public class HqScreen extends FitScreen {
    private static final int W = 456, H = 266, SIDE = 148, HEAD = 22, FOOT = 24;
    private static final int BG = 0xF212171E, PANEL = 0xFF1B222B, PANEL_HI = 0xFF242E3A, CARD = 0xFF161C24,
            EDGE = 0xFF334150, BAR = 0xFF0C1016, GOLD = 0xFFE8A838, TXT = 0xFFF2F5F8, DIM = 0xFF9AA7B6,
            GREEN = 0xFF5CD07A, GREEN_BTN = 0xFF1B6E3E, GREEN_BTN_HI = 0xFF238A4F,
            CYAN = 0xFF38BDF8, CYAN_BTN = 0xFF175573, CYAN_BTN_HI = 0xFF1E7199,
            RED = 0xFFF87171, RED_BTN = 0xFF7A2427, RED_BTN_HI = 0xFF9C2E32,
            BTN = 0xFF25303C, BTN_HI = 0xFF344354;

    private CompoundTag data;
    private final List<Row> rows = new ArrayList<>();
    private final Scroll scroll = new Scroll();
    private String say = "";
    private boolean sayOk = true;
    private String tab = "";
    private int ticks;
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

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), Math.max(20, w)); }
    private String cut(String s, int w) { return w <= 4 ? "" : font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 7)) + ".."; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x8C000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        // Header
        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        g.drawString(font, "HEADQUARTERS", x + 8, y + 7, GOLD, false);

        boolean mine = net.indcomplex.core.Lanes.on("manage");
        int leftEnd = x + 92;
        if (mine) {
            boolean over = mx >= x + 94 && mx < x + 178 && my >= y + 4 && my < y + 18 && ask == null;
            filledBtn(g, x + 94, y + 4, 84, 14, "My Company", CYAN_BTN, CYAN_BTN_HI, CYAN, over);
            hits.add(new Hit(x + 94, y + 4, 84, 14, () -> net.indcomplex.client.hq.my.MyClient.fromDesk(data.getLong("desk"), "")));
            leftEnd = x + 184;
        }
        int closeX = x + W - 44;
        boolean overClose = mx >= closeX && mx < closeX + 40 && my >= y + 4 && my < y + 18 && ask == null;
        filledBtn(g, closeX, y + 4, 40, 14, "Close", BTN, BTN_HI, EDGE, overClose);
        hits.add(new Hit(closeX, y + 4, 40, 14, this::onClose));

        String balStr = Money.fmt(data.getLong("bal"));
        String whoPrefix = "Paying: " + data.getString("who") + " ";
        int room = closeX - 8 - leftEnd - font.width(balStr);
        String whoTrim = room > 20 ? cut(whoPrefix, room) : "";
        int balX = closeX - 8 - font.width(balStr);
        g.drawString(font, balStr, balX, y + 7, GREEN, false);
        if (!whoTrim.isEmpty()) g.drawString(font, whoTrim, balX - font.width(whoTrim), y + 7, DIM, false);

        List<FormattedCharSequence> answer = say.isEmpty() ? List.of() : wrap(say, W - 16);
        boolean tall = answer.size() > 2;
        int footer = tall ? (Math.min(10, answer.size()) + 1) * 10 + 8 : FOOT;

        // Sidebar Tabs
        g.fill(x, y + HEAD, x + SIDE - 2, y + H - footer, CARD);
        g.fill(x + SIDE - 2, y + HEAD, x + SIDE - 1, y + H - footer, EDGE);
        ListTag tabs = data.getList("tabs", Tag.TAG_STRING);
        int ty = y + HEAD + 4;
        int step = Math.min(18, (H - HEAD - FOOT - 6) / Math.max(1, tabs.size()));
        int attn = data.getInt("attention");
        for (int i = 0; i < tabs.size(); i++) {
            if (tall && ty + 16 > y + H - footer) break;
            String name = tabs.getString(i);
            boolean sel = name.equals(tab), over = mx >= x + 4 && mx < x + SIDE - 6 && my >= ty && my < ty + 16 && ask == null;
            g.fill(x + 4, ty, x + SIDE - 6, ty + 16, sel ? 0xFF283444 : over ? PANEL_HI : PANEL);
            if (sel) g.fill(x + 4, ty, x + 6, ty + 16, GOLD);
            Tab tObj = tabOf(name);
            String label = tObj.label;
            int maxW = SIDE - (tObj == Tab.ATTENTION && attn > 0 ? 34 : 18);
            g.drawString(font, cut(label, maxW), x + 10, ty + 4, sel ? TXT : DIM, false);
            if (tObj == Tab.ATTENTION && attn > 0) {
                String c = attn > 99 ? "99+" : Integer.toString(attn);
                int bw = font.width(c) + 6;
                g.fill(x + SIDE - 8 - bw, ty + 3, x + SIDE - 8, ty + 13, RED);
                g.drawString(font, c, x + SIDE - 8 - bw + 3, ty + 4, 0xFF140808, false);
            }
            hits.add(new Hit(x + 4, ty, SIDE - 10, 16, () -> { say("", true); send("tab", name, null, null); }));
            ty += step;
        }

        int lx = x + SIDE + 3, ly = y + HEAD + 4, lw = W - SIDE - 12, lh = H - HEAD - footer - 6;
        drawRows(g, lx, ly, lw, lh, mx, my);

        // Footer
        g.fill(x, y + H - footer, x + W, y + H, BAR);
        g.fill(x, y + H - footer, x + W, y + H - footer + 1, EDGE);
        String foot = say;
        int colour = sayOk ? GREEN : RED;
        if (foot.isEmpty()) {
            int q = data.getInt("queued");
            foot = q > 0 ? q + (q == 1 ? " change waits" : " changes wait") + " until that place is loaded." : "Remote facilities show their last known state.";
            colour = DIM;
        }
        List<FormattedCharSequence> lines = wrap(foot, W - 16);
        for (int i = 0; i < Math.min(10, lines.size()); i++)
            g.drawString(font, lines.get(i), x + 8, y + H - footer + (lines.size() == 1 ? 8 : 4) + i * 10, colour, false);
        if (tall) {
            g.drawString(font, "Click footer to dismiss.", x + 8, y + H - 12, DIM, false);
            hits.add(new Hit(x, y + H - footer, W, footer, () -> say("", true)));
        }

        if (ask != null) drawAsk(g, x, y, mx, my);
    }

    private void drawRows(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        if (rows.isEmpty()) {
            String none = tab.equals(Tab.ATTENTION.name()) ? "All clear — nothing needs attention." : "Nothing here yet.";
            g.drawString(font, none, x + 6, y + 8, tab.equals(Tab.ATTENTION.name()) ? GREEN : DIM, false);
            return;
        }
        int[] heights = new int[rows.size()];
        int total = 0;
        for (int i = 0; i < rows.size(); i++) total += heights[i] = height(rows.get(i), w - 14) + 4;
        int more = data.getInt("more");
        if (more > 0) total += 14;
        int off = scroll.set(total, h);
        clip(g, x, y, x + w + 4, y + h);
        int cy = y - off;
        for (int i = 0; i < rows.size(); i++) {
            if (cy + heights[i] > y && cy < y + h) card(g, rows.get(i), x, cy, w, heights[i] - 4, mx, my, y, y + h);
            cy += heights[i];
        }
        if (more > 0) g.drawString(font, more + " more lines are not shown.", x + 6, cy + 3, DIM, false);
        g.disableScissor();
        scroll.bar(g, x + w + 2, y, h);
    }

    private String warning(Row r) { return r.detail().equals(r.alert()) ? "" : r.alert(); }

    private int height(Row r, int w) {
        int h = 6 + 11 + wrap(r.detail(), w).size() * 10;
        if (!warning(r).isEmpty()) h += wrap(warning(r), w).size() * 10 + 1;
        if (!r.actions().isEmpty()) h += buttonLines(r, w) * 17 + 3;
        return h + 2;
    }

    private int buttonLines(Row r, int w) {
        int lines = 1, used = 0;
        for (Action a : r.actions()) {
            int bw = Math.min(w, font.width(a.label()) + 14);
            if (used > 0 && used + bw > w) { lines++; used = 0; }
            used += bw + 4;
        }
        return lines;
    }

    private static int[] actionStyle(Action a) {
        String id = a.id(), lbl = a.label().toLowerCase(Locale.ROOT);
        if (id.equals("chain") || id.equals("client:my")) return new int[]{CYAN_BTN, CYAN_BTN_HI, CYAN};
        if (id.equals("fire") || id.equals("cancel") || id.equals("decline") || id.equals("qclear")) return new int[]{RED_BTN, RED_BTN_HI, RED};
        if (id.equals("accept") || id.equals("resume") || lbl.startsWith("buy") || lbl.startsWith("join") || lbl.startsWith("hire")) return new int[]{GREEN_BTN, GREEN_BTN_HI, GREEN};
        return new int[]{BTN, BTN_HI, EDGE};
    }

    private void card(GuiGraphics g, Row r, int x, int y, int w, int h, int mx, int my, int top, int bottom) {
        boolean hasAlert = !r.alert().isEmpty();
        g.fill(x, y, x + w, y + h, hasAlert ? 0xFF23191D : PANEL);
        g.fill(x, y, x + 3, y + h, hasAlert ? RED : EDGE);
        int in = x + 8, iw = w - 14, cy = y + 4;
        g.drawString(font, cut(r.title(), iw), in, cy, hasAlert ? RED : TXT, false);
        cy += 11;
        for (FormattedCharSequence line : wrap(r.detail(), iw)) { g.drawString(font, line, in, cy, DIM, false); cy += 10; }
        if (!warning(r).isEmpty()) {
            cy += 1;
            for (FormattedCharSequence line : wrap(warning(r), iw)) { g.drawString(font, line, in, cy, RED, false); cy += 10; }
        }
        if (r.actions().isEmpty()) return;
        cy += 3;
        int bx = in;
        for (Action a : r.actions()) {
            int bw = Math.min(iw, font.width(a.label()) + 14);
            if (bx > in && bx + bw > in + iw) { bx = in; cy += 17; }
            int lo = Math.max(cy, top), hi = Math.min(cy + 15, bottom);
            boolean seen = hi - lo >= 9;
            int[] st = actionStyle(a);
            boolean over = seen && ask == null && mx >= bx && mx < bx + bw && my >= lo && my < hi;
            filledBtn(g, bx, cy, bw, 15, a.label(), st[0], st[1], st[2], over);
            if (seen) hits.add(new Hit(bx, lo, bw, hi - lo, () -> press(r, a)));
            bx += bw + 4;
        }
    }

    private void filledBtn(GuiGraphics g, int x, int y, int w, int h, String label, int bg, int hovBg, int edge, boolean over) {
        g.fill(x, y, x + w, y + h, over ? TXT : edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, over ? hovBg : bg);
        String s = cut(label, w - 6);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, TXT, false);
    }

    private void drawAsk(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 270, bx = x + (W - bw) / 2, by = y + 80;
        List<FormattedCharSequence> lines = wrap(ask.label() + ": " + askRow.title().trim() + "?", bw - 20);
        int bh = 48 + lines.size() * 11;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        int cy = by + 10;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 11; }
        cy += 10;
        Row row = askRow;
        Action a = ask;
        filledBtn(g, bx + 30, cy, 94, 15, "Confirm", RED_BTN, RED_BTN_HI, RED, mx >= bx + 30 && mx < bx + 124 && my >= cy && my < cy + 15);
        filledBtn(g, bx + bw - 124, cy, 94, 15, "Cancel", BTN, BTN_HI, EDGE, mx >= bx + bw - 124 && mx < bx + bw - 30 && my >= cy && my < cy + 15);
        hits.add(new Hit(bx + 30, cy, 94, 15, () -> { ask = null; say("", true); send("act", tab, row, a); }));
        hits.add(new Hit(bx + bw - 124, cy, 94, 15, () -> ask = null));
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
