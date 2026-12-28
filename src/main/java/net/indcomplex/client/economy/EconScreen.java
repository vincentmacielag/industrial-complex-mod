/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.economy;

import net.indcomplex.core.Companies;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Economy;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.function.Consumer;

/** The market terminal / tablet screen: Buy, Sell, Contracts, Exchange, Bank. All data comes from server snapshots. */
public class EconScreen extends net.indcomplex.client.news.FitScreen {
    // palette
    private static final int BG = 0xF2141922, HEAD = 0xFF0C1016, LINE = 0xFF2A3342, ROW = 0xFF1B222D, ROW_ALT = 0xFF171D27, SEL = 0xFF263B52,
            TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, BTN_GO = 0xFF1E7B4C, BTN_GO_HI = 0xFF27A064, BTN_OFF = 0xFF222A36;

    private static final String[] TABS = {"buy", "sell", "contracts", "exchange", "bank"};
    private static final String[] TAB_NAMES = {"BUY", "SELL", "CONTRACTS", "EXCHANGE", "BANK"};

    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private record Area(int x, int y, int w, int h, String key) {}

    private final List<Zone> zones = new ArrayList<>();
    private final java.util.Map<String, Runnable> named = new java.util.LinkedHashMap<>();   // for AutoTest: buttons by label
    public boolean press(String label) { Runnable r = named.get(label); if (r != null) r.run(); return r != null; }
    /** For AutoTest: what the amount box holds, what would be bought, and the server's limit if it sent one. */
    public String debug() {
        if (tab.equals("contracts")) {
            long my = -1; for (CompoundTag c : contracts()) if (c.getInt("cid") == selContract) my = c.getLong("my");
            return "contract=" + selContract + " bidbox='" + bidBox.getValue() + "' focused=" + bidBox.isFocused() + " shown=" + bidBox.visible + " scroll=" + scroll.getOrDefault("cdet", 0) + " mybid=" + my + " msg='" + st.getString("msg") + "' section=" + ContractView.section + " sort=" + ContractView.sort + " filter=" + ContractView.filter + " canonly=" + ContractView.canOnly + " rows=" + contracts().size() + " of=" + allContracts().size() + " top=" + conTop;
        }
        var q = st.getCompound("quotes"); return "item=" + selItem + " box='" + qtyBox.getValue() + "' focused=" + qtyBox.isFocused() + " qty=" + qty() + " limit=" + (q.contains("qty") ? q.getInt("qty") : "-");
    }
    /** For AutoTest: select a contract the player can place a sealed bid on (quick = a quick job instead). */
    public boolean pick(boolean quick) {
        for (CompoundTag c : contracts()) {
            if (c.getInt("state") != ContractBoard.S_BIDDING || (c.getInt("kind") == ContractBoard.QUICK) != quick || ContractView.locked(c, st.getInt("tier"))) continue;
            selContract = c.getInt("cid");
            return true;
        }
        return false;
    }
    public boolean pickFrom(String issuer) {
        for (CompoundTag c : contracts()) if (c.getInt("state") == ContractBoard.S_BIDDING && c.toString().contains(issuer)) { selContract = c.getInt("cid"); return true; }
        return false;
    }
    /** For AutoTest: a real left click in the bid box, when it is in view. */
    public boolean clickBid() { return bidBox.visible && mouseClicked((bidBox.getX() + 4) * sc, (bidBox.getY() + 4) * sc, 0); }
    private final List<Area> areas = new ArrayList<>();
    private final Map<String, Integer> scroll = new HashMap<>();
    private final Map<String, ItemStack> stacks = new HashMap<>();
    private ItemStack tip = ItemStack.EMPTY;

    CompoundTag st = new CompoundTag();
    private String tab = "buy";
    private String chip = "ALL";
    private String selItem = "";
    private int selContract = -1;
    private int detCid = -1;   // contract whose details are shown: scroll and bid box start over only when this changes
    private int clipT = 0, clipB = Integer.MAX_VALUE;   // while a scroll area is drawn: buttons and boxes only answer inside it
    private int bidT, bidB;    // the contract details' visible band (the bid box can't be clicked outside it)
    private int selSlot = -1;
    private int conTop = -1, conSel = -1;   // contract at the top of the list and the selected one, to hold them through a refresh
    private int conOff = -1;               // row offset drawn last: if it differs, the player scrolled
    private String drop = "";              // open dropdown: "", "sec" or "sort"
    private String exSub = "stocks";
    private String selStock = "";
    private boolean dirtyQuote;
    private int quoteDelay;
    private int sentQty = -1;
    private String sentItem = "";

    private final EditBox qtyBox, bidBox, priceBox, exQtyBox, findBox;
    private boolean chipPicked;   // a section was just clicked: the selection has to be in it
    private String selAway = "";   // the search result this terminal can't sell, clicked for its reason
    private int px, py, pw, ph;

    public EconScreen() {
        super(Component.literal("Market"));
        qtyBox = box("1", 6); qtyBox.setResponder(s -> dirtyQuote = true);
        bidBox = box("", 9);
        priceBox = box("", 9);
        exQtyBox = box("", 4);
        findBox = box("", 32); findBox.setFilter(s -> true);
        findBox.setResponder(s -> { scroll.put("buy", 0); scroll.put("sell", 0); selAway = ""; dirtyQuote = true; quoteDelay = 3; });
    }
    private String find() { return findBox.getValue().trim().toLowerCase(java.util.Locale.ROOT); }
    private boolean matches(String id) { return name(id).toLowerCase(java.util.Locale.ROOT).contains(find()); }
    /** The search box, 12 high, with its clear button. */
    private void findField(GuiGraphics g, int mx, int my, int x, int y, int w) {
        int bw = w - 13;
        findBox.setX(x + 3); findBox.setY(y + 2); findBox.setWidth(bw - 6); findBox.setHeight(10);
        findBox.visible = true;
        g.fill(x, y, x + bw, y + 12, 0xFF0B0E13);
        g.renderOutline(x, y, bw, 12, findBox.isFocused() ? AMBER : LINE);
        if (findBox.getValue().isEmpty() && !findBox.isFocused()) txt(g, "search", x + 4, y + 2, 0xFF4B5667);
        findBox.render(g, 0, 0, 0);
        button(g, mx, my, x + w - 12, y, 12, 12, "x", false, !findBox.getValue().isEmpty(), () -> findBox.setValue(""));
    }

    private EditBox box(String v, int max) {
        EditBox b = new EditBox(Minecraft_font(), 0, 0, 50, 14, Component.empty());
        b.setMaxLength(max);
        b.setFilter(s -> s.matches("\\d*"));
        b.setValue(v);
        b.setBordered(false);
        b.setTextColor(TEXT);
        b.visible = false;
        return b;
    }
    private static Font Minecraft_font() { return net.minecraft.client.Minecraft.getInstance().font; }

    @Override protected void init() {
        for (EditBox b : List.of(qtyBox, bidBox, priceBox, exQtyBox, findBox)) addWidget(b);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override public void removed() {
        super.removed();
        act("close", t -> { });
    }

    // ------------------------------------------------------------------ data in / out

    public void apply(CompoundTag t) {
        st = t;
        String want = t.getString("tab");
        if (!want.isEmpty() && t.getBoolean("open")) { tab = want; }
        if (t.getBoolean("open") && (want.isEmpty() || want.equals("buy")) && t.contains("buy") && t.getList("buy", Tag.TAG_COMPOUND).isEmpty()) tab = "sell";   // a place that only buys (Miners' Exchange) opens on SELL
        if (t.getBoolean("open") && t.getString("chip").isEmpty()) { chip = "ALL"; selItem = ""; }
        if (t.getBoolean("open") && !t.getString("chip").isEmpty()) {
            chip = t.getString("chip");
            selItem = "";
            for (Tag b : t.getList("buy", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) b;
                if (e.getString("cat").equals(chip)) { selItem = e.getString("id"); break; }
            }
            dirtyQuote = true;
        }
        if (selItem.isEmpty() || !hasBuyItem(selItem)) {
            ListTag buy = t.getList("buy", Tag.TAG_COMPOUND);
            selItem = "";
            for (Tag b : buy) { selItem = ((CompoundTag) b).getString("id"); break; }
            dirtyQuote = true;
        }
        if (t.getBoolean("open")) dirtyQuote = true;
    }
    private boolean hasBuyItem(String id) {
        for (Tag b : st.getList("buy", Tag.TAG_COMPOUND)) if (((CompoundTag) b).getString("id").equals(id)) return true;
        return false;
    }

    private int typed() { try { return Integer.parseInt(qtyBox.getValue()); } catch (NumberFormatException e) { return 0; } }   // as typed; empty = 0
    private int qty() { return Math.max(1, Math.min(2304, typed())); }
    /** - and + step from the typed number (0 or an empty box + 1 gives 1). */
    private void step(int by) { qtyBox.setValue(String.valueOf(Math.max(1, Math.min(2304, Math.min(2304, typed()) + by)))); }

    void act(String action, Consumer<CompoundTag> fill) {
        CompoundTag a = new CompoundTag();
        a.putString("tab", tab);
        a.putString("item", selItem);
        a.putInt("qty", qty());
        a.putBoolean("find", !find().isEmpty());
        fill.accept(a);
        PacketDistributor.sendToServer(new EconNet.ActPayload(action, a));
        sentQty = qty(); sentItem = selItem;
    }

    private int live;
    @Override public void tick() {
        if (dirtyQuote && --quoteDelay <= 0) { dirtyQuote = false; quoteDelay = 3; act("refresh", t -> { }); live = 0; }
        else if (++live > 200) { live = 0; act("refresh", t -> { }); }
    }

    // ------------------------------------------------------------------ helpers

    ItemStack stack(String id) {
        return stacks.computeIfAbsent(id, k -> new ItemStack(Prices.item(k)));
    }
    String name(String id) { return stack(id).getHoverName().getString(); }
    private String company(String id) { var c = Companies.get(id); return c == null ? id : c.name(); }

    String clip(String s, int w) {
        Font f = font;
        if (f.width(s) <= w) return s;
        return f.plainSubstrByWidth(s, Math.max(0, w - f.width(".."))) + "..";
    }
    /** Word-wrap to a pixel width, at most maxLines lines (last one is clipped). */
    List<String> wrap(String s, int w, int maxLines) {
        List<String> out = new ArrayList<>();
        String cur = "";
        for (String word : s.split(" ")) {
            String t = cur.isEmpty() ? word : cur + " " + word;
            if (font.width(t) <= w || cur.isEmpty()) cur = t;
            else { out.add(cur); cur = word; }
        }
        if (!cur.isEmpty()) out.add(cur);
        while (out.size() > maxLines) { out.set(maxLines - 1, out.get(maxLines - 1) + " " + out.remove(maxLines)); }
        for (int i = 0; i < out.size(); i++) out.set(i, clip(out.get(i), w));
        return out;
    }
    /** Text that wraps inside w; returns the height it took beyond one line. */
    private int txtW(GuiGraphics g, String s, int x, int y, int w, int c) {
        List<String> l = wrap(s, w, 3);
        for (int i = 0; i < l.size(); i++) txt(g, l.get(i), x, y + i * 10, c);
        return Math.max(0, l.size() - 1) * 10;
    }
    void txt(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    void txtR(GuiGraphics g, String s, int xr, int y, int c) { g.drawString(font, s, xr - font.width(s), y, c, false); }
    void txtC(GuiGraphics g, String s, int xc, int y, int c) { g.drawString(font, s, xc - font.width(s) / 2, y, c, false); }

    boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, boolean enabled, Runnable r) {
        int zy = Math.max(y, clipT), zh = Math.min(y + h, clipB) - zy;   // the part that is in view
        boolean hov = enabled && zh > 0 && in(mx, my, x, zy, w, zh);
        int c = !enabled ? BTN_OFF : go ? (hov ? BTN_GO_HI : BTN_GO) : (hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + h, c);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        txtC(g, label, x + w / 2, y + (h - 8) / 2, enabled ? TEXT : 0xFF5C677A);
        if (enabled && zh > 0) { zones.add(new Zone(x, zy, w, zh, r)); named.put(label, r); }
    }
    void zone(int x, int y, int w, int h, Runnable r) { zones.add(new Zone(x, y, w, h, r)); }

    private void field(GuiGraphics g, EditBox b, int x, int y, int w, String hint) {
        if (y + 14 <= clipT || y >= clipB) { b.setFocused(false); return; }   // scrolled out of view: keeps its text, takes no input
        b.setX(x + 3); b.setY(y + 3); b.setWidth(w - 6); b.setHeight(10);
        b.visible = true;
        g.fill(x, y, x + w, y + 14, 0xFF0B0E13);
        g.renderOutline(x, y, w, 14, b.isFocused() ? AMBER : LINE);
        if (b.getValue().isEmpty() && !b.isFocused() && hint != null) txt(g, hint, x + 4, y + 3, 0xFF4B5667);
        b.render(g, 0, 0, 0);
    }

    int scrollOf(String key, int total, int visible) {
        int max = Math.max(0, total - visible);
        int v = Math.max(0, Math.min(max, scroll.getOrDefault(key, 0)));
        scroll.put(key, v);
        return v;
    }
    void scrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int off) {
        if (total <= visible) return;
        g.fill(x, y, x + 3, y + h, 0xFF10151C);
        int th = Math.max(8, h * visible / total);
        int ty = y + (h - th) * off / Math.max(1, total - visible);
        g.fill(x, ty, x + 3, ty + th, 0xFF5A6B85);
    }

