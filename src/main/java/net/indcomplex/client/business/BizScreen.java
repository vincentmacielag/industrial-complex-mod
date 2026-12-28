/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.business;

import net.indcomplex.business.BizData;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** Tablet app "Business": start or join a business, the shared bank account, members, history, settings. */
public class BizScreen extends PanelScreen {
    private static final int[] COLORS = {0x2563EB, 0x16A34A, 0xDC2626, 0xEA8A0C, 0x9333EA, 0x0891B2};
    private static final String[] TABS = {"Account", "People", "History", "Settings", "Papers"};
    private CompoundTag st;
    private int tab, color = 0, scrollHist;
    private final net.indcomplex.client.news.Scroll bar = new net.indcomplex.client.news.Scroll();
    private boolean confirmClose, confirmLeave;
    private int pendingTab = -1;
    private String tip = "";
    private EditBox name, amount, player;

    /** Opens Company bank directly on the People & Invites tab for the given company. */
    public static void openPeople(String bizId) {
        CompoundTag init = new CompoundTag();
        init.putInt("tab", 1);
        init.putInt("sub", 0);
        BizScreen s = new BizScreen(init);
        s.pendingTab = 1;
        net.minecraft.client.Minecraft.getInstance().setScreen(s);
        if (bizId != null && !bizId.isEmpty()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", bizId);
            BizClient.send("select", c);
        } else {
            BizClient.send("refresh", new CompoundTag());
        }
    }

    private void tipIf(int mx, int my, int x, int y, int w, int h, boolean disabled, String reason) {
        if (disabled && mx >= x && mx < x + w && my >= y && my < y + h) tip = reason;
    }

    BizScreen(CompoundTag t) {
        super("Company bank"); st = t;
        if (t.getBoolean("papers") && t.getBoolean("in")) tab = 4;
        if (t.contains("tab")) { tab = t.getInt("tab"); sub = t.getInt("sub"); subSet = true; }
    }

    private String shown;   // the company the boxes below were filled for

    void update(CompoundTag t) {
        st = t;
        String cid = t.getString("cid");
        if (shown != null && !shown.equals(cid)) {   // another company now: nothing typed for the old one may carry over
            if (name != null) name.setValue(t.getString("name"));
            if (amount != null) amount.setValue("");
            confirmClose = false; confirmLeave = false; amendInit = false; rows.clear(); sub = 0; scrollHist = 0;
        }
        shown = cid;
        if (t.getBoolean("papers") && t.getBoolean("in")) { tab = 4; sub = 0; }
        if (t.contains("tab")) { tab = t.getInt("tab"); sub = t.getInt("sub"); subSet = true; amendInit = false; confirmClose = false; confirmLeave = false; }
        if (pendingTab >= 0 && t.getBoolean("in")) { tab = pendingTab; pendingTab = -1; confirmClose = false; confirmLeave = false; }
        if (!t.getString("msg").isEmpty()) say(t.getString("msg"));
        if (name != null && t.getBoolean("in") && name.getValue().isEmpty()) name.setValue(t.getString("name"));
    }

    @Override protected void init() {
        name = new EditBox(font, 0, 0, 150, 16, Component.literal("Name")); name.setMaxLength(24); addRenderableWidget(name);
        amount = new EditBox(font, 0, 0, 90, 16, Component.literal("Amount")); amount.setMaxLength(9); amount.setFilter(s -> s.matches("[0-9]*")); addRenderableWidget(amount);
        player = new EditBox(font, 0, 0, 120, 16, Component.literal("Player")); player.setMaxLength(16); addRenderableWidget(player);
        name.setVisible(false); amount.setVisible(false); player.setVisible(false);
    }

    @Override void back() { TabletApps.home(); }

    private void act(String a, java.util.function.Consumer<CompoundTag> f) {
        CompoundTag c = new CompoundTag(); f.accept(c);
        if (st.getBoolean("in")) c.putString("cid", st.getString("cid"));   // the server refuses it if another company is selected by now
        if (st.getBoolean("newco")) c.putBoolean("newco", true);
        BizClient.send(a, c);
    }

