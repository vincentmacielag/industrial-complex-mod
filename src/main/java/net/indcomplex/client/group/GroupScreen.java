/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.group;

import net.indcomplex.campus.CampusNet;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.economy.Money;
import net.indcomplex.group.GroupNet;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.indcomplex.landsale.LandNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class GroupScreen extends FitScreen {
    private static final int W = 420, H = 232, HEAD = 20, FOOT = 26;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216, GOLD = 0xFFE8A428,
            TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F;

    private CompoundTag data;
    private final List<Row> rows = new ArrayList<>();
    private final Scroll scroll = new Scroll();
    private String say = "";
    private boolean sayOk = true;
    private int ticks;

    /** A button that waits for "yes". */
    private Row askRow;
    private Action ask;
    /** The open form: "", "found", "money" or "order". */
    private String form = "";
    private CompoundTag formArgs = new CompoundTag();
    private int other;                 // which company of the group is picked as the other side
    private String picked = "";        // the item of an order
    private String agreed = "";
    private ListTag matches = new ListTag();
    private EditBox text, number;

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    public GroupScreen(CompoundTag data) {
        super(Component.literal("Parent company"));
        update(data);
    }

    void update(CompoundTag d) {
        data = d;
        rows.clear();
        for (Tag t : d.getList("rows", Tag.TAG_COMPOUND)) rows.add(Row.fromTag((CompoundTag) t));
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
    }

    void found(CompoundTag d) { matches = d.getList("items", Tag.TAG_COMPOUND); }

    @Override protected void init() {
        fit(W, H);
        String a = text == null ? "" : text.getValue(), b = number == null ? "" : number.getValue();
        text = new EditBox(font, 0, 0, 180, 16, Component.literal("Name"));
        text.setMaxLength(32); text.setValue(a); text.visible = false;
        text.setResponder(s -> { if (form.equals("order")) { picked = ""; send("find", tag("q", s)); } });
        number = new EditBox(font, 0, 0, 90, 16, Component.literal("Number"));
        number.setMaxLength(10); number.setValue(b); number.visible = false;
        number.setFilter(s -> s.matches("[0-9]*"));
        addRenderableWidget(text);
        addRenderableWidget(number);
    }

    @Override public void removed() {
        net.indcomplex.client.hq.my.MyClient.back = null;
        super.removed();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (++ticks % 80 == 0 && ask == null && form.isEmpty()) send("refresh", new CompoundTag());
    }

    private static CompoundTag tag(String k, String v) { CompoundTag t = new CompoundTag(); t.putString(k, v); return t; }
    private static void send(String action, CompoundTag d) { PacketDistributor.sendToServer(new GroupNet.Req(action, d)); }

    private long num() {
        try { return Long.parseLong(number.getValue()); }
        catch (NumberFormatException e) { return 0; }
    }

    private void press(Row row, Action a) {
        if (a.id().equals("client:land")) { PacketDistributor.sendToServer(new LandNet.Req("open", new CompoundTag())); return; }
        if (a.id().equals("client:crew")) { PacketDistributor.sendToServer(new CampusNet.Req("open", a.args().copy())); return; }
        if (a.id().startsWith("form:")) {
            form = a.id().substring(5); formArgs = a.args().copy(); other = 0; picked = ""; agreed = ""; matches = new ListTag();
            number.setValue(form.equals("order") ? "1" : ""); text.setValue("");
            say = "";
            return;
        }
        if (a.confirm()) { askRow = row; ask = a; return; }
        say = "";
        send(a.id(), a.args());
    }

    /** The companies of the group except the one the form started from. */
    private List<CompoundTag> others() {
        String self = formArgs.getString(form.equals("money") ? "from" : "buyer");
        List<CompoundTag> l = new ArrayList<>();
        for (Tag t : data.getList("group", Tag.TAG_COMPOUND)) if (!((CompoundTag) t).getString("id").equals(self) && !(form.equals("order") && ((CompoundTag) t).getBoolean("holding"))) l.add((CompoundTag) t);
        return l;
    }

    private CompoundTag entryOf(String id) {
        for (Tag t : data.getList("group", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("id").equals(id)) return (CompoundTag) t;
        return new CompoundTag();
    }

    private String nameOf(String id) { return entryOf(id).getString("name"); }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), w); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        text.visible = false; number.visible = false;
        boolean over = ask == null && form.isEmpty();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        String money = "Your own money " + Money.fmt(data.getLong("own"));
        int room = net.indcomplex.client.hq.my.MyClient.back != null ? font.width("My Company") + 14 : 40;
        g.drawString(font, money, x + W - 50 - room - font.width(money), y + 6, TXT, false);
        String parent = data.getString("parent");
        g.drawString(font, font.plainSubstrByWidth(parent.isEmpty() ? "COMPANIES" : parent, W - 68 - room - font.width(money)), x + 7, y + 6, GOLD, false);
        button(g, x + W - 42, y + 3, 36, "Close", over && in(mx, my, x + W - 42, y + 3, 36, 14));
        hits.add(new Hit(x + W - 42, y + 3, 36, 14, this::onClose));
        if (net.indcomplex.client.hq.my.MyClient.back == null) {
            button(g, x + W - 82, y + 3, 36, "Home", over && in(mx, my, x + W - 82, y + 3, 36, 14));
            hits.add(new Hit(x + W - 82, y + 3, 36, 14, net.indcomplex.client.news.TabletApps::home));
        }
        if (net.indcomplex.client.hq.my.MyClient.back != null) {
            int bw = font.width("My Company") + 10, bx = x + W - 46 - bw;
            button(g, bx, y + 3, bw, "My Company", over && in(mx, my, bx, y + 3, bw, 14));
            hits.add(new Hit(bx, y + 3, bw, 14, net.indcomplex.client.hq.my.MyClient::reopen));
        }

        String note = say.isEmpty() ? "Money and goods move inside the group only. Partners keep their rights." : say;
        List<FormattedCharSequence> lines = wrap(note, W - 14);
        int shown = Math.min(6, lines.size()), foot = Math.max(FOOT, shown * 11 + 6);
        drawRows(g, x + 5, y + HEAD + 4, W - 13, H - HEAD - foot - 6, over ? mx : -1, over ? my : -1);

        g.fill(x, y + H - foot, x + W, y + H, BAR);
        for (int i = 0; i < shown; i++)
            g.drawString(font, lines.get(i), x + 7, y + H - foot + (shown == 1 ? 9 : 4) + i * 11, say.isEmpty() ? DIM : sayOk ? GREEN : RED, false);

        if (ask != null) drawAsk(g, x, y, mx, my);
        else if (!form.isEmpty()) drawForm(g, x, y, mx, my, pt);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void drawRows(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        if (rows.isEmpty()) { g.drawString(font, "Nothing here yet.", x + 6, y + 8, DIM, false); return; }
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

    private int height(Row r, int w) {
        int h = 5 + 11 + wrap(r.detail(), w).size() * 10;
        if (!r.alert().isEmpty()) h += wrap(r.alert(), w).size() * 10 + 1;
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
        int left = x + 7, iw = w - 12, cy = y + 4;
        g.drawString(font, font.plainSubstrByWidth(r.title(), iw), left, cy, TXT, false);
        cy += 12;
        for (FormattedCharSequence line : wrap(r.detail(), iw)) { g.drawString(font, line, left, cy, DIM, false); cy += 10; }
        if (!r.alert().isEmpty()) {
            cy += 1;
            for (FormattedCharSequence line : wrap(r.alert(), iw)) { g.drawString(font, line, left, cy, RED, false); cy += 10; }
        }
        if (r.actions().isEmpty()) return;
        cy += 2;
        int bx = left;
        for (Action a : r.actions()) {
            int bw = Math.min(iw, font.width(a.label()) + 12);
            if (bx > left && bx + bw > left + iw) { bx = left; cy += 16; }
            boolean seen = cy >= top && cy + 14 <= bottom;
            button(g, bx, cy, bw, a.label(), seen && in(mx, my, bx, cy, bw, 14));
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

    private void press(GuiGraphics g, int x, int y, int w, String label, int mx, int my, Runnable run) {
        button(g, x, y, w, label, in(mx, my, x, y, w, 14));
        hits.add(new Hit(x, y, w, 14, run));
    }

    private void drawAsk(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 260, bx = x + (W - bw) / 2, by = y + 70;
        List<FormattedCharSequence> lines = wrap(ask.label() + ": " + askRow.title().trim() + "?", bw - 20);
        int bh = 46 + lines.size() * 11;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        int cy = by + 10;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 11; }
        cy += 10;
        Action a = ask;
        press(g, bx + 30, cy, 90, "Yes, do it", mx, my, () -> { ask = null; say = ""; send(a.id(), a.args()); });
        press(g, bx + bw - 120, cy, 90, "No", mx, my, () -> ask = null);
        g.pose().popPose();
    }

    private void drawForm(GuiGraphics g, int x, int y, int mx, int my, float pt) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 300, bx = x + (W - bw) / 2, by = y + 24, bh = form.equals("order") ? 196 : form.equals("money") ? 160 : 108;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        List<CompoundTag> list = others();
        CompoundTag to = list.isEmpty() ? null : list.get(Math.floorMod(other, list.size()));
        int cy = by + 8;
        if (form.equals("found")) {
            g.drawString(font, "Name of the parent company", bx + 10, cy, TXT, false);
            field(g, text, bx + 10, cy + 14, mx, my, pt);
            press(g, bx + 10, by + bh - 22, 130, "Found it", mx, my, () -> {
                send("found", tag("name", text.getValue()));
                form = "";
            });
        } else if (form.equals("money")) {
            g.drawString(font, font.plainSubstrByWidth("Send money from " + nameOf(formArgs.getString("from")), bw - 20), bx + 10, cy, TXT, false);
            picker(g, bx + 10, cy + 14, bw - 20, "To", to, mx, my);
            g.drawString(font, "Amount $", bx + 10, cy + 40, DIM, false);
            number.setWidth(90);
            field(g, number, bx + 70, cy + 36, mx, my, pt);
            CompoundTag from = entryOf(formArgs.getString("from"));
            String payees = from.getString("payees"), key = "";
            boolean none = false;
            if (to != null && !payees.isEmpty() && num() > 0) {
                long reach = num() * from.getLong("myW") / Math.max(1, from.getLong("allW"));
                none = reach <= 0;
                key = to.getString("id") + ":" + num();
                String warn = none ? "You hold no share of " + from.getString("name") + " that would pay out, so nothing would reach " + to.getString("name") + "."
                        : "About " + Money.fmt(reach) + " reaches " + to.getString("name") + ". The other " + Money.fmt(num() - reach) + " is paid to " + payees + " for good.";
                int ly = cy + 56;
                for (FormattedCharSequence line : wrap(warn, bw - 20)) { g.drawString(font, line, bx + 10, ly, RED, false); ly += 10; }
            }
            String need = key;
            if (to != null && !none) press(g, bx + 10, by + bh - 22, 130, !need.isEmpty() && agreed.equals(need) ? "Yes, send it" : "Send it", mx, my, () -> {
                if (!need.isEmpty() && !agreed.equals(need)) { agreed = need; return; }   // shared company: a second press
                CompoundTag d = tag("from", formArgs.getString("from"));
                d.putString("to", to.getString("id")); d.putLong("amt", num());
                send("money", d);
                form = "";
            });
        } else {
            g.drawString(font, font.plainSubstrByWidth("Order for " + nameOf(formArgs.getString("buyer")) + ", at cost", bw - 20), bx + 10, cy, TXT, false);
            picker(g, bx + 10, cy + 14, bw - 20, "From", to, mx, my);
            g.drawString(font, "Item", bx + 10, cy + 36, DIM, false);
            field(g, text, bx + 40, cy + 32, mx, my, pt);
            g.drawString(font, "Count", bx + 228, cy + 36, DIM, false);
            number.setWidth(32);
            field(g, number, bx + 260, cy + 32, mx, my, pt);
            int ry = cy + 52;
            double unit = 0;
            for (int i = 0; i < Math.min(5, matches.size()); i++) {
                CompoundTag m = matches.getCompound(i);
                String id = m.getString("id");
                boolean sel = id.equals(picked);
                double each = m.getDouble("unit");
                if (sel) unit = each;
                g.fill(bx + 10, ry, bx + bw - 10, ry + 17, sel ? 0xFF2C4A37 : in(mx, my, bx + 10, ry, bw - 20, 17) ? 0xFF252E37 : PANEL);
                String price = (each < 10 ? String.format(java.util.Locale.US, "$%.2f", each) : Money.fmt(Math.round(each))) + " each";
                g.drawString(font, font.plainSubstrByWidth(m.getString("name"), bw - 36 - font.width(price)), bx + 14, ry + 5, TXT, false);
                g.drawString(font, price, bx + bw - 14 - font.width(price), ry + 5, DIM, false);
                hits.add(new Hit(bx + 10, ry, bw - 20, 17, () -> picked = id));
                ry += 18;
            }
            if (matches.isEmpty()) g.drawString(font, "Type part of the name of a machine-made item.", bx + 10, ry + 4, DIM, false);
            if (to != null && !picked.isEmpty() && num() > 0) {
                g.drawString(font, "Price " + Money.fmt(Math.max(1, (long) Math.ceil(unit * num() - 1e-9))) + ", paid at hand-over.", bx + 10, by + bh - 34, GREEN, false);
                press(g, bx + 10, by + bh - 20, 130, "Place the order", mx, my, () -> {
                    CompoundTag d = tag("buyer", formArgs.getString("buyer"));
                    d.putString("maker", to.getString("id")); d.putString("item", picked); d.putLong("qty", num());
                    send("order", d);
                    form = "";
                });
            }
        }
        press(g, bx + bw - 100, by + bh - (form.equals("order") ? 20 : 22), 90, "Back", mx, my, () -> form = "");
        g.pose().popPose();
    }

    private void picker(GuiGraphics g, int x, int y, int w, String label, CompoundTag to, int mx, int my) {
        String s = to == null ? "Put another company under the parent first." : label + ": " + to.getString("name") + "  (click to change)";
        press(g, x, y, w, s, mx, my, () -> other++);
    }

    private void field(GuiGraphics g, EditBox e, int x, int y, int mx, int my, float pt) {
        e.visible = true; e.setX(x); e.setY(y);
        e.render(g, mx, my, pt);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            h.run().run();
            return true;
        }
        return super.click(mx, my, b);   // the text fields
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (ask == null && form.isEmpty()) scroll.wheel(dy, 24);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && (ask != null || !form.isEmpty())) { ask = null; form = ""; return true; }   // Esc closes the question first
        return super.keyPressed(key, scan, mods);
    }
}