    private static String dur(long ticks) {
        if (ticks <= 0) return "now";
        long s = ticks / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }
    private static String grade(int g) { return g < 0 ? "" : g == 0 ? "A" : g == 1 ? "B" : "C"; }

    // ------------------------------------------------------------------ render

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(400, 232);
        zones.clear(); named.clear(); areas.clear(); tip = ItemStack.EMPTY;
        for (EditBox b : List.of(qtyBox, bidBox, priceBox, exQtyBox, findBox)) b.visible = false;
        g.fill(0, 0, width, height, 0x99000000);
        pw = Math.min(width - 8, 408); ph = Math.min(height - 8, 252);
        px = (width - pw) / 2; py = (height - ph) / 2;
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF3A465A);
        g.fill(px, py, px + pw, py + ph, BG);

        // header
        g.fill(px, py, px + pw, py + 24, HEAD);
        g.fill(px, py + 24, px + pw, py + 25, AMBER);
        String ctx = st.getString("ctx");
        boolean person = st.getBoolean("person");
        txt(g, "INDUSTRIAL EXCHANGE", px + 8, py + 4, AMBER);
        String sub = person && !ctx.isEmpty() ? "At " + company(ctx) + ": -5%, no shipping"
                : (st.getInt("shipPct") == 0 ? "Online terminal  (shipping waived: comms)" : "Online terminal  +" + st.getInt("shipPct") + "% shipping");
        txt(g, clip(sub, pw - 150), px + 8, py + 14, DIM);
        String bal = Money.fmt(st.getLong("bal"));
        g.pose().pushPose();
        g.pose().translate(px + pw - 8, py + 3, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.drawString(font, bal, -font.width(bal), 0, GREEN, false);
        g.pose().popPose();
        txtR(g, "balance", px + pw - 8, py + 15, DIM);

        // tabs
        int tx = px + 6, tw = (pw - 12) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            final String key = TABS[i];
            boolean on = tab.equals(key);
            int x = tx + i * tw;
            g.fill(x, py + 28, x + tw - 2, py + 44, on ? 0xFF22304A : (in(mx, my, x, py + 28, tw - 2, 16) ? 0xFF1B2433 : 0xFF121821));
            if (on) g.fill(x, py + 42, x + tw - 2, py + 44, AMBER);
            txtC(g, TAB_NAMES[i], x + (tw - 2) / 2, py + 32, on ? TEXT : DIM);
            Runnable go = () -> { CustomersView.open = false; if (!tab.equals(key)) findBox.setValue(""); tab = key; scroll.clear(); drop = ""; conOff = -1; };
            zone(x, py + 28, tw - 2, 16, go); named.put(TAB_NAMES[i], go);
        }

        int cx = px + 8, cy = py + 50, cw = pw - 16, ch = ph - 50 - 18;
        switch (tab) {
            case "buy" -> drawBuy(g, mx, my, cx, cy, cw, ch);
            case "sell" -> drawSell(g, mx, my, cx, cy, cw, ch);
            case "contracts" -> drawContracts(g, mx, my, cx, cy, cw, ch);
            case "exchange" -> drawExchange(g, mx, my, cx, cy, cw, ch);
            default -> drawBank(g, mx, my, cx, cy, cw, ch);
        }

        // footer / status
        g.fill(px, py + ph - 16, px + pw, py + ph, HEAD);
        boolean showHome = !st.getBoolean("person") && net.indcomplex.core.Lanes.on("menus");
        int footMax = pw - (showHome ? 114 : 68);
        String msg = st.getString("msg");
        if (!msg.isEmpty()) txt(g, clip(msg, footMax), px + 8, py + ph - 12, st.getBoolean("ok") ? GREEN : RED);
        else {
            ListTag evs = st.getList("events", Tag.TAG_STRING);
            if (!evs.isEmpty()) {
                String e = evs.getString((int) ((System.currentTimeMillis() / 3500) % evs.size()));
                txt(g, clip("EVENT: " + e, footMax), px + 8, py + ph - 12, AMBER);
            } else txt(g, clip("Prices change every day. Sealed bids: lowest wins.", footMax), px + 8, py + ph - 12, 0xFF55627A);
        }
        txtR(g, "Esc: close", px + pw - 8, py + ph - 12, 0xFF55627A);
        if (showHome)
            button(g, mx, my, px + pw - 100, py + ph - 14, 36, 12, "Home", true, true, net.indcomplex.client.news.TabletApps::home);

        if (!tip.isEmpty()) g.renderTooltip(font, tip, mx, my);
    }

    private void iconTip(GuiGraphics g, int mx, int my, ItemStack s, int x, int y) {
        g.renderItem(s, x, y);
        if (in(mx, my, x, y, 16, 16)) tip = s;
    }

    // ------------------------------------------------------------------ BUY

    private void drawBuy(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        int lw = 170;
        String[][] chips = {{"ALL", "All"}, {"METAL", "Metal"}, {"PARTS", "Parts"}, {"TOOLING", "Tools"}, {"MACHINE", "Machines"}, {"BLOCK", "Blocks"}, {"MATERIAL", "Materials"}, {"FOOD", "Food"}};
        // two rows of 4 equal chips
        int per = 4, cw = (lw - (per - 1) * 2) / per;
        findField(g, mx, my, x, y - 3, lw);
        String q0 = find();
        boolean finding = !q0.isEmpty();
        for (int i = 0; i < chips.length; i++) {
            final String k = chips[i][0];
            boolean on = !finding && chip.equals(k);
            int cxp = x + (i % per) * (cw + 2), cyp = y + 10 + (i / per) * 13;
            g.fill(cxp, cyp, cxp + cw, cyp + 12, on ? 0xFF2D4466 : 0xFF161C26);
            txtC(g, chips[i][1], cxp + cw / 2, cyp + 2, on ? TEXT : DIM);
            zone(cxp, cyp, cw, 12, () -> { findBox.setValue(""); chip = k; chipPicked = true; scroll.put("buy", 0); });
        }
        List<CompoundTag> items = new ArrayList<>();
        for (Tag t : st.getList("buy", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            String c = e.getString("cat");
            boolean ok = switch (chip) {
                case "METAL" -> c.equals(Prices.METAL) || c.equals(Prices.SCRAP);
                case "PARTS" -> c.equals(Prices.BOUGHT) || c.equals(Prices.PART) || c.equals(Prices.PRODUCT) || c.equals(Prices.GEAR);
                case "TOOLING" -> c.equals(Prices.TOOLING);
                case "MACHINE" -> c.equals(Prices.MACHINE);
                case "BLOCK" -> c.equals(Prices.BLOCK);
                case "MATERIAL" -> c.equals(Prices.MATERIAL);
                case "FOOD" -> c.equals(Prices.FOOD);
                default -> true;
            };
            if (finding ? matches(e.getString("id")) : ok) items.add(e);
        }
        int sold = items.size();
        if (finding) for (Tag t : st.getList("away", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            if (!stack(e.getString("id")).isEmpty() && matches(e.getString("id"))) items.add(e);
        }
        boolean shown = false;
        for (int i = 0; i < sold; i++) shown |= items.get(i).getString("id").equals(selItem);
        if (!shown && sold > 0 && selAway.isEmpty() && (finding || chipPicked)) {
            selItem = items.get(0).getString("id"); shown = true;
            qtyBox.setValue("1"); dirtyQuote = true; quoteDelay = 3; scroll.put("quote", 0);
        }
        chipPicked = false;
        String more = !finding && chip.equals("MACHINE") ? st.getString("moreMachines") : "";
        // why a result can't be bought here: the clicked one, or the first when nothing found is for sale
        CompoundTag why = null;
        for (CompoundTag e : items) if (e.contains("note") && (e.getString("id").equals(selAway) || (why == null && sold == 0))) why = e;
        if (why != null) more = name(why.getString("id")) + ": " + why.getString("note");
        List<String> moreLines = more.isEmpty() ? List.of() : wrap(more, lw - 8, 7);
        int ly = y + 38, lh = h - 38 - moreLines.size() * 10, rows = lh / 18;
        areas.add(new Area(x, ly, lw, lh, "buy"));
        int off = scrollOf("buy", items.size(), rows);
        g.fill(x, ly, x + lw, ly + lh, 0xFF10151C);
        clip(g, x, ly, x + lw, ly + lh);
        for (int i = 0; i < rows && i + off < items.size(); i++) {
            CompoundTag e = items.get(i + off);
            String id = e.getString("id");
            int ry = ly + i * 18;
            boolean away = e.contains("note");
            boolean sel = away ? id.equals(selAway) : selAway.isEmpty() && id.equals(selItem);
            g.fill(x, ry, x + lw - 4, ry + 18, sel ? SEL : (in(mx, my, x, ry, lw - 4, 18) ? 0xFF1D2733 : (i % 2 == 0 ? ROW : ROW_ALT)));
            if (sel) g.fill(x, ry, x + 2, ry + 18, AMBER);
            g.renderItem(stack(id), x + 3, ry + 1);
            String price = away ? (e.getBoolean("walk") ? "in person" : "not met") : Money.fmt(e.getLong("from"));
            txt(g, clip(name(id), Math.min(lw - 74, lw - 35 - font.width(price))), x + 23, ry + 5, away ? DIM : TEXT);   // a long price takes room from the name
            txtR(g, price, x + lw - 8, ry + 5, away ? AMBER : GREEN);
            Runnable pick = away ? () -> selAway = id : () -> { selAway = ""; selItem = id; dirtyQuote = true; quoteDelay = 0; scroll.put("quote", 0); };
            zone(x, ry, lw - 4, 18, pick); named.put("#" + (i + off), pick);
        }
        g.disableScissor();
        scrollbar(g, x + lw - 3, ly, lh, items.size(), rows, off);
        if (items.isEmpty()) {
            List<String> none = wrap(finding ? "Nothing matches \"" + findBox.getValue().trim() + "\". No shop sells it." : "Nothing for sale here.", lw - 16, 4);
            for (int i = 0; i < none.size(); i++) txt(g, none.get(i), x + 8, ly + 8 + i * 10, DIM);
        }
        for (int i = 0; i < moreLines.size(); i++) txt(g, moreLines.get(i), x + 2, ly + lh + 2 + i * 10, AMBER);

        // right pane
        int rx = x + lw + 10, rw = w - lw - 10;
        if (finding && !selAway.isEmpty()) { txt(g, clip(name(selAway), rw), rx, y + 6, AMBER); txt(g, "Can't be bought here.", rx, y + 18, DIM); return; }
        if (finding && !shown) { txt(g, items.isEmpty() ? "Nothing found" : "Nothing to buy for this search.", rx, y + 6, DIM); return; }
        if (selItem.isEmpty()) { txt(g, "Select an item on the left.", rx, y + 6, DIM); return; }
        ItemStack ss = stack(selItem);
        iconTip(g, mx, my, ss, rx, y);
        txt(g, clip(name(selItem), rw - 24), rx + 22, y, AMBER);
        long set = net.indcomplex.economy.Catalog.fixed(selItem);
        txt(g, (set > 0 ? "Fixed price " + Money.fmt(set) : "List price " + Money.fmt(net.indcomplex.economy.PriceRules.ASKS.getOrDefault(selItem, Prices.base(selItem)))) + "  |  " + catName(Prices.cat(selItem)), rx + 22, y + 10, DIM);

        int qy = y + 24;
        txt(g, "Qty", rx, qy + 3, DIM);
        int qx = rx + 22;
        button(g, mx, my, qx, qy, 12, 14, "-", false, true, () -> step(hasShiftDown() ? -10 : -1));
        field(g, qtyBox, qx + 14, qy, 38, null);
        button(g, mx, my, qx + 54, qy, 12, 14, "+", false, true, () -> step(hasShiftDown() ? 10 : 1));
        int[] presets = {1, 16, 64, 256};
        for (int i = 0; i < presets.length; i++) {
            final int pv = presets[i];
            button(g, mx, my, qx + 68 + i * 24, qy, 22, 14, String.valueOf(pv), qty() == pv, true, () -> qtyBox.setValue(String.valueOf(pv)));
        }
        net.indcomplex.machine.MachineType mt = net.indcomplex.machine.MakesIndex.typeOf(ss.getItem());
        String mk = mt == null ? "" : net.indcomplex.machine.MakesIndex.makes(mt, 6);
        List<String> mkLines = mk.isEmpty() ? List.of() : wrap("Makes: " + mk, rw, 3);
        if (mkLines.isEmpty()) txt(g, set > 0 ? "Fixed price: never on sale, no bulk discount" : "Bulk: 16+ 5% off, 64+ 12% off", rx, qy + 18, 0xFF5E6B80);
        else for (int i = 0; i < mkLines.size(); i++) txt(g, mkLines.get(i), rx, qy + 18 + i * 10, 0xFF7DD3A0);

        // quote table
        int ty = qy + 32 + Math.max(0, mkLines.size() - 1) * 10;
        g.fill(rx, ty, rx + rw, ty + 12, HEAD);
        txt(g, "SUPPLIER QUOTES  cheapest first", rx + 4, ty + 2, BLUE);
        CompoundTag q = st.getCompound("quotes");
        int btnW = 32, totalR = rx + rw - btnW - 6, unitR = totalR - 50;
        ListTag rowsT = q.getList("rows", Tag.TAG_COMPOUND);
        int totalW = 40, unitW = 40;   // the columns as wide as their longest amount
        for (int i = 0; i < rowsT.size(); i++) {
            totalW = Math.max(totalW, font.width(Money.fmt(rowsT.getCompound(i).getLong("total"))) + 4);
            unitW = Math.max(unitW, font.width(Money.fmt(rowsT.getCompound(i).getLong("unit"))) + 4);
        }
        boolean showEach = qty() > 1 && totalW <= 46 && unitW <= 46;   // millions: the total alone, or the name has no room
        int hy = ty + 14;
        txt(g, "Supplier", rx + 16, hy, 0xFF5E6B80); if (showEach) txtR(g, "Each", unitR, hy, 0xFF5E6B80); txtR(g, "Total", totalR, hy, 0xFF5E6B80);
        int rowY = hy + 11;
        int rep = st.getInt("tier");
        int fit = Math.max(1, Math.floorDiv(y + h - 38 - rowY, 17) + 1), qoff = scrollOf("quote", rowsT.size(), fit);
        areas.add(new Area(rx, rowY, rw, fit * 17, "quote"));
        scrollbar(g, rx + rw + 1, rowY, fit * 17 - 1, rowsT.size(), fit, qoff);
        for (int i = qoff; i < rowsT.size() && i < qoff + fit; i++) {
            CompoundTag r = rowsT.getCompound(i);
            boolean best = i == 0;
            boolean locked = r.getInt("tierReq") > rep;
            g.fill(rx, rowY, rx + rw, rowY + 16, best ? 0xFF1D3B2A : (i % 2 == 0 ? ROW : ROW_ALT));
            if (best) g.fill(rx, rowY, rx + 2, rowY + 16, GREEN);
            if (best) g.fill(rx + 3, rowY + 3, rx + 12, rowY + 13, GREEN);
            txt(g, (i + 1) + "", rx + 5, rowY + 4, best ? 0xFF06220F : DIM);
            int nameW = (showEach ? unitR - unitW : totalR - totalW) - 4 - (rx + 16);
            txt(g, clip(r.getString("name"), nameW), rx + 16, rowY + 4, locked ? 0xFF5C677A : (best ? 0xFFFFFFFF : TEXT));
            if (font.width(r.getString("name")) > nameW && in(mx, my, rx + 16, rowY, nameW, 16)) g.renderTooltip(font, Component.literal(r.getString("name")), mx, my);
            if (showEach) txtR(g, Money.fmt(r.getLong("unit")), unitR, rowY + 4, locked ? 0xFF5C677A : DIM);
            txtR(g, Money.fmt(r.getLong("total")), totalR, rowY + 4, locked ? 0xFF5C677A : (best ? GREEN : TEXT));
            final String sup = r.getString("sup");
            if (locked) button(g, mx, my, rx + rw - btnW - 2, rowY + 1, btnW, 14, "T" + r.getInt("tierReq"), false, false, () -> { });
            else button(g, mx, my, rx + rw - btnW - 2, rowY + 1, btnW, 14, "Buy", best, true, () -> act("buy", t -> { t.putString("sup", sup); }));
            rowY += 17;
        }
        if (rowsT.isEmpty()) txt(g, "No known supplier stocks this today.", rx + 4, rowY + 4, DIM);
        int hidden = q.getInt("hidden");
        if (hidden > 0) txt(g, clip("+" + hidden + " more: meet their reps in town", rw - 2), rx + 2, Math.min(rowY + 1, y + h - 20), AMBER);
        int shipPct = st.getInt("shipPct");
        txt(g, shipPct > 0 ? "Prices include " + shipPct + "% online shipping" : shipPct < 0 ? "Includes 5% walk-in discount" : "Shipping waived (comms satellite)", rx + 2, y + h - 10, 0xFF5E6B80);
        // The box keeps what was typed. Only a number over the limit is brought down (the server sends qty when it had to limit: machines),
        // once the player has left the box. Never raised: an older answer must not undo -, + or a preset.
        int max = q.contains("qty") && q.getString("id").equals(selItem) ? q.getInt("qty") : 2304;
        if (typed() > max && !qtyBox.isFocused()) qtyBox.setValue(String.valueOf(max));
    }

    private static String catName(String c) {
        return switch (c) {
            case "METAL" -> "Metal stock"; case "SCRAP" -> "Scrap"; case "PART" -> "Machined part"; case "BOUGHT" -> "Bought component";
            case "TOOLING" -> "Tooling"; case "MACHINE" -> "Machine"; case "BLOCK" -> "Building block"; case "MATERIAL" -> "Raw material"; case "FOOD" -> "Farm and food"; case "ARMS" -> "Arms"; case "GEAR" -> "Armor/tool"; default -> "Product";
        };
    }

    // ------------------------------------------------------------------ SELL

    private void drawSell(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        boolean person = st.getBoolean("person");
        txt(g, person ? "Selling to " + company(st.getString("ctx")) + " only" : "Best offer from every buyer, highest first", x, y, BLUE);
        List<CompoundTag> rows = new ArrayList<>(); int other = 0;
        for (Tag t : st.getList("inv", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            if (e.getLong("unit") > 0) rows.add(e); else other++;
        }
        rows.sort((a, b) -> Long.compare(cents(b) * b.getInt("count"), cents(a) * a.getInt("count")));
        long bulkC = 0; int bulkN = 0;
        for (CompoundTag e : rows) if (e.getBoolean("bulk")) { bulkC += cents(e) * e.getInt("count"); bulkN++; }
        String bl = "Sell all materials  " + Money.fmt(bulkC / 100);
        int bw = font.width(bl) + 12;
        button(g, mx, my, x + w - bw, y - 3, bw, 13, bl, true, bulkN > 0, () -> act("sellall", t -> { }));
        int hy = y + 12;
        g.fill(x, hy, x + w, hy + 12, HEAD);
        txt(g, "ITEM  /  BEST BUYER", x + 24, hy + 2, 0xFF5E6B80);
        int btnW = 36;
        int bx1 = x + w - 8 - btnW, bx2 = bx1 - btnW - 3;
        int totalR = bx2 - 8, eachR = totalR - 54;
        txtR(g, "TOTAL", totalR, hy + 2, 0xFF5E6B80);
        txtR(g, "EACH", eachR, hy + 2, 0xFF5E6B80);
        findField(g, mx, my, x + 134, hy, 86);
        boolean finding = !find().isEmpty();
        if (finding) rows.removeIf(e -> !matches(e.getString("id")));
        int ly = hy + 14, lh = h - 14 - 12 - 12, rh = 22, vis = Math.max(1, lh / rh);
        areas.add(new Area(x, ly, w, lh, "sell"));
        int off = scrollOf("sell", rows.size(), vis);
        g.fill(x, ly, x + w, ly + lh, 0xFF10151C);
        clip(g, x, ly, x + w, ly + lh);
        for (int i = 0; i < vis && i + off < rows.size(); i++) {
            CompoundTag e = rows.get(i + off);
            String id = e.getString("id");
            int ry = ly + i * rh;
            g.fill(x, ry, x + w - 4, ry + rh, i % 2 == 0 ? ROW : ROW_ALT);
            ItemStack s = stack(id).copyWithCount(e.getInt("count"));
            g.renderItem(s, x + 3, ry + 3);
            g.renderItemDecorations(font, s, x + 3, ry + 3);
            if (in(mx, my, x + 3, ry + 3, 16, 16)) tip = s;
            String gr = grade(e.getInt("g"));
            String label = name(id) + (gr.isEmpty() ? "" : "  [" + gr + (e.getBoolean("insp") ? "" : "?") + "]");
            int nameW = eachR - 40 - (x + 24);
            txt(g, clip(label, nameW), x + 24, ry + 3, TEXT);
            long unit = e.getLong("unit"), total = cents(e) * e.getInt("count") / 100;
            if (e.contains("warn")) txt(g, clip(e.getString("buyer") + ": " + e.getString("warn"), nameW), x + 24, ry + 12, RED);   // 043 sides
            String sub = e.contains("warn") ? "" : e.getString("buyer") + (e.contains("unit2") ? "  (next best " + Money.fmt(e.getLong("unit2")) + ")" : "");
            txt(g, clip(sub, nameW), x + 24, ry + 12, 0xFF6C8AA8);
            txtR(g, cents(e) % 100 != 0 && cents(e) < 10000 ? String.format("$%d.%02d", cents(e) / 100, cents(e) % 100) : Money.fmt(unit), eachR, ry + 7, TEXT);
            txtR(g, Money.fmt(total), totalR, ry + 7, GREEN);
            final int slot = e.getInt("slot");
            if (e.getInt("count") > 1) button(g, mx, my, bx2, ry + 4, btnW, 14, "x1", false, true, () -> act("sell", t -> { t.putInt("slot", slot); t.putString("item", id); t.putInt("count", 1); }));
            button(g, mx, my, bx1, ry + 4, btnW, 14, e.getInt("count") > 1 ? "All" : "Sell", true, true, () -> act("sell", t -> { t.putInt("slot", slot); t.putString("item", id); t.putInt("count", 0); }));
        }
        g.disableScissor();
        scrollbar(g, x + w - 3, ly, lh, rows.size(), vis, off);
        if (rows.isEmpty()) txt(g, finding ? "Nothing you can sell matches." : person ? "Nothing in your inventory interests them." : "Nothing in your inventory can be sold. Carry finished goods here first.", x + 8, ly + 8, DIM);
        txt(g, "Graded parts pay A x1.3, B x1.0, C x0.75, uninspected x0.9", x, y + h - 10, 0xFF5E6B80);
        if (other > 0) txtR(g, other + " stack" + (other > 1 ? "s" : "") + " unsellable", x + w, y + h - 10, 0xFF5E6B80);
    }
    /** Price of one in cents (normal Minecraft items can be worth less than a dollar each). */
    private static long cents(CompoundTag e) { return e.contains("uc") ? e.getLong("uc") : e.getLong("unit") * 100; }

    // ------------------------------------------------------------------ CONTRACTS

    private List<CompoundTag> allContracts() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : st.getList("contracts", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        return out;
    }
    private List<CompoundTag> contracts() { return ContractView.rows(allContracts(), st.getInt("tier")); }

    /** After a new filter, section or sort: the dropdown closes, the list starts at the top and its first row is selected. */
    void conChanged() { drop = ""; conTop = -1; conOff = -1; conSel = -1; selContract = -1; scroll.put("con", 0); }

    private void chip(GuiGraphics g, int mx, int my, int x, int y, int w, String label, boolean on, Runnable r) {
        g.fill(x, y, x + w, y + 12, on ? 0xFF2D4466 : (in(mx, my, x, y, w, 12) ? 0xFF1D2733 : 0xFF161C26));
        txtC(g, clip(label, w - 2), x + w / 2, y + 2, on ? TEXT : DIM);
        zone(x, y, w, 12, r); named.put(label, r);
    }
    private void dropBox(GuiGraphics g, int mx, int my, int x, int y, int w, String key, String name, String value, boolean set, boolean enabled) {
        g.fill(x, y, x + w, y + 12, !enabled ? BTN_OFF : drop.equals(key) || in(mx, my, x, y, w, 12) ? BTN_HI : BTN);
        txt(g, clip(value, w - 14), x + 4, y + 2, !enabled ? 0xFF5C677A : set ? AMBER : TEXT);
        txt(g, drop.equals(key) ? "^" : "v", x + w - 8, y + 2, DIM);
        if (!enabled) return;
        Runnable r = () -> drop = drop.equals(key) ? "" : key;
        zone(x, y, w, 12, r); named.put(name, r);
    }

    int width(String s) { return font.width(s); }
    void listArea(int x, int y, int w, int h, String key) { areas.add(new Area(x, y, w, h, key)); }
    int scroll(String key) { return scroll.getOrDefault(key, 0); }
    void scrollReset(String key) { scroll.put(key, 0); }
    void scissorOn(GuiGraphics g, int x, int y, int w, int h) { clipT = y; clipB = y + h; clip(g, x, y, x + w, y + h); }
    void scissorOff() { clipT = 0; clipB = Integer.MAX_VALUE; }
    void select(int cid) { selContract = cid; }

    private void drawContracts(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        boolean customers = !CustomersView.customers(st).isEmpty();
        if (customers && CustomersView.open) { drop = ""; CustomersView.draw(this, g, mx, my, x, y, w, h); return; }
        int lw = 196, tier = st.getInt("tier");
        int omx = mx, omy = my;
        if (!drop.isEmpty()) { mx = -1; my = -1; }   // nothing under an open dropdown lights up or shows a tooltip
        String[][] f = {{"all", "All"}, {"open", "Open"}, {"mine", "Mine"}};
        for (int i = 0; i < f.length; i++) {
            final String k = f[i][0];
            chip(g, mx, my, x + i * 36, y, 34, f[i][1], ContractView.filter.equals(k), () -> {
                ContractView.filter = k;
                if (k.equals("mine")) ContractView.canOnly = false;
                conChanged();
            });
        }
        {
            int cxp = x + 112, cw = lw - 112;
            boolean on = ContractView.canOnly, hov = in(mx, my, cxp, y, cw, 12);
            g.fill(cxp, y, cxp + cw, y + 12, on ? (hov ? BTN_GO_HI : BTN_GO) : (hov ? 0xFF253244 : 0xFF161C26));
            if (on) g.renderOutline(cxp, y, cw, 12, GREEN);
            txtC(g, clip(on ? "* Can make now" : "Can make now", cw - 2), cxp + cw / 2, y + 2, on ? TEXT : DIM);
            Runnable r = () -> {
                ContractView.canOnly = !ContractView.canOnly;
                if (ContractView.canOnly && ContractView.filter.equals("mine")) ContractView.filter = "open";
                conChanged();
            };
            zone(cxp, y, cw, 12, r); named.put("Can make now", r);
        }
        boolean sectioned = ContractView.sectioned(allContracts());
        dropBox(g, mx, my, x, y + 14, 112, "sec", "Section", sectioned && ContractView.section.equals("electronics") ? "Electronics" : ContractView.sectionLabel(sectioned ? ContractView.section : "all"), sectioned && !ContractView.section.equals("all"), sectioned);
        dropBox(g, mx, my, x + 114, y + 14, lw - 114, "sort", "Sort", ContractView.SORTS_SHORT[ContractView.sort], ContractView.sort != 0, true);
        txtR(g, EconData.TIER_NAMES[tier], x + w, y + h - 10, AMBER);
        txt(g, "Your rank:", x + w - 8 - font.width(EconData.TIER_NAMES[tier]) - font.width("Your rank:  "), y + h - 10, 0xFF5E6B80);

        List<CompoundTag> list = contracts();
        // A won ship or aircraft order leaves its place empty for a while: the section says when the next one comes.
        long wait = !sectioned ? 0 : ContractView.section.equals("ships") ? st.getLong("shipWait") : ContractView.section.equals("aircraft") ? st.getLong("airWait") : ContractView.section.equals("defense") ? st.getLong("airdefWait") : 0;
        if (wait > 0) {
            long min = (wait + 59_999) / 60_000;
            txt(g, "Next " + (ContractView.section.equals("ships") ? "ship" : ContractView.section.equals("defense") ? "air defense" : "aircraft") + " order in " + (min < 60 ? min + "m" : min / 60 + "h " + min % 60 + "m"), x + 4, y + 31, AMBER);
        }
        int gap = wait > 0 ? 12 : 0;
        int ly = y + 30 + gap, lh = h - 30 - gap - (customers ? 16 : 0), rh = 24, vis = Math.max(1, lh / rh);
        areas.add(new Area(x, ly, lw, lh, "con"));
        // A refresh can add, drop or reorder rows: keep the same contract at the top unless the player scrolled since.
        int off = scroll.getOrDefault("con", 0);
        if (off == conOff && off > 0) for (int i = 0; i < list.size(); i++) if (list.get(i).getInt("cid") == conTop) off = i;
        off = Math.max(0, Math.min(off, list.size() - vis));
        boolean found = false;   // a selection that is gone moves to the row at the top of what is in view, so nothing jumps
        for (CompoundTag c : list) if (c.getInt("cid") == selContract) found = true;
        if (!found) selContract = list.isEmpty() ? -1 : list.get(off).getInt("cid");
        if (conSel != selContract) for (int i = 0; i < list.size(); i++)   // newly selected or re-sorted: bring it into view
            if (list.get(i).getInt("cid") == selContract) off = Math.max(Math.min(off, i), i - vis + 1);
        scroll.put("con", off);
        conOff = off; conSel = selContract; conTop = off < list.size() ? list.get(off).getInt("cid") : -1;

        g.fill(x, ly, x + lw, ly + lh, 0xFF10151C);
        clip(g, x, ly, x + lw, ly + lh);
        for (int i = 0; i < vis && i + off < list.size(); i++) {
            CompoundTag c = list.get(i + off);
            int ry = ly + i * rh;
            int cid = c.getInt("cid");
            boolean sel = cid == selContract, lock = ContractView.locked(c, tier);
            g.fill(x, ry, x + lw - 4, ry + rh - 1, sel ? SEL : (in(mx, my, x, ry, lw - 4, rh) ? 0xFF1D2733 : (i % 2 == 0 ? ROW : ROW_ALT)));
            if (sel || ContractView.won(c)) g.fill(x, ry, x + 2, ry + rh - 1, ContractView.won(c) ? GREEN : AMBER);
            String id = c.getString("item");
            g.renderItem(stack(id), x + 4, ry + 3);
            if (lock) { g.pose().pushPose(); g.pose().translate(0, 0, 200); g.fill(x + 4, ry + 3, x + 20, ry + 19, 0xB0171D27); g.pose().popPose(); }
            String[] tag = lock ? new String[]{"LOCKED", "FF4B5667"} : statusTag(c);
            int tw = font.width(tag[0]) + 6, room = lw - 4 - 26;
            boolean med = c.getBoolean(ContractView.MED);
            String title = c.getInt("qty") + "x " + name(id), sub = med ? "Clean room made only" : c.getBoolean(ContractView.FAB) ? "Fab made only" : lock ? rowReason(lockReason(c)) : company(c.getString("issuer"));
            if (lock && sub.startsWith("Needs rank ") && font.width(title) > room - tw - 6 && font.width(sub) > room - tw - 6) sub = "Rank: " + sub.substring(11);
            boolean low = lock && font.width(title) > room - tw - 6 && font.width(sub) <= room - tw - 6;   // a long name gets the whole first line
            txt(g, clip(title, low ? room - 2 : room - tw - 6), x + 24, ry + 2, lock ? DIM : TEXT);
            txt(g, clip(sub, low ? room - tw - 6 : room - 2), x + 24, ry + 13, lock ? 0xFFB06A6A : med ? AMBER : 0xFF6C7A90);   // a locked medicine row's full reason is on the right
            int ty = low ? ry + 12 : ry + 1;
            g.fill(x + lw - 8 - tw, ty, x + lw - 8, ty + 10, Integer.parseUnsignedInt(tag[1], 16));
            txtC(g, tag[0], x + lw - 8 - tw / 2, ty + 1, lock ? 0xFFCBD2DC : 0xFF0B0E13);
            zone(x, ry, lw - 4, rh, () -> selContract = cid);
        }
        g.disableScissor();
        scrollbar(g, x + lw - 3, ly, lh, list.size(), vis, off);
        if (customers) button(g, mx, my, x, y + h - 14, lw, 14, CustomersView.buttonLabel(st), false, true, () -> { CustomersView.open = true; drop = ""; });

        int rx = x + lw + 10, rw = w - lw - 10;
        CompoundTag c = null;
        for (CompoundTag k : list) if (k.getInt("cid") == selContract) c = k;
        if (list.isEmpty()) {
            txt(g, "No contracts here. Look again after the next game day.", x + 8, ly + 8, TEXT);
            List<String> on = new ArrayList<>();
            if (sectioned && !ContractView.section.equals("all")) on.add(ContractView.sectionLabel(ContractView.section));
            if (!ContractView.filter.equals("all")) on.add(ContractView.filter.equals("open") ? "Open" : "Mine");
            if (ContractView.canOnly) on.add("Can make now");
            String what = on.isEmpty() ? "" : " under " + String.join(", ", on);
            int yy = ly + 20;
            for (String line : wrap("Nothing to show" + what + ".", lw - 16, 4)) { txt(g, line, x + 8, yy, DIM); yy += 10; }
            button(g, mx, my, x + 8, yy + 4, 100, 16, "Show all", false, true, () -> { ContractView.section = "all"; ContractView.filter = "all"; ContractView.canOnly = false; conChanged(); });
        }
        if (c == null) txt(g, "Select a contract.", rx, y + 6, DIM);
        else drawContractDetail(g, mx, my, c, rx, y, rw, h);
        if (!drop.isEmpty()) drawDrop(g, omx, omy, x, y + 27);
    }

    private String lockReason(CompoundTag c) {
        String need = c.getString(ContractView.NEED);
        return need.isEmpty() ? "Needs rank " + EconData.TIER_NAMES[c.getInt("tier")] : need;
    }

    /** A list row is narrow: put the price first so a long name cannot cut it off. The full sentence is on the right. */
    private static final java.util.regex.Pattern NEEDS = java.util.regex.Pattern.compile("Needs an? (.+?) \\((?:from )?\\$([0-9,]+)\\)(.*)");

    private static final java.util.regex.Pattern DOLLARS = java.util.regex.Pattern.compile("\\$([0-9,]+)");
    private static final java.util.regex.Pattern STANDING = java.util.regex.Pattern.compile("standing -?[0-9]+ with (.+?) \\(you");

    private static String rowReason(String why) {
        java.util.regex.Matcher st = STANDING.matcher(why);
        if (st.find()) return "Standing: " + st.group(1);   // only the standing is missing: the full sentence is on the right
        if (why.endsWith("(none can be built in this world)")) return "No shipyard possible here";
        int rep = why.indexOf(". Also needs reputation "), more = why.indexOf(". Also needs machines: ");   // 042: air defense orders (OrderSlots.airText)
        if (rep >= 0) why = why.substring(0, rep);
        if (more >= 0) {
            long sum = 0; int n = 1;
            java.util.regex.Matcher d = DOLLARS.matcher(why);
            while (d.find()) sum += amount(d.group(1));
            for (int i = more; (i = why.indexOf(" ($", i + 1)) >= 0; ) n++;
            return money(sum) + ": " + n + " machines" + (why.substring(0, more).contains(" lot") ? " + lot" : "");
        }
        java.util.regex.Matcher m = NEEDS.matcher(why);
        if (!m.matches()) return why;
        long v = amount(m.group(2));
        if (m.group(3).isEmpty()) return money(v) + ": " + (m.group(1).endsWith("Jig") ? "jig" : m.group(1).replace("dry dock", "shipyard"));   // players read "shipyard"
        java.util.regex.Matcher lot = LOT.matcher(m.group(3));
        if (lot.find()) return money(v + amount(lot.group(1))) + ": " + (m.group(1).endsWith("Jig") ? "jig" : "machine") + " + lot";
        return m.group(3).contains("hangar lot") ? "no hangar lot open yet" : "no lot open yet";   // never look reachable
    }

    private static final java.util.regex.Pattern LOT = java.util.regex.Pattern.compile("lot \\(from \\$([0-9,]+)\\)");

    private static long amount(String s) { return Long.parseLong(s.replace(",", "")); }

    /** Short money for a list row, never below the real figure. */
    private static String money(long v) {
        if (v >= 1_000_000) { long t = (v + 99_999) / 100_000; return "$" + t / 10 + (t % 10 == 0 ? "" : "." + t % 10) + "M"; }
        return v >= 10_000 ? "$" + (v + 999) / 1_000 + "k" : "$" + String.format("%,d", v);
    }

    /** The open list of a dropdown, over everything else; a click anywhere outside only closes it. */
    private void drawDrop(GuiGraphics g, int mx, int my, int x, int y) {
        zone(0, 0, width, height, () -> drop = "");
        boolean sec = drop.equals("sec");
        int n = sec ? ContractView.SECTIONS.length : ContractView.SORTS.length, iw = sec ? 150 : 120, ih = 11;
        int dx = sec ? x : x + 196 - iw;
        List<CompoundTag> all = allContracts();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(dx - 1, y - 1, dx + iw + 1, y + n * ih + 1, 0xFF5A6B85);
        for (int i = 0; i < n; i++) {
            final int k = i;
            int iy = y + i * ih;
            String label = sec ? ContractView.SECTIONS[i][1] : ContractView.SORTS[i];
            boolean on = sec ? ContractView.section.equals(ContractView.SECTIONS[i][0]) : ContractView.sort == i;
            g.fill(dx, iy, dx + iw, iy + ih, in(mx, my, dx, iy, iw, ih) ? BTN_HI : on ? SEL : HEAD);
            int num = sec ? ContractView.count(all, ContractView.SECTIONS[i][0], st.getInt("tier")) : -1;
            txt(g, label, dx + 4, iy + 2, on ? AMBER : sec && num == 0 ? DIM : TEXT);
            if (sec) txtR(g, String.valueOf(num), dx + iw - 4, iy + 2, DIM);
            Runnable r = () -> { if (sec) ContractView.section = ContractView.SECTIONS[k][0]; else ContractView.sort = k; conChanged(); };
            zone(dx, iy, iw, ih, r); named.put(label, r);
        }
        g.pose().popPose();
    }

    private String[] statusTag(CompoundTag c) {
        int state = c.getInt("state"), kind = c.getInt("kind");
        return switch (state) {
            case ContractBoard.S_LOADED -> new String[]{"LOADED", "FF22D3EE"};
            case ContractBoard.S_BIDDING -> kind == ContractBoard.QUICK ? (c.getBoolean("rush") ? new String[]{"RUSH", "FFF97316"} : new String[]{"QUICK", "FF4ADE80"})
                    : kind == ContractBoard.EXPORT && c.getLong("my") < 0 ? new String[]{"EXPORT", "FF22D3EE"}
                    : c.getLong("my") >= 0 ? new String[]{"BID IN", "FF60A5FA"} : kind == ContractBoard.ORBITAL ? new String[]{"ORBIT", "FFC084FC"} : new String[]{"BID", "FFFBBF24"};
            case ContractBoard.S_AWARDED -> c.getBoolean("mine") ? new String[]{kind == ContractBoard.EXPORT ? "LOAD" : "DELIVER", "FF4ADE80"} : new String[]{"AWARDED", "FF8794A8"};
            case ContractBoard.S_LOST -> new String[]{"CLOSED", "FF8794A8"};
            case ContractBoard.S_DONE -> new String[]{"DONE", "FF8794A8"};
            case ContractBoard.S_FAILED -> new String[]{"LATE", "FFF87171"};
            default -> new String[]{"EXPIRED", "FF8794A8"};
        };
    }

    private void drawContractDetail(GuiGraphics g, int mx, int my, CompoundTag c, int rx, int y, int rw, int h) {
        String id = c.getString("item");
        int state = c.getInt("state"), kind = c.getInt("kind"), cid = c.getInt("cid");
        iconTip(g, mx, my, stack(id), rx, y);
        txt(g, clip(c.getInt("qty") + "x " + name(id), rw - 26), rx + 22, y, AMBER);
        txt(g, clip(company(c.getString("issuer")), rw - 26), rx + 22, y + 10, DIM);
        if (cid != detCid) { detCid = cid; scroll.put("cdet", 0); bidBox.setValue(""); bidBox.setFocused(false); }
        // Everything under the item name scrolls, down to the "Your rank" line.
        int top = y + 24, bot = y + h - 12, cw = rw - 6, pad = 10, off = scroll.getOrDefault("cdet", 0);
        areas.add(new Area(rx, top, rw, bot - top, "cdet"));
        clipT = bidT = top; clipB = bidB = bot;
        clip(g, rx, top, rx + rw, bot);
        int ly = top - off;
        int tier = c.getInt("tier");
        boolean ranked = st.getInt("tier") >= tier;
        boolean eligible = ranked && c.getString(ContractView.NEED).isEmpty();
        boolean med = c.getBoolean(ContractView.MED);
        if (ContractView.locked(c, st.getInt("tier"))) {   // the whole reason, above everything else
            for (String part : wrap("Locked: " + lockReason(c), cw, 14)) { txt(g, part, rx, ly, RED); ly += 10; }
            ly += 3;
        }
        if (c.contains("warn")) {   // 043 sides: who will be angry about this order
            for (String part : wrap(c.getString("warn") + ".", cw, 5)) { txt(g, part, rx, ly, AMBER); ly += 10; }
            ly += 3;
        }
        String[][] lines = {
                {"Budget", Money.fmt(c.getLong("budget")), "g"},
                {"Quality", med ? "made in a Pharma Clean Room" : c.getBoolean(ContractView.FAB) ? "made in your own chip fab" : c.getInt("minG") < 0 ? "any" : "grade " + grade(c.getInt("minG")) + " or better (inspected)", ""},
                {"Needs rep", EconData.TIER_NAMES[tier], ranked ? "" : "r"},
                {"Reward", kind == ContractBoard.QUICK ? (c.getBoolean("rush") ? "RUSH: double pay, +1 rep" : "fixed price, +1 rep") : "your bid, +" + c.getInt("rep") + " rep", ""},
        };
        for (String[] l : lines) {
            ly += txtW(g, l[0], rx, ly, cw, 0xFF5E6B80);
            for (String part : wrap(l[1], cw - 58, 3)) { txt(g, part, rx + 58, ly, l[2].equals("g") ? GREEN : l[2].equals("r") ? RED : TEXT); ly += 10; }
            ly += 1;
        }
        if (c.contains("mark"))
            for (String part : wrap("Certified: " + c.getString("mark") + " order. Inspected parts, hand in by hand.", cw, 3)) { txt(g, part, rx, ly, TEXT); ly += 10; }
        if (c.getLong("ownPay") > (c.getInt("state") == ContractBoard.S_BIDDING ? c.getLong("budget") : c.getLong("wbid")))
            ly += txtW(g, "With your own chips " + Money.fmt(c.getLong("ownPay")), rx, ly, cw, 0xFF22D3EE) + 11;
        {
            net.minecraft.world.item.Item citem = stack(id).getItem();
            String mo = net.indcomplex.machine.MakesIndex.whereMade(citem, 3);
            String lbl = "Made on";
            if (mo.isEmpty() && Prices.exists(id) && Prices.priced(id)) { mo = "buy it: Market > Buy"; lbl = "Source"; }
            if (!mo.isEmpty() && kind != ContractBoard.ORBITAL) {
                List<String> wl = wrap(mo, cw - 58, 8);   // the pane scrolls
                ly += txtW(g, lbl, rx, ly, cw, 0xFF5E6B80);
                for (String wline : wl) { txt(g, wline, rx + 58, ly, 0xFF7DD3A0); ly += 10; }
                ly += 1;
            }
        }
        if (med) { ly += txtW(g, "Shop, loot and older medicine doesn't count.", rx, ly, cw, AMBER); ly += 11; }
        if (c.getBoolean(ContractView.FAB)) { ly += txtW(g, "Bought chips don't count.", rx, ly, cw, AMBER); ly += 11; }
        ly += 3;
        g.fill(rx, ly, rx + cw, ly + 1, LINE);
        ly += 5;
        int have = c.getInt("have"), qty = c.getInt("qty");
        if (c.getBoolean("used")) { ly += txtW(g, net.indcomplex.economy.Contracts.USED, rx, ly, cw, RED); ly += 11; }
        if (state == ContractBoard.S_BIDDING && kind == ContractBoard.QUICK) {
            ly += txtW(g, "Quick job: first to deliver gets paid.", rx, ly, cw, TEXT); ly += 11;
            ly += txtW(g, "Expires in " + dur(c.getLong("closeIn")), rx, ly, cw, DIM); ly += 14;
            ly += txtW(g, "In your inventory: " + have + " / " + qty, rx, ly, cw, have >= qty ? GREEN : AMBER); ly += 14;
            button(g, mx, my, rx, ly, 120, 16, "Deliver " + Money.fmt(c.getLong("budget")), true, have >= qty && eligible, () -> act("deliver", t -> t.putInt("cid", cid)));
            var link = minecraft.getConnection();
            if (link != null && link.hasChannel(net.indcomplex.computer.ComputerNet.Req.TYPE)) {   // a server with the Shop computer
                ly += 19;
                button(g, mx, my, rx, ly, 120, 16, "Auto-Make", true, eligible, () -> {
                    CompoundTag d = new CompoundTag(); d.putInt("cid", cid);
                    PacketDistributor.sendToServer(new net.indcomplex.computer.ComputerNet.Req(net.minecraft.core.BlockPos.ZERO, "make", d));
                });
            }
            pad = 16;
        } else if (state == ContractBoard.S_BIDDING) {
            ly += txtW(g, "Sealed bidding closes in " + dur(c.getLong("closeIn")), rx, ly, cw, TEXT); ly += 11;
            ly += txtW(g, c.getInt("rivals") + " rival shops are bidding (about 72-100% of budget)", rx, ly, cw, DIM); ly += 11;
            long my_ = c.getLong("my");
            ly += txtW(g, my_ >= 0 ? "Your sealed bid: " + Money.fmt(my_) : "You haven't bid yet", rx, ly, cw, my_ >= 0 ? BLUE : DIM); ly += 16;
            if (eligible) {
                txt(g, "Bid $", rx, ly + 3, DIM);
                field(g, bidBox, rx + 30, ly, 70, "lowest wins");
                final CompoundTag cc = c;
                ly += 18;   // the button goes under the box: beside it, it ran off the panel
                button(g, mx, my, rx, ly, 120, 16, my_ >= 0 ? "Change bid" : "Place sealed bid", true, true, () -> {
                    long amt = 0; try { amt = Long.parseLong(bidBox.getValue()); } catch (Exception ignored) { }
                    final long fa = amt;
                    act("bid", t -> { t.putInt("cid", cid); t.putLong("amount", fa); });
                });
                ly += 20;
                ly += txtW(g, "Max " + Money.fmt(c.getLong("budget")) + ". Lowest bid wins; ties go to higher rep.", rx, ly, cw, 0xFF5E6B80);
            } else {
                button(g, mx, my, rx, ly, 120, 16, "Place sealed bid", true, false, () -> { });
                ly += 20;
            }
            if (kind == ContractBoard.ORBITAL) { ly += 11; ly += txtW(g, "Orbital: launch the satellite on a rocket to complete.", rx, ly, cw, 0xFFC084FC); }
            if (kind == ContractBoard.EXPORT) { ly += 11; ly += txtW(g, "Bulk export: loaded into an Export Dock, shipped by sea.", rx, ly, cw, 0xFF22D3EE); }
        } else if (state == ContractBoard.S_LOADED && c.getBoolean("mine")) {
            ly += txtW(g, "LOADED: " + qty + " / " + qty, rx, ly, cw, GREEN); ly += 11;
            ly += txtW(g, "Paid " + Money.fmt(c.getLong("wbid")) + " when a cargo ship", rx, ly, cw, TEXT); ly += 11;
            ly += txtW(g, "leaves port (or in " + dur(c.getLong("shipIn")) + ").", rx, ly, cw, DIM);
        } else if (state == ContractBoard.S_AWARDED && c.getBoolean("mine") && kind == ContractBoard.EXPORT) {
            ly += txtW(g, "YOU WON at " + Money.fmt(c.getLong("wbid")), rx, ly, cw, GREEN); ly += 11;
            ly += txtW(g, "Load " + qty + "x into an Export Dock within " + dur(c.getLong("delIn")), rx, ly, cw, AMBER); ly += 12;
            ly += txtW(g, "Loaded so far: " + c.getInt("deliv") + " / " + qty, rx, ly, cw, TEXT); ly += 11;
            g.fill(rx, ly, rx + cw, ly + 5, 0xFF0B0E13);
            g.fill(rx, ly, rx + (int) (cw * Math.min(1.0, c.getInt("deliv") / (double) Math.max(1, qty))), ly + 5, BLUE); ly += 10;
            ly += txtW(g, "Buy a dock: Market, Bayside Shipyard. Right-click it.", rx, ly, cw, DIM);
            if (c.getBoolean("chain")) {
                ly += 16;
                button(g, mx, my, rx, ly, 120, 16, "Supply Chain", true, true, () -> {
                    CompoundTag d = new CompoundTag(); d.putInt("cid", cid);
                    PacketDistributor.sendToServer(new net.indcomplex.chain.ChainNet.Req("open", d));
                });
                pad = 16;
            }
        } else if (state == ContractBoard.S_AWARDED && c.getBoolean("mine")) {
            ly += txtW(g, "YOU WON at " + Money.fmt(c.getLong("wbid")), rx, ly, cw, GREEN); ly += 11;
            ly += txtW(g, "Deliver within " + dur(c.getLong("delIn")) + " or lose rep", rx, ly, cw, AMBER); ly += 14;
            if (kind == ContractBoard.ORBITAL) ly += txtW(g, "Launch it: the rocket delivers it from orbit.", rx, ly, cw, 0xFFC084FC);
            else {
                ly += txtW(g, "In your inventory: " + have + " / " + qty, rx, ly, cw, have >= qty ? GREEN : AMBER); ly += 14;
                button(g, mx, my, rx, ly, 120, 16, "Deliver " + Money.fmt(c.getLong("wbid")), true, have >= qty, () -> act("deliver", t -> t.putInt("cid", cid)));
                if (c.getBoolean("chain")) {
                    ly += 19;
                    button(g, mx, my, rx, ly, 120, 16, "Supply Chain", true, true, () -> {
                        CompoundTag d = new CompoundTag(); d.putInt("cid", cid);
                        PacketDistributor.sendToServer(new net.indcomplex.chain.ChainNet.Req("open", d));
                    });
                }
                pad = 16;
            }
        } else if (state == ContractBoard.S_AWARDED) {
            ly += txtW(g, "Awarded to " + c.getString("win"), rx, ly, cw, DIM); ly += 11;
            ly += txtW(g, "at " + Money.fmt(c.getLong("wbid")), rx, ly, cw, DIM);
        } else if (state == ContractBoard.S_LOST) {
            ly += txtW(g, "Won by " + clip(c.getString("win"), cw - 50), rx, ly, cw, DIM); ly += 11;
            ly += txtW(g, "at " + Money.fmt(c.getLong("wbid")) + (c.getLong("my") >= 0 ? "  (you bid " + Money.fmt(c.getLong("my")) + ")" : ""), rx, ly, cw, c.getLong("my") >= 0 ? RED : DIM);
        } else if (state == ContractBoard.S_DONE) {
            ly += txtW(g, "Delivered by " + clip(c.getString("win"), cw - 70), rx, ly, cw, DIM); ly += 11;
            ly += txtW(g, "paid " + Money.fmt(c.getLong("wbid")), rx, ly, cw, GREEN);
        } else ly += txtW(g, state == ContractBoard.S_FAILED ? "Not delivered in time: cancelled." : "Expired.", rx, ly, cw, DIM);
        g.disableScissor();
        clipT = 0; clipB = Integer.MAX_VALUE;
        int total = ly + pad - (top - off);
        off = scrollOf("cdet", total, bot - top);
        scrollbar(g, rx + rw - 3, top, bot - top, total, bot - top, off);
    }

    // ------------------------------------------------------------------ EXCHANGE

    private void drawExchange(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        String[][] sub = {{"stocks", "Stocks"}, {"players", "Player trades"}};
        int bx = x;
        for (String[] sb : sub) {
            final String k = sb[0];
            boolean on = exSub.equals(k);
            int bw = font.width(sb[1]) + 14;
            g.fill(bx, y, bx + bw, y + 12, on ? 0xFF2D4466 : 0xFF161C26);
            txtC(g, sb[1], bx + bw / 2, y + 2, on ? TEXT : DIM);
            zone(bx, y, bw, 12, () -> exSub = k);
            bx += bw + 2;
        }
        if (exSub.equals("stocks")) drawStocks(g, mx, my, x, y + 16, w, h - 16);
        else drawPlayers(g, mx, my, x, y + 16, w, h - 16);
    }

    private void drawStocks(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        int lw = 196;
        List<CompoundTag> list = new ArrayList<>();
        for (Tag t : st.getList("stocks", Tag.TAG_COMPOUND)) list.add((CompoundTag) t);
        if (list.isEmpty()) { txt(g, "Market closed.", x, y, DIM); return; }
        boolean found = false;
        for (CompoundTag c : list) if (c.getString("id").equals(selStock)) found = true;
        if (!found) { selStock = list.get(0).getString("id"); for (CompoundTag c : list) if (c.getLong("held") > 0) { selStock = c.getString("id"); break; } }
        int rh = 17, vis = Math.max(1, h / rh);
        areas.add(new Area(x, y, lw, h, "stk"));
        int off = scrollOf("stk", list.size(), vis);
        g.fill(x, y, x + lw, y + h, 0xFF10151C);
        clip(g, x, y, x + lw, y + h);
        for (int i = 0; i < vis && i + off < list.size(); i++) {
            CompoundTag c = list.get(i + off);
            int ry = y + i * rh;
            String id = c.getString("id");
            boolean sel = id.equals(selStock);
            g.fill(x, ry, x + lw - 4, ry + rh - 1, sel ? SEL : (in(mx, my, x, ry, lw - 4, rh) ? 0xFF1D2733 : (i % 2 == 0 ? ROW : ROW_ALT)));
            if (sel) g.fill(x, ry, x + 2, ry + rh - 1, AMBER);
            ListTag hl = c.getList("h", Tag.TAG_DOUBLE);
            double now = c.getDouble("px"), prev = hl.size() > 1 ? hl.getDouble(hl.size() - 2) : now;
            double chg = prev == 0 ? 0 : (now - prev) / prev * 100;
            txt(g, c.getString("tk"), x + 6, ry + 5, c.getLong("held") > 0 ? AMBER : TEXT);
            txtR(g, String.format("$%.2f", now), x + 100, ry + 5, TEXT);
            txtR(g, String.format("%+.1f%%", chg), x + lw - 10, ry + 5, chg >= 0.05 ? GREEN : chg <= -0.05 ? RED : DIM);
            zone(x, ry, lw - 4, rh, () -> selStock = id);
        }
        g.disableScissor();
        scrollbar(g, x + lw - 3, y, h, list.size(), vis, off);

        CompoundTag c = null;
        for (CompoundTag k : list) if (k.getString("id").equals(selStock)) c = k;
        int rx = x + lw + 10, rw = w - lw - 10;
        double px_ = c.getDouble("px");
        long held = c.getLong("held");
        txt(g, clip(c.getString("name"), rw), rx, y, AMBER);
        txt(g, c.getString("tk"), rx, y + 10, DIM);
        g.pose().pushPose();
        g.pose().translate(rx, y + 22, 0);
        g.pose().scale(1.6f, 1.6f, 1f);
        g.drawString(font, String.format("$%.2f", px_), 0, 0, TEXT, false);
        g.pose().popPose();
        // sparkline
        ListTag hl = c.getList("h", Tag.TAG_DOUBLE);
        int cy = y + 40, ch = Math.min(46, h - 114);   // room for the buttons and the fee line
        g.fill(rx, cy, rx + rw, cy + ch, 0xFF10151C);
        if (hl.size() >= 2) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int i = 0; i < hl.size(); i++) { lo = Math.min(lo, hl.getDouble(i)); hi = Math.max(hi, hl.getDouble(i)); }
            double span = Math.max(0.01, hi - lo);
            int col = hl.getDouble(hl.size() - 1) >= hl.getDouble(0) ? GREEN : RED;
            int n = hl.size(), inner = rw - 8;
            int lastX = 0, lastY = 0;
            for (int i = 0; i < n; i++) {
                int sx = rx + 4 + (int) Math.round(i * inner / (double) (n - 1));
                int sy = cy + ch - 5 - (int) Math.round((hl.getDouble(i) - lo) / span * (ch - 10));
                if (i > 0) {
                    int y0 = Math.min(sy, lastY), y1 = Math.max(sy, lastY);
                    g.fill(lastX, y0, sx + 1, y0 + 1, col);   // flat run to the new x
                    g.fill(sx, y0, sx + 1, y1 + 1, col);      // vertical step
                }
                lastX = sx; lastY = sy;
            }
            txt(g, String.format("$%.0f", hi), rx + 3, cy + 2, 0xFF5E6B80);
            txt(g, String.format("$%.0f", lo), rx + 3, cy + ch - 10, 0xFF5E6B80);
        } else txt(g, "Not enough history yet.", rx + 6, cy + 18, DIM);
        txt(g, "last " + hl.size() + " days", rx + rw - 4 - font.width("last " + hl.size() + " days"), cy + ch + 2, 0xFF5E6B80);

        int ty = cy + ch + 14;
        txt(g, "You own " + held + " share" + (held == 1 ? "" : "s") + (held > 0 ? "  (" + Money.fmt(Math.round(held * px_)) + ")" : ""), rx, ty, held > 0 ? TEXT : DIM);
        int by = ty + 14;
        int[] amt = {1, 10, 100};
        for (int i = 0; i < amt.length; i++) {
            final int a = amt[i]; final String id = selStock;
            button(g, mx, my, rx + i * 44, by, 40, 15, "Buy " + a, true, true, () -> act("sbuy", t -> { t.putString("id", id); t.putInt("n", a); }));
        }
        for (int i = 0; i < amt.length; i++) {
            final int a = i == 2 ? 0 : amt[i]; final String id = selStock;
            button(g, mx, my, rx + i * 44, by + 19, 40, 15, i == 2 ? "Sell all" : "Sell " + a, false, held > 0, () -> act("ssell", t -> { t.putString("id", id); t.putInt("n", a); }));
        }
        txt(g, clip("1% fee. 0.4% a day on up to $5M.", rw), rx, y + h - 10, 0xFF5E6B80);
    }

    private void drawPlayers(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        int lw = 204;
        txt(g, "PLAYER LISTINGS", x, y, BLUE);
        List<CompoundTag> list = new ArrayList<>();
        for (Tag t : st.getList("exch", Tag.TAG_COMPOUND)) list.add((CompoundTag) t);
        int ly = y + 12, lh = h - 12, rh = 24, vis = Math.max(1, lh / rh);
        areas.add(new Area(x, ly, lw, lh, "ex"));
        int off = scrollOf("ex", list.size(), vis);
        g.fill(x, ly, x + lw, ly + lh, 0xFF10151C);
        clip(g, x, ly, x + lw, ly + lh);
        for (int i = 0; i < vis && i + off < list.size(); i++) {
            CompoundTag e = list.get(i + off);
            String id = e.getString("id");
            int ry = ly + i * rh;
            g.fill(x, ry, x + lw - 4, ry + rh - 1, i % 2 == 0 ? ROW : ROW_ALT);
            ItemStack s = stack(id).copyWithCount(e.getInt("count"));
            g.renderItem(s, x + 3, ry + 3);
            g.renderItemDecorations(font, s, x + 3, ry + 3);
            if (in(mx, my, x + 3, ry + 3, 16, 16)) tip = s;
            String gr = grade(e.getInt("g"));
            txt(g, clip(e.getInt("count") + "x " + name(id) + (gr.isEmpty() ? "" : " [" + gr + "]"), lw - 24 - 50), x + 23, ry + 3, TEXT);
            long price = e.getLong("price");
            txt(g, clip((e.getBoolean("mine") ? "you" : e.getString("seller")) + "  " + Money.fmt(price), lw - 24 - 50), x + 23, ry + 13, e.getBoolean("mine") ? AMBER : GREEN);
            final int lid = e.getInt("lid");
            if (e.getBoolean("mine")) button(g, mx, my, x + lw - 50, ry + 4, 44, 15, "Cancel", false, true, () -> act("xcancel", t -> t.putInt("lid", lid)));
            else button(g, mx, my, x + lw - 50, ry + 4, 44, 15, "Buy", true, true, () -> act("xbuy", t -> t.putInt("lid", lid)));
        }
        g.disableScissor();
        scrollbar(g, x + lw - 3, ly, lh, list.size(), vis, off);
        if (list.isEmpty()) txt(g, "No listings yet. Be the first!", x + 8, ly + 8, DIM);

        int rx = x + lw + 10, rw = w - lw - 10;
        txt(g, "SELL TO OTHER PLAYERS", rx, y, BLUE);
        // inventory grid
        Map<Integer, CompoundTag> bySlot = new HashMap<>();
        for (Tag t : st.getList("inv", Tag.TAG_COMPOUND)) bySlot.put(((CompoundTag) t).getInt("slot"), (CompoundTag) t);
        int gx = rx, gy = y + 14, cell = Math.min(18, rw / 9);
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < 9; col++) {
                int slot = row == 3 ? col : 9 + row * 9 + col;   // hotbar last
                int cxp = gx + col * cell, cyp = gy + row * cell + (row == 3 ? 3 : 0);
                CompoundTag e = bySlot.get(slot);
                boolean sel = slot == selSlot && e != null;
                g.fill(cxp, cyp, cxp + cell - 1, cyp + cell - 1, sel ? 0xFF3B5B2E : 0xFF0B0E13);
                if (sel) g.renderOutline(cxp, cyp, cell - 1, cell - 1, GREEN);
                if (e == null) continue;
                ItemStack s = stack(e.getString("id")).copyWithCount(e.getInt("count"));
                g.renderItem(s, cxp + (cell - 16) / 2, cyp + (cell - 16) / 2);
                g.renderItemDecorations(font, s, cxp + (cell - 16) / 2, cyp + (cell - 16) / 2);
                if (in(mx, my, cxp, cyp, cell, cell)) tip = s;
                final int fs = slot;
                zone(cxp, cyp, cell, cell, () -> { selSlot = fs; exQtyBox.setValue(""); });
            }
        int fy = gy + 4 * cell + 6;
        CompoundTag sel = bySlot.get(selSlot);
        if (sel == null) {
            txt(g, "Click an item above to list it.", rx, fy, DIM);
        } else {
            String id = sel.getString("id");
            txt(g, clip(name(id), rw), rx, fy, AMBER);
            txt(g, "Qty", rx, fy + 17, DIM);
            field(g, exQtyBox, rx + 22, fy + 14, 40, String.valueOf(sel.getInt("count")));
            txt(g, "Price $", rx + 68, fy + 17, DIM);
            field(g, priceBox, rx + 104, fy + 14, Math.min(70, rw - 106), "total");
            long mk = sel.contains("worth") ? sel.getLong("worth") : Prices.base(id);
            txt(g, mk > 0 ? "Market value about " + Money.fmt(mk * Math.max(1, parseOr(exQtyBox.getValue(), sel.getInt("count")))) : "Not a standard market item", rx, fy + 29, 0xFF5E6B80);
            button(g, mx, my, rx, fy + 39, 110, 13, "List for sale", true, true, () -> {
                long pr = 0; try { pr = Long.parseLong(priceBox.getValue()); } catch (Exception ignored) { }
                final long fp = pr;
                final int cnt = parseOr(exQtyBox.getValue(), 0);
                act("list", t -> { t.putInt("slot", selSlot); t.putString("item", id); t.putInt("count", cnt); t.putLong("price", fp); });
            });
        }
        if (sel == null || y + h - 10 >= fy + 53) txt(g, clip("5% fee when sold. Paid even if you're offline.", rw), rx, y + h - 10, 0xFF5E6B80);
    }

    private static int parseOr(String s, int d) { try { return Integer.parseInt(s); } catch (Exception e) { return d; } }

    // ------------------------------------------------------------------ BANK

    private void drawBank(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        int lw = 190;
        g.fill(x, y, x + lw, y + 40, 0xFF10151C);
        txt(g, "CHECKING ACCOUNT", x + 8, y + 4, DIM);
        String bal = Money.fmt(st.getLong("bal"));
        g.pose().pushPose();
        g.pose().translate(x + 8, y + 17, 0);
        g.pose().scale(2f, 2f, 1f);
        g.drawString(font, bal, 0, 0, GREEN, false);
        g.pose().popPose();
        // reputation
        int tier = st.getInt("tier"), rep = st.getInt("rep"), next = st.getInt("nextRep"), cur = st.getInt("curRep");
        int ry = y + 44;
        txt(g, "REPUTATION", x, ry, DIM);
        txt(g, EconData.TIER_NAMES[tier], x, ry + 11, AMBER);
        int bw = lw;
        g.fill(x, ry + 24, x + bw, ry + 30, 0xFF0B0E13);
        float frac = next < 0 ? 1f : Math.max(0f, Math.min(1f, (rep - cur) / (float) Math.max(1, next - cur)));
        g.fill(x, ry + 24, x + (int) (bw * frac), ry + 30, AMBER);
        txt(g, next < 0 ? rep + " rep (max tier)" : rep + " / " + next + " rep to " + EconData.TIER_NAMES[Math.min(4, tier + 1)], x, ry + 33, DIM);
        // withdraw
        int wy = ry + 47;
        txt(g, "WITHDRAW BANKNOTES  (shift = x10)", x, wy, DIM);
        int[] dn = {10, 100, 1000};
        for (int i = 0; i < dn.length; i++) {
            final int d = dn[i];
            int bx = x + i * 64;
            boolean can = st.getLong("bal") >= d;
            boolean hov = can && in(mx, my, bx, wy + 11, 60, 30);
            g.fill(bx, wy + 11, bx + 60, wy + 41, !can ? BTN_OFF : hov ? BTN_HI : BTN);
            var it = Economy.BANKNOTES.get(d);
            if (it != null) g.renderItem(new ItemStack(it.get()), bx + 3, wy + 17);
            txt(g, Money.fmt(d), bx + 22, wy + 20, can ? GREEN : 0xFF5C677A);
            if (can) zone(bx, wy + 11, 60, 30, () -> act("withdraw", t -> { t.putInt("denom", d); t.putInt("n", hasShiftDown() ? 10 : 1); }));
        }
        txt(g, "Right-click a banknote to deposit it.", x, wy + 44, 0xFF5E6B80);
        boolean canGuard = st.getInt("tier") >= 1 && st.getLong("bal") >= st.getLong("guard");
        button(g, mx, my, x, wy + 55, lw, 13, "Hire Ironclad guard  " + Money.fmt(st.getLong("guard")), false, canGuard, () -> act("hire", t -> { }));

        // history
        int rx = x + lw + 10, rw = w - lw - 10;
        txt(g, "RECENT", rx, y, BLUE);
        button(g, mx, my, rx + rw - 90, y - 3, 90, 13, "Company desk", false, true, () -> net.indcomplex.client.business.BizClient.openApp());
        g.fill(rx, y + 12, rx + rw, y + h, 0xFF10151C);
        ListTag hist = st.getList("hist", Tag.TAG_STRING);
        int rows = Math.min(hist.size(), (h - 14) / 10);
        for (int i = 0; i < rows; i++) {
            String s = hist.getString(i);
            int amtIdx = s.indexOf('$');
            boolean neg = s.contains("-$");
            int col = neg ? RED : GREEN;
            int yy = y + 15 + i * 10;
            // "D12  +$120  Sold ..."  -> day dim, amount colored, reason text
            String[] parts = s.split("  ", 3);
            if (parts.length == 3) {
                txt(g, parts[0], rx + 4, yy, 0xFF5E6B80);
                txtR(g, parts[1], rx + 70, yy, col);
                txt(g, clip(parts[2], rw - 76), rx + 76, yy, TEXT);
            } else txt(g, clip(s, rw - 8), rx + 4, yy, TEXT);
        }
        if (hist.isEmpty()) txt(g, "No transactions yet.", rx + 6, y + 18, DIM);
    }

    // ------------------------------------------------------------------ input

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && !drop.isEmpty()) { drop = ""; return true; }   // Esc closes the dropdown first
        return super.keyPressed(key, scan, mods);
    }

    @Override protected boolean click(double mx, double my, int button) {
        if (button == 0) {
            for (int i = zones.size() - 1; i >= 0; i--) {
                Zone z = zones.get(i);
                if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) {
                    for (EditBox b : List.of(qtyBox, bidBox, priceBox, exQtyBox, findBox)) b.setFocused(false);
                    z.r.run();
                    return true;
                }
            }
        }
        boolean hide = bidBox.visible && tab.equals("contracts") && (my < bidT || my >= bidB);
        if (hide) bidBox.visible = false;
        boolean r = super.click(mx, my, button);
        if (hide) bidBox.visible = true;
        return r;
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (!drop.isEmpty()) return true;   // the list behind an open dropdown stays put
        for (Area a : areas) if (mx >= a.x && mx < a.x + a.w && my >= a.y && my < a.y + a.h) {
            int step = a.key.equals("cdet") || a.key.equals("cust") ? 14 : a.key.equals("quote") ? 1 : 2;   // cdet counts pixels, the others rows
            scroll.merge(a.key, dy > 0 ? -step : step, Integer::sum);
            return true;
        }
        return super.wheel(mx, my, dx, dy);
    }
}