    @Override
    void draw(GuiGraphics g, int mx, int my) {
        tip = "";
        name.setVisible(false); amount.setVisible(false); player.setVisible(false);
        text(g, "Company bank", px + 10, py + 8, TEXT);
        textR(g, "Your own money " + money(st.getLong("own")), px + W - 40, py + 4, DIM);
        textR(g, font.plainSubstrByWidth("Paying with: " + st.getString("paying"), 200), px + W - 40, py + 14, DIM);
        ListTag mine = st.getList("mine", Tag.TAG_COMPOUND);
        if (st.getBoolean("in")) {
            int at = 0;
            for (int i = 0; i < mine.size(); i++) if (mine.getCompound(i).getString("id").equals(st.getString("cid"))) at = i;
            final String next = mine.isEmpty() ? "" : mine.getCompound((at + 1) % mine.size()).getString("id");
            button(g, mx, my, px + 80, py + 3, 66, 18, "Next (" + (at + 1) + "/" + mine.size() + ")", mine.size() > 1, () -> act("select", a -> a.putString("id", next)));
            tipIf(mx, my, px + 80, py + 3, 66, 18, mine.size() <= 1, "You only belong to 1 company.");
            button(g, mx, my, px + 149, py + 3, 36, 18, "+ New", !st.getBoolean("full")  , () -> { CompoundTag c = new CompoundTag(); c.putBoolean("newco", true); BizClient.send("refresh", c); });
            tipIf(mx, my, px + 149, py + 3, 36, 18, st.getBoolean("full"), "You have reached the maximum number of companies.");
        } else if (st.getBoolean("newco")) button(g, mx, my, px + 80, py + 3, 108, 18, "Back to my company", true, () -> BizClient.send("refresh", new CompoundTag()));
        button(g, mx, my, px + W - 34, py + 3, 30, 18, "Home", true, this::back);
        if (!st.getBoolean("in")) {
            drawNew(g, mx, my);
            if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 190), mx, my);
            return;
        }
        int role = st.getInt("role");
        // tabs
        for (int i = 0; i < TABS.length; i++) {
            int x = px + 8 + i * 56;
            button(g, mx, my, x, py + 30, 54, 16, i == 4 && st.getInt("pend") > 0 ? "Papers (" + st.getInt("pend") + ")" : TABS[i], true, i == tab ? BTN_GO : BTN, i == tab ? BTN_GO_HI : BTN_HI, () -> { }) ;
            final int ti = i;
            zones.add(new Zone(x, py + 30, 54, 16, () -> { tab = ti; confirmClose = false; confirmLeave = false; }));
        }
        textR(g, font.plainSubstrByWidth(st.getString("name"), 72) + " (" + BizData.ROLE[role].charAt(0) + ")", px + W - 10, py + 34, 0xFF000000 | 0x808080 | st.getInt("color"));
        switch (tab) {
            case 0 -> drawAccount(g, mx, my, role);
            case 1 -> drawPeople(g, mx, my, role);
            case 2 -> drawHistory(g, mx, my);
            case 3 -> drawSettings(g, mx, my, role);
            default -> drawInPapers(g, mx, my, role);
        }
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 190), mx, my);
    }

    private static final class Row { String name; int share; long start, limit; boolean fixed; Row(String n, int s, long st, long l) { name = n; share = s; start = st; limit = l; } }
    private final java.util.List<Row> rows = new java.util.ArrayList<>();
    private boolean weekly = true;
    private int sub, draftIdx;
    private boolean subSet;

    private void even() {
        int n = rows.size(), left = 100;
        for (int i = 0; i < n; i++) { int s = i == n - 1 ? left : 100 / n; rows.get(i).share = s; left -= s; }
    }

    private void drawNew(GuiGraphics g, int mx, int my) {
        if (!subSet) { sub = st.getBoolean("papers") || !st.getList("drafts", Tag.TAG_COMPOUND).isEmpty() ? 1 : 0; subSet = true; }
        if (rows.isEmpty() && mc().player != null) rows.add(new Row(mc().player.getGameProfile().getName(), 100, 1000, 0));
        ListTag drafts = st.getList("drafts", Tag.TAG_COMPOUND);
        button(g, mx, my, px + 10, py + 30, 150, 16, "Start a company", true, sub == 0 ? BTN_GO : BTN, sub == 0 ? BTN_GO_HI : BTN_HI, () -> sub = 0);
        button(g, mx, my, px + 164, py + 30, 150, 16, "Papers to sign (" + (drafts.size() + st.getList("invites", Tag.TAG_COMPOUND).size()) + ")", true, sub == 1 ? BTN_GO : BTN, sub == 1 ? BTN_GO_HI : BTN_HI, () -> sub = 1);
        if (sub == 1) { drawPapers(g, mx, my, drafts); return; }
        drawBuilder(g, mx, my, false);
    }

    private boolean amendInit;
    /** In a business, Papers tab: waiting papers, plus (owners) a button to draw up an amendment. */
    private void drawInPapers(GuiGraphics g, int mx, int my, int role) {
        ListTag drafts = st.getList("drafts", Tag.TAG_COMPOUND);
        boolean pendingAmend = false;
        for (int i = 0; i < drafts.size(); i++) if (drafts.getCompound(i).getBoolean("am")) pendingAmend = true;
        if (sub == 2 && role == 2 && !pendingAmend) { drawBuilder(g, mx, my, true); return; }
        sub = 0; amendInit = false;
        drawPapers(g, mx, my, drafts);
        if (role == 2 && !pendingAmend) go(g, mx, my, px + W - 210, py + H - 20, 200, 16, "Draw up an amendment", true, () -> { sub = 2; rows.clear(); amendInit = false; });
    }

    private void drawBuilder(GuiGraphics g, int mx, int my, boolean amend) {
        int x = px + 10, y = py + 52;
        if (amend) {
            if (!amendInit) {
                rows.clear();
                ListTag ml = st.getList("members", Tag.TAG_COMPOUND);
                for (int i = 0; i < ml.size(); i++) { CompoundTag m = ml.getCompound(i); if (m.getInt("sh") > 0 || m.getInt("r") >= 1) { Row r = new Row(m.getString("n"), m.getInt("sh"), 0, m.getLong("lim")); r.fixed = true; rows.add(r); } }
                int tot = 0; for (Row r : rows) tot += r.share; if (tot != 100) even();
                weekly = st.getBoolean("weekly"); amendInit = true;
            }
            text(g, "Amendment. Nothing changes until every partner signs. New partners put in their start money when they sign.", x, y - 2, DIM);
            y += 8;
        } else {
        text(g, "Name", x, y + 4, DIM);
        name.setVisible(true); name.setEditable(true); name.setX(x + 30); name.setY(y); name.setWidth(130);
        for (int i = 0; i < COLORS.length; i++) {
            int cx = x + 172 + i * 18, cy = y + 1;
            g.fill(cx - 1, cy - 1, cx + 15, cy + 15, i == color ? 0xFFFFFFFF : 0xFF000000);
            g.fill(cx, cy, cx + 14, cy + 14, 0xFF000000 | COLORS[i]);
            final int ci = i; zones.add(new Zone(cx, cy, 14, 14, () -> color = ci));
        }
        }
        int hy = y + 22;
        text(g, "Partner", x + 2, hy, DIM); text(g, "Share %", x + 98, hy, DIM); text(g, "Puts in", x + 188, hy, DIM); text(g, "May spend at once (0 = any)", x + 268, hy, DIM);
        int sum = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i); int yy = hy + 12 + i * 19; sum += r.share;
            g.fill(x, yy, px + W - 10, yy + 17, ROW);
            text(g, font.plainSubstrByWidth(r.name, 84), x + 4, yy + 5, r.fixed || i == 0 ? TEXT : 0xFF93C5FD);
            stepper(g, mx, my, x + 92, yy + 1, 56, r.share + "%", () -> { r.share = Math.max(1, r.share - 5); }, () -> { r.share = Math.min(100, r.share + 5); });
            if (r.fixed) text(g, "partner", x + 192, yy + 5, DIM); else stepper(g, mx, my, x + 170, yy + 1, 86, money(r.start), () -> { r.start = Math.max(0, r.start - 500); }, () -> { r.start += 500; });
            stepper(g, mx, my, x + 262, yy + 1, 86, money(r.limit), () -> { r.limit = Math.max(0, r.limit - 500); }, () -> { r.limit += 500; });
            if (!r.fixed && i > 0) { final int ri = i; button(g, mx, my, px + W - 38, yy + 1, 24, 15, "x", true, BTN_BAD, BTN_BAD_HI, () -> { rows.remove(ri); even(); }); }
        }
        int ay = hy + 12 + rows.size() * 19 + 3;
        if (rows.size() < 6) {
            player.setVisible(true); player.setX(x); player.setY(ay); player.setWidth(100);
            button(g, mx, my, x + 104, ay, 44, 16, "Add", player.getValue().length() >= 2, () -> { rows.add(new Row(player.getValue().trim(), 0, 1000, 0)); player.setValue(""); even(); });
            tipIf(mx, my, x + 104, ay, 44, 16, player.getValue().length() < 2, "Type a player's name (at least 2 characters) to add them.");
            ListTag on = st.getList("online", Tag.TAG_STRING);
            int ox = x + 154;
            for (int i = 0; i < on.size() && i < 3; i++) {
                String nm = on.getString(i); int w = Math.min(70, font.width(nm) + 8);
                button(g, mx, my, ox, ay, w, 16, nm, true, () -> { if (rows.stream().noneMatch(r -> r.name.equalsIgnoreCase(nm))) { rows.add(new Row(nm, 0, 1000, 0)); even(); } });
                ox += w + 4;
            }
        }
        int by = ay + 22;
        button(g, mx, my, x, by, 96, 16, "Even split", rows.size() > 1, this::even);
        tipIf(mx, my, x, by, 96, 16, rows.size() <= 1, "Add another partner first to split shares evenly.");
        button(g, mx, my, x + 100, by, 170, 16, weekly ? "Profit: paid out weekly by share" : "Profit: stays in the account", true, weekly ? BTN_GO : BTN, weekly ? BTN_GO_HI : BTN_HI, () -> weekly = !weekly);
        textR(g, "Total " + sum + "%", px + W - 12, by + 4, sum == 100 ? GREEN : RED);
        boolean can = sum == 100 && (amend || (name.getValue().trim().length() >= 3 && rows.get(0).start + st.getLong("fee") <= st.getLong("own")));
        String lbl = amend ? "Send amendment for signing" : rows.size() == 1 ? "Register sole company (" + money(st.getLong("fee")) + " fee)" : "Send agreement for signing";
        go(g, mx, my, x, by + 22, 210, 18, lbl, can, () -> act(amend ? "amend" : "draft", c -> {
            c.putString("name", name.getValue().trim()); c.putInt("color", COLORS[color]); c.putBoolean("weekly", weekly);
            ListTag l = new ListTag();
            for (Row r : rows) { CompoundTag q = new CompoundTag(); q.putString("n", r.name); q.putInt("s", r.share); q.putLong("st", r.start); q.putLong("l", r.limit); l.add(q); }
            c.put("parts", l);
        }));
        String hint = sum != 100 ? "Shares must add up to 100%." : amend ? "Every partner signs before it counts." : name.getValue().trim().length() < 3 ? "Type a company name." : !amend && rows.get(0).start + st.getLong("fee") > st.getLong("own") ? "You need " + money(rows.get(0).start + st.getLong("fee")) + " (your start money plus the fee)." : "Each partner signs and pays their start money. Then the account opens.";
        tipIf(mx, my, x, by + 22, 210, 18, !can, hint);
        text(g, hint, x + 216, by + 27, can ? DIM : AMBER);
    }

    private void stepper(GuiGraphics g, int mx, int my, int x, int y, int w, String val, Runnable minus, Runnable plus) {
        button(g, mx, my, x, y, 14, 15, "-", true, minus);
        textC(g, val, x + w / 2, y + 4, TEXT);
        button(g, mx, my, x + w - 14, y, 14, 15, "+", true, plus);
    }

    private static final int PAPER = 0xFFEDE6D3, INK = 0xFF1B1812, INK2 = 0xFF4A4436, SIGN = 0xFF1E3A8A;

    private void drawPapers(GuiGraphics g, int mx, int my, ListTag drafts) {
        int y0 = py + 52;
        ListTag inv = st.getList("invites", Tag.TAG_COMPOUND);
        for (int i = 0; i < inv.size() && i < 2; i++) {
            CompoundTag c = inv.getCompound(i); String id = c.getString("id");
            text(g, "Job offer from " + c.getString("n") + " (hired hand, no share)", px + 12, y0 + i * 18 + 4, TEXT);
            go(g, mx, my, px + W - 90, y0 + i * 18, 40, 16, "Join", true, () -> act("accept", a -> a.putString("id", id)));
            button(g, mx, my, px + W - 46, y0 + i * 18, 34, 16, "No", true, () -> act("decline", a -> a.putString("id", id)));
        }
        y0 += Math.min(2, inv.size()) * 18;
        if (drafts.isEmpty()) { text(g, "No partnership agreements waiting for you.", px + 14, y0 + 8, DIM); return; }
        draftIdx = Math.max(0, Math.min(draftIdx, drafts.size() - 1));
        CompoundTag d = drafts.getCompound(draftIdx); String id = d.getString("id");
        int x = px + 10, w = W - 20, h = py + H - 22 - y0;
        g.fill(x, y0, x + w, y0 + h, PAPER); g.fill(x, y0, x + w, y0 + 1, 0xFF8C826A); g.fill(x, y0 + h - 1, x + w, y0 + h, 0xFF8C826A);
        textC(g, d.getBoolean("am") ? "AMENDMENT TO PARTNERSHIP AGREEMENT" : "PARTNERSHIP AGREEMENT", px + W / 2, y0 + 5, INK);
        text2(g, "Company: " + d.getString("n") + "      Drawn up by " + d.getString("by") + ", day " + d.getLong("day"), x + 8, y0 + 18, INK);
        text2(g, d.getBoolean("weekly") ? "Profit above the start money is paid to partners by share every week." : "Profit stays in the company account.", x + 8, y0 + 29, INK2);
        text2(g, font.plainSubstrByWidth(d.getBoolean("am") ? "Nothing changes until every partner has signed." : "A partner who leaves is paid their share of the account.", w - 16), x + 8, y0 + 40, INK2);
        text2(g, "Partner", x + 8, y0 + 55, INK2); text2(g, "Share", x + 100, y0 + 55, INK2); text2(g, "Puts in", x + 140, y0 + 55, INK2); text2(g, "Spends up to", x + 208, y0 + 55, INK2); text2(g, "Signature", x + 290, y0 + 55, INK2);
        ListTag ps = d.getList("parts", Tag.TAG_COMPOUND);
        for (int i = 0; i < ps.size(); i++) {
            CompoundTag q = ps.getCompound(i); int yy = y0 + 67 + i * 17;
            g.fill(x + 6, yy + 12, x + w - 6, yy + 13, 0x33000000);
            text2(g, q.getString("n"), x + 8, yy + 2, INK); text2(g, q.getInt("s") + "%", x + 100, yy + 2, INK);
            text2(g, money(q.getLong("st")), x + 140, yy + 2, INK); text2(g, q.getLong("l") == 0 ? "any amount" : money(q.getLong("l")), x + 208, yy + 2, INK);
            if (q.getBoolean("sg")) {
                g.pose().pushPose(); g.pose().translate(x + 292, yy - 1, 0); g.pose().scale(1.25f, 1.25f, 1f);
                g.drawString(font, net.minecraft.network.chat.Component.literal(q.getString("n")).withStyle(net.minecraft.ChatFormatting.ITALIC), 0, 0, SIGN, false);
                g.pose().popPose();
            } else if (q.getBoolean("me")) {
                long need = q.getLong("st") + (d.getBoolean("mine") ? d.getLong("fee") : 0);
                go(g, mx, my, x + 290, yy - 1, 110, 14, "Sign (pay " + money(need) + ")", st.getLong("own") >= need, () -> act("sign", a -> a.putString("id", id)));
                tipIf(mx, my, x + 290, yy - 1, 110, 14, st.getLong("own") < need, "Not enough personal funds (" + money(need) + " needed).");
            } else text2(g, "waiting...", x + 292, yy + 2, 0xFF9A907A);
        }
        int by = y0 + h + 3;
        button(g, mx, my, px + 10, by, 130, 16, d.getBoolean("mine") ? "Withdraw agreement" : "Decline", true, BTN_BAD, BTN_BAD_HI, () -> act("cancel", a -> a.putString("id", id)));
        if (drafts.size() > 1) { button(g, mx, my, px + 150, by, 20, 16, "<", true, () -> draftIdx--); button(g, mx, my, px + 174, by, 20, 16, ">", true, () -> draftIdx++); }
        text(g, "Declining pays everyone's money back.", px + 200, by + 4, DIM);
    }
    private void text2(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }

    private void drawAccount(GuiGraphics g, int mx, int my, int role) {
        int x = px + 14, y = py + 54;
        text(g, "Company account", x, y, DIM);
        g.drawString(font, money(st.getLong("bal")), x, y + 12, GREEN, false);
        g.pose().pushPose(); g.pose().popPose();
        text(g, "Used for buying and for earnings.", x, y + 28, DIM);
        text(g, "Pay with", x, y + 50, TEXT);
        boolean pb = st.getBoolean("payBiz");
        button(g, mx, my, x + 50, y + 46, 70, 18, "My money", true, !pb ? BTN_GO : BTN, !pb ? BTN_GO_HI : BTN_HI, () -> act("payas", a -> a.putBoolean("biz", false)));
        button(g, mx, my, x + 124, y + 46, 100, 18, "Company account", true, pb ? BTN_GO : BTN, pb ? BTN_GO_HI : BTN_HI, () -> act("payas", a -> a.putBoolean("biz", true)));
        text(g, pb ? "Orders, land and wages: the company pays." : "Everything is paid from your own money.", x, y + 70, pb ? GREEN : DIM);
        text(g, "Move money", x, y + 92, TEXT);
        amount.setVisible(true); amount.setX(x); amount.setY(y + 104);
        long n = parse(amount.getValue());
        go(g, mx, my, x + 96, y + 102, 100, 20, "Put in", n > 0 && st.getLong("own") >= n, () -> act("deposit", a -> a.putLong("n", n)));
        tipIf(mx, my, x + 96, y + 102, 100, 20, !(n > 0 && st.getLong("own") >= n), n <= 0 ? "Type an amount first." : "You do not have that much personal money.");
        button(g, mx, my, x + 200, y + 102, 100, 20, "Take out", n > 0 && role >= 1 && st.getLong("bal") >= n, () -> act("withdraw", a -> a.putLong("n", n)));
        tipIf(mx, my, x + 200, y + 102, 100, 20, !(n > 0 && role >= 1 && st.getLong("bal") >= n), role < 1 ? "Only Partners and Owners can take money out." : n <= 0 ? "Type an amount first." : "Company balance is lower than that amount.");
        if (role < 1) text(g, "Employees can put money in but not take it out.", x, y + 128, DIM);
        for (int i = 0; i < 3; i++) {
            long add = new long[]{100, 1000, 10000}[i];   // third button: 10000
            button(g, mx, my, x + i * 48, y + 128 + (role < 1 ? 12 : 0), 46, 14, "+" + add, true, () -> amount.setValue(String.valueOf(parse(amount.getValue()) + add)));
        }
        // recent
        ListTag log = st.getList("log", Tag.TAG_STRING);
        text(g, "Latest", px + 250, y, DIM);
        for (int i = 0; i < 6 && i < log.size(); i++) g.drawString(font, font.plainSubstrByWidth(log.getString(i), 160), px + 250, y + 12 + i * 11, i == 0 ? TEXT : DIM, false);
    }

    private void drawPeople(GuiGraphics g, int mx, int my, int role) {
        int x = px + 10, y = py + 52;
        ListTag ml = st.getList("members", Tag.TAG_COMPOUND);
        for (int i = 0; i < ml.size() && i < 7; i++) {
            CompoundTag m = ml.getCompound(i); int yy = y + i * 22;
            g.fill(x, yy, px + 280, yy + 20, ROW);
            g.fill(x, yy, x + 3, yy + 20, m.getBoolean("on") ? GREEN : 0xFF445066);
            text(g, m.getString("n"), x + 8, yy + 6, TEXT);
            int r = m.getInt("r");
            textR(g, BizData.ROLE[r], px + 130 + 40, yy + 6, r == 2 ? AMBER : r == 1 ? 0xFF93C5FD : DIM);
            UUID u = m.getUUID("u");
            if (role == 2 && r < 2) {
                button(g, mx, my, px + 176, yy + 2, 62, 16, r == 0 ? "Partner" : "Employee", true, () -> act("role", a -> { a.putUUID("u", u); a.putInt("r", r == 0 ? 1 : 0); }));
            }
            if (role >= 1 && r < role) button(g, mx, my, px + 242, yy + 2, 34, 16, "Fire", true, BTN_BAD, BTN_BAD_HI, () -> act("remove", a -> a.putUUID("u", u)));
        }
        // invite box
        int ix = px + 290;
        text(g, "Invite a player", ix, y, TEXT);
        if (role >= 1) {
            player.setVisible(true); player.setX(ix); player.setY(y + 12); player.setWidth(126);
            go(g, mx, my, ix, y + 32, 126, 18, "Send invite", player.getValue().length() >= 2, () -> act("invite", a -> a.putString("name", player.getValue().trim())));
            tipIf(mx, my, ix, y + 32, 126, 18, player.getValue().length() < 2, "Type or pick an online player's name first.");
            java.util.Set<String> inBiz = new java.util.HashSet<>();
            for (int i = 0; i < ml.size(); i++) inBiz.add(ml.getCompound(i).getString("n").toLowerCase(java.util.Locale.ROOT));
            if (mc().player != null) inBiz.add(mc().player.getGameProfile().getName().toLowerCase(java.util.Locale.ROOT));
            java.util.LinkedHashSet<String> avail = new java.util.LinkedHashSet<>();
            ListTag on = st.getList("online", Tag.TAG_STRING);
            for (int i = 0; i < on.size(); i++) {
                String nm = on.getString(i);
                if (!nm.isEmpty() && !inBiz.contains(nm.toLowerCase(java.util.Locale.ROOT))) avail.add(nm);
            }
            if (mc().getConnection() != null) {
                for (var info : mc().getConnection().getOnlinePlayers()) {
                    String nm = info.getProfile().getName();
                    if (nm != null && !nm.isEmpty() && !inBiz.contains(nm.toLowerCase(java.util.Locale.ROOT))) avail.add(nm);
                }
            }
            text(g, "Online players:", ix, y + 58, DIM);
            int oi = 0;
            for (String nm : avail) {
                if (oi >= 5) break;
                button(g, mx, my, ix, y + 70 + oi * 18, 126, 16, nm, true, () -> player.setValue(nm));
                oi++;
            }
            if (avail.isEmpty()) text(g, "No other players online", ix, y + 72, DIM);
        } else text(g, "Partners and owners invite.", ix, y + 14, DIM);
        text(g, "Owner: sets roles. Partner: hires, fires, takes money out.", px + 10, py + H - 38, DIM);
        text(g, "Employee: uses machines and shelves, spends small amounts.", px + 10, py + H - 26, DIM);
    }

    private void drawHistory(GuiGraphics g, int mx, int my) {
        ListTag log = st.getList("log", Tag.TAG_STRING);
        text(g, "Who did what (last 200)", px + 14, py + 52, DIM);
        int rows = 13;
        scrollHist = Math.max(0, Math.min(scrollHist, Math.max(0, log.size() - rows)));
        for (int i = 0; i < rows && i + scrollHist < log.size(); i++) {
            int yy = py + 66 + i * 12;
            if (i % 2 == 0) g.fill(px + 10, yy - 2, px + W - 10, yy + 10, ROW);
            text(g, font.plainSubstrByWidth(log.getString(i + scrollHist), W - 30), px + 14, yy, TEXT);
        }
        bar.off = scrollHist; bar.set(log.size(), rows); bar.bar(g, px + W - 8, py + 66, rows * 12);
        if (log.isEmpty()) text(g, "Nothing yet.", px + 14, py + 70, DIM);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { if (tab == 2) { scrollHist -= (int) Math.signum(sy) * 2; return true; } return super.mouseScrolled(mx, my, sx, sy); }

    private void drawSettings(GuiGraphics g, int mx, int my, int role) {
        int x = px + 14, y = py + 56;
        boolean owner = role == 2;
        text(g, "Company name", x, y, DIM);
        name.setVisible(true); name.setX(x); name.setY(y + 10); name.setWidth(190); name.setEditable(owner);
        boolean inc = st.getBoolean("income"); long lim = st.getLong("limit");
        text(g, "Contract money and shop sales", x, y + 36, TEXT);
        button(g, mx, my, x, y + 48, 200, 18, inc ? "Paid into the company: ON" : "Paid into the company: OFF", owner, inc ? BTN_GO : BTN, inc ? BTN_GO_HI : BTN_HI, () -> save(!inc, lim));
        tipIf(mx, my, x, y + 48, 200, 18, !owner, "Only a company Owner can change payout settings.");
        text(g, "Most an employee may spend at once: " + money(lim), x, y + 76, TEXT);
        button(g, mx, my, x, y + 88, 40, 16, "-100", owner, () -> save(inc, lim - 100));
        button(g, mx, my, x + 44, y + 88, 40, 16, "+100", owner, () -> save(inc, lim + 100));
        button(g, mx, my, x + 88, y + 88, 46, 16, "+1000", owner, () -> save(inc, lim + 1000));
        tipIf(mx, my, x, y + 88, 134, 16, !owner, "Only a company Owner can change employee spending limits.");
        go(g, mx, my, x + 198, y + 8, 70, 18, "Save name", owner, () -> save(inc, lim));
        tipIf(mx, my, x + 198, y + 8, 70, 18, !owner, "Only a company Owner can rename the company.");
        int cx = px + 250;
        text(g, "Danger zone", cx, y + 52, RED);
        button(g, mx, my, cx, y + 66, 160, 18, confirmLeave ? "Click again to leave" : "Leave company", true,
                confirmLeave ? BTN_BAD : BTN, confirmLeave ? BTN_BAD_HI : BTN_HI, () -> {
            if (confirmLeave) { act("leave", a -> { }); confirmLeave = false; } else { confirmLeave = true; confirmClose = false; } });
        button(g, mx, my, cx, y + 90, 160, 18, confirmClose ? "Click again to close it" : "Close company", owner, BTN_BAD, BTN_BAD_HI, () -> {
            if (confirmClose) { act("close", a -> { }); confirmClose = false; } else { confirmClose = true; confirmLeave = false; } });
        tipIf(mx, my, cx, y + 90, 160, 18, !owner, "Only a company Owner can close the company.");
        text(g, "Closing splits the balance among owners.", cx, y + 112, DIM);
        if (!owner) text(g, "Only owners change settings.", x, y + 112, DIM);
    }

    private void save(boolean inc, long lim) {
        act("settings", a -> { a.putString("name", name.getValue().trim()); a.putInt("color", st.getInt("color")); a.putBoolean("income", inc); a.putLong("limit", Math.max(0, lim)); });
    }
}
