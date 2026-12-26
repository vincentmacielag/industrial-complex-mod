/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.property;

import net.indcomplex.property.PropertyExt;
import net.indcomplex.property.PropertyNet;
import net.indcomplex.property.Tier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class RealtyScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 360, H = 258, BH = 248;   // BH: where the content ends; below it, one line for the server's answer
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, EDGE = 0xFF3A4652, GOLD = 0xFFE8A428, TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F;
    private CompoundTag t;
    private int tab = 0;                 // 0 listings, 1 mine, 2 land
    /** Filter buttons by column; the last two are wider for "Warehouse" and "Workshop". */
    private static final int[] CHIP_W = {52, 52, 52, 52, 68, 62}, CHIP_X = {0, 53, 106, 159, 212, 281};
    private int filter = -1;             // PropertyExt.FILTERS; -1 = all
    private String region = "";         // "" = Home (Industrial Park), else a nation / town name
    private int regionOff = 0;
    private int selLot = -1, selMine = 0, scroll = 0;
    private boolean confirmSell;
    private String armed = "";
    private CompoundTag inside;          // the server's answer for the confirm page: containers with items on this property
    private int insideAge;
    private int confirmMove;
    private final net.indcomplex.client.news.Scroll owned = new net.indcomplex.client.news.Scroll();
    private String partnerText = "", bizText = "";
    private EditBox partnerBox, bizBox;
    private int left, top;

    public RealtyScreen(CompoundTag t) {
        super(Component.translatable("screen.indcomplex.realty.title"));
        this.t = t;
        this.tab = t.getInt("tab");
        if (t.contains("fk")) { selLot = t.getInt("fk"); CompoundTag f = lotByKey(selLot); if (f != null) region = f.getString("region"); this.tab = 0; }
    }

    public void update(CompoundTag nt) {
        if (nt.contains("peek")) {
            boolean waited = inside == null || inside.getBoolean("wait");
            inside = nt.getCompound("peek");
            if (waited && !inside.getBoolean("wait")) rebuildWidgets();
            return;
        }
        this.t = nt; confirmSell = false; confirmMove = 0; if (nt.contains("fk")) { selLot = nt.getInt("fk"); CompoundTag f = lotByKey(selLot); if (f != null) region = f.getString("region"); tab = 0; } rebuildWidgets(); }

    /** While the confirm page waits for the count: ask again twice a second. After 5 seconds the sale is allowed without it. */
    @Override
    public void tick() {
        super.tick();
        if (!confirmSell || tab != 1 || mine().isEmpty() || (inside != null && !inside.getBoolean("wait"))) return;
        if (++insideAge % 10 == 0 && insideAge <= 100) { CompoundTag m = mine().get(Math.max(0, Math.min(selMine, mine().size() - 1))); send("peek", m.getInt("kind"), m.getInt("id"), ""); }
        if (insideAge == 101) rebuildWidgets();
    }

    // ---------------------------------------------------------------- helpers
    private static String money(long v) { return String.format("$%,d", v); }
    private static int key(CompoundTag c) { return c.getInt("kind") * 100000 + c.getInt("id"); }
    private List<String> regions() {
        List<String> out = new ArrayList<>();
        ListTag l = t.getList("lots", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { String r = l.getCompound(i).getString("region"); if (!r.isEmpty() && !out.contains(r)) out.add(r); }
        return out;
    }
    private List<CompoundTag> lots() {
        List<CompoundTag> out = new ArrayList<>();
        ListTag l = t.getList("lots", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); if ((allNations() || c.getString("region").equals(region)) && (filter < 0 || c.getInt("cat") == filter)) out.add(c); }
        out.sort(java.util.Comparator.<CompoundTag>comparingInt(c -> c.getInt("cat")).thenComparing(c -> c.getBoolean("land")).thenComparingLong(c -> c.getLong("price")).thenComparingInt(RealtyScreen::key));
        return out;
    }
    /** The Shipyard filter shows the shipyards of every nation: there is at most one or two in each. */
    private boolean allNations() { return filter == PropertyExt.filter("drydock"); }
    /** The server gave a shipyard up: an open list and an open map drop it. */
    public static void yardGone(String id) {
        net.indcomplex.client.diplo.WorldMapScreen.yardGone(id);
        if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof RealtyScreen s)) return;
        ListTag l = s.t.getList("lots", Tag.TAG_COMPOUND);
        for (int i = l.size() - 1; i >= 0; i--) if (l.getCompound(i).getString("yard").equals(id)) l.remove(i);
        s.rebuildWidgets();
    }
    private CompoundTag lotByKey(int k) {
        ListTag l = t.getList("lots", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (key(l.getCompound(i)) == k) return l.getCompound(i);
        return null;
    }
    private List<CompoundTag> mine() {
        List<CompoundTag> out = new ArrayList<>();
        ListTag l = t.getList("mine", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) out.add(l.getCompound(i));
        return out;
    }
    private void send(String op, int kind, int id, String arg) {
        CompoundTag a = new CompoundTag();
        a.putString("op", op); a.putInt("kind", kind); a.putInt("id", id); a.putString("arg", arg);
        PacketDistributor.sendToServer(new PropertyNet.Act(a));
    }

    // ---------------------------------------------------------------- widgets
    @Override
    protected void init() {
        fit(W, H);
        left = (width - W) / 2; top = (height - H) / 2;
        String[] names = {"Listings", "My Properties", "Land Deeds"};
        for (int i = 0; i < 3; i++) {
            final int ti = i;
            addRenderableWidget(Button.builder(Component.literal(names[i]), b -> { tab = ti; scroll = 0; confirmSell = false; confirmMove = 0; rebuildWidgets(); })
                    .bounds(left + 8 + i * 84, top + 22, 80, 16).build()).active = tab != i;
        }
        if (tab == 0) initListings(); else if (tab == 1) initMine(); else initLand();
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(left + W - 58, top + BH - 22, 50, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> net.indcomplex.client.news.TabletApps.home()).bounds(left + W - (tab == 1 ? 58 : 110), top + BH - (tab == 1 ? 40 : 22), 50, 16).build());
    }

    private static final int LIST_Y = 90, ROWS = 6, ROW_H = 20;
    private void initListings() {
        // region chips: Home + nations / towns (paged when there are many)
        List<String> regs = new ArrayList<>(); regs.add("");
        regs.addAll(regions());
        int per = 5, shown = Math.min(per, regs.size() - regionOff);
        for (int i = 0; i < shown; i++) {
            final String r = regs.get(regionOff + i);
            Button b = Button.builder(Component.literal(r.isEmpty() ? "Home Park" : font.plainSubstrByWidth(net.indcomplex.factions.Nation.shortName(r), 60)), x -> { region = r; filter = -1; scroll = 0; selLot = -1; rebuildWidgets(); })
                    .bounds(left + 8 + i * 66, top + 42, 64, 14).build();
            b.active = !region.equals(r) || allNations();
            addRenderableWidget(b);
        }
        if (regs.size() > per) addRenderableWidget(Button.builder(Component.literal(">"), x -> { regionOff = (regionOff + per) % regs.size(); rebuildWidgets(); }).bounds(left + 8 + per * 66, top + 42, 18, 14).build());
        for (int i = 0; i <= PropertyExt.FILTERS.length; i++) {
            final int f = i - 1;
            Button b = Button.builder(Component.literal(f < 0 ? "All" : PropertyExt.FILTERS[f]), x -> { filter = f; scroll = 0; selLot = -1; rebuildWidgets(); })
                    .bounds(left + 8 + CHIP_X[i % 6], top + 58 + i / 6 * 14, CHIP_W[i % 6], 13).build();
            b.active = filter != f;
            addRenderableWidget(b);
        }
        List<CompoundTag> ls = lots();
        CompoundTag cur = lotByKey(selLot);
        if (cur == null || !ls.contains(cur)) { selLot = -1; for (CompoundTag c : ls) if (c.getString("owner").isEmpty()) { selLot = key(c); break; } if (selLot < 0 && !ls.isEmpty()) selLot = key(ls.get(0)); }
        CompoundTag s = lotByKey(selLot);
        if (s != null) {
            boolean free = s.getString("owner").isEmpty();
            String block = s.getString("block");
            Button buy = Button.builder(Component.literal(s.getBoolean("shut") ? "Not open yet" : s.getBoolean("wait") ? "Not for sale yet" : free ? (armed.equals(s.getInt("kind") + ":" + s.getInt("id")) ? "Press again: pay " : "Buy for ") + money(s.getLong("price")) : "Sold"), b -> {
                        String k = s.getInt("kind") + ":" + s.getInt("id");
                        if (!net.indcomplex.core.Lanes.on("menus") || armed.equals(k)) { armed = ""; send("buy", s.getInt("kind"), s.getInt("id"), ""); }
                        else { armed = k; rebuildWidgets(); }
                    })
                    .bounds(left + 196, top + BH - 42, 156, 18).build();
            net.indcomplex.client.MenuUi.why(buy, free && block.isEmpty() && t.getBoolean("ready") && t.getLong("bal") >= s.getLong("price"), !free ? "It already has an owner." : !block.isEmpty() ? block : !t.getBoolean("ready") ? "The town is still being built." : "You need " + money(s.getLong("price")) + ".");
            if (s.getInt("kind") != 3) addRenderableWidget(buy);   // a shipyard that is not built yet has no buy button
            if (!s.getBoolean("shut")) addRenderableWidget(Button.builder(Component.literal("Set waypoint"), b -> { RealtyClient.setWaypoint(new BlockPos(s.getInt("x"), s.getInt("y"), s.getInt("z")), s.getString("label") + (s.getString("region").isEmpty() ? " #" + s.getInt("id") : ", " + net.indcomplex.factions.Nation.shortName(s.getString("region")))); onClose(); })
                    .bounds(left + 196, top + BH - 22, 90, 16).build());
        }
    }

    private void initMine() {
        List<CompoundTag> ms = mine();
        if (ms.isEmpty()) return;
        selMine = Math.max(0, Math.min(selMine, ms.size() - 1));
        CompoundTag m = ms.get(selMine);
        boolean owner = m.getBoolean("isOwner");
        int rx = left + 150;
        if (confirmMove != 0) {   // only the two answers
            addRenderableWidget(Button.builder(Component.literal("Yes, move it"), b -> { send(confirmMove == 1 ? "toCompany" : "toPerson", m.getInt("kind"), m.getInt("id"), ""); confirmMove = 0; rebuildWidgets(); })
                    .bounds(left + 12, top + BH - 22, 100, 16).build());
            addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> { confirmMove = 0; rebuildWidgets(); }).bounds(left + 118, top + BH - 22, 70, 16).build());
            return;
        }
        boolean canMove = m.getBoolean("canMove"), canBack = m.getBoolean("canBack");
        if ((canMove || canBack) && !confirmSell)
            addRenderableWidget(Button.builder(Component.literal(canMove ? "Move to company" : "Move back to me"), b -> { confirmMove = canMove ? 1 : 2; rebuildWidgets(); })
                    .bounds(rx, top + BH - 39, 150, 15).build());
        if (!confirmSell) {   // the confirm page needs the room for what is still inside
        partnerBox = new EditBox(font, rx, top + 136, 100, 14, Component.literal("partner"));
        partnerBox.setMaxLength(16); partnerBox.setHint(Component.literal("player name")); partnerBox.setValue(partnerText);
        partnerBox.setResponder(s -> partnerText = s);
        addRenderableWidget(partnerBox);
        Button add = Button.builder(Component.literal("Add"), b -> send("partnerAdd", m.getInt("kind"), m.getInt("id"), partnerText)).bounds(rx + 102, top + 135, 36, 16).build();
        Button rem = Button.builder(Component.literal("Remove"), b -> send("partnerDel", m.getInt("kind"), m.getInt("id"), partnerText)).bounds(rx + 140, top + 135, 54, 16).build();
        net.indcomplex.client.MenuUi.why(add, owner, "Only the owner can do this."); net.indcomplex.client.MenuUi.why(rem, owner, "Only the owner can do this."); partnerBox.setEditable(owner);
        addRenderableWidget(add); addRenderableWidget(rem);
        bizBox = new EditBox(font, rx, top + 168, 124, 14, Component.literal("business"));
        bizBox.setMaxLength(28); bizBox.setHint(Component.literal("company name"));
        bizBox.setValue(bizText.isEmpty() ? m.getString("biz") : bizText);
        bizBox.setResponder(s -> bizText = s);
        bizBox.setEditable(owner && m.getInt("kind") == 0);
        addRenderableWidget(bizBox);
        Button save = Button.builder(Component.literal("Set sign"), b -> send("rename", m.getInt("kind"), m.getInt("id"), bizBox.getValue())).bounds(rx + 126, top + 167, 70, 16).build();
        net.indcomplex.client.MenuUi.why(save, owner && m.getInt("kind") == 0, owner ? "Only a park lot has a sign to set." : "Only the owner can do this.");
        addRenderableWidget(save);
        }
        // sitesec: below
        if (!confirmSell && net.indcomplex.core.Lanes.on("sitesec"))
            addRenderableWidget(Button.builder(Component.literal("Security guards"), b -> {
                CompoundTag w = new CompoundTag();
                w.putString("claim", m.getInt("kind") == 0 ? "LOT" : m.getInt("kind") == 1 ? "DEED" : "EXT");
                w.putInt("claimId", m.getInt("id"));
                net.indcomplex.client.garrison.GarrisonClient.openFor(w);
            }).bounds(left + 8, top + BH - 39, 138, 15).build());
        if (!confirmSell && owner && net.indcomplex.core.Lanes.on("tools"))
            addRenderableWidget(Button.builder(Component.literal("Hire movers"), b -> net.indcomplex.client.movers.MoversScreen.open(m.getInt("kind") == 1 ? "DEED" : m.getInt("kind") == 2 ? "EXT" : "LOT", m.getInt("id")))
                    .bounds(left + 8, top + BH - 22, 96, 16).build());
        Button sell = Button.builder(Component.literal(confirmSell ? "Confirm " + money(inside != null && inside.contains("total") ? inside.getLong("total") : m.getLong("sell")) : "Sell back 85%"), b -> {
            if (!confirmSell) { confirmSell = true; inside = null; insideAge = 0; send("peek", m.getInt("kind"), m.getInt("id"), ""); rebuildWidgets(); }
            else { send("sell", m.getInt("kind"), m.getInt("id"), ""); selMine = 0; confirmSell = false; }
        }).bounds(rx, top + BH - 22, 96, 16).build();
        net.indcomplex.client.MenuUi.why(sell, owner && (!confirmSell || insideAge > 100 || inside != null && !inside.getBoolean("wait")), owner ? "Checking what is still inside..." : "Only the owner can do this.");
        addRenderableWidget(sell);
        addRenderableWidget(Button.builder(Component.literal("Waypoint"), b -> { RealtyClient.setWaypoint(new BlockPos(m.getInt("x"), m.getInt("y"), m.getInt("z")), m.getString("name")); onClose(); })
                .bounds(rx + 98, top + BH - 22, 52, 16).build());
    }

    private void initLand() {
        CompoundTag l = t.getCompound("land");
        Button b = Button.builder(Component.literal("Buy a Land Deed (" + money(l.getLong("deed")) + ")"), x -> send("deed", 0, 0, "")).bounds(left + 20, top + 162, 170, 18).build();
        net.indcomplex.client.MenuUi.why(b, t.getLong("bal") >= l.getLong("deed"), "You need " + money(l.getLong("deed")) + ".");
        addRenderableWidget(b);
    }

    // ---------------------------------------------------------------- rendering
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override
    protected void draw(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, EDGE);
        g.fill(left, top, left + W, top + H, BG);
        g.fill(left, top, left + W, top + 18, 0xFF0E1216);
        g.fill(left, top + 18, left + W, top + 19, GOLD);
        g.drawString(font, "\u25A0 PROPERTY - Cornerstone Realty", left + 8, top + 5, GOLD, false);
        String bal = "Balance " + money(t.getLong("bal"));
        g.drawString(font, bal, left + W - 8 - font.width(bal), top + 5, GREEN, false);
        if (tab == 0 && !t.getBoolean("ready")) g.drawString(font, "The Industrial Park is being surveyed...", left + 8, top + 62, DIM, false);
        if (tab == 0) drawListings(g, mx, my); else if (tab == 1) drawMine(g); else drawLand(g);
        String msg = t.getString("msg");
        if (!msg.isEmpty() && !(tab == 1 && confirmSell)) g.drawString(font, font.plainSubstrByWidth(msg, W - 16), left + 8, top + H - 12, msg.startsWith("Not") || msg.startsWith("Never") || msg.startsWith("Only") || msg.startsWith("You") || msg.startsWith("That") ? RED : TXT, false);
        super.draw(g, mx, my, pt);
    }

    private void drawListings(GuiGraphics g, int mx, int my) {
        List<CompoundTag> ls = lots();
        int lx = left + 8, ly = top + LIST_Y, rowH = ROW_H, rows = ROWS;
        g.fill(lx - 1, ly - 1, lx + 180, ly + rows * rowH + 1, PANEL);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, ls.size() - rows)));
        for (int i = 0; i < rows && i + scroll < ls.size(); i++) {
            CompoundTag c = ls.get(i + scroll);
            int y = ly + i * rowH;
            boolean sel = key(c) == selLot;
            if (sel) g.fill(lx, y, lx + 179, y + rowH, 0xFF2D3B4A);
            boolean free = c.getString("owner").isEmpty();
            String right = c.getBoolean("shut") ? "not open" : c.getBoolean("wait") ? "rebuild" : free ? money(c.getLong("price")) : (c.getBoolean("mine") ? "yours" : "sold");
            g.drawString(font, fit("", c.getString("label"), "", 170 - font.width(right)), lx + 3, y + 2, free ? TXT : DIM, false);
            g.drawString(font, right, lx + 176 - font.width(right), y + 2, c.getBoolean("shut") || c.getBoolean("wait") ? DIM : free ? GOLD : (c.getBoolean("mine") ? GREEN : DIM), false);
            String under = !c.contains("yard") ? c.getString("size") + "  #" + c.getInt("id")
                    : net.indcomplex.factions.Nation.shortName(c.getString("region")) + " - " + c.getString("size").replace(" shipyard", "") + (c.getInt("dist") < 0 ? "" : " - " + String.format("%,d m", c.getInt("dist")));
            g.drawString(font, fit("", under, "", 174), lx + 3, y + 11, DIM, false);
        }
        if (ls.isEmpty()) g.drawString(font, "Nothing listed here yet.", lx + 4, ly + 4, DIM, false);
        net.indcomplex.client.news.Scroll lb = new net.indcomplex.client.news.Scroll();
        lb.off = scroll; lb.set(ls.size(), rows); lb.bar(g, lx + 182, ly, rows * rowH);
        if (ls.size() > rows) g.drawString(font, (scroll + 1) + "-" + Math.min(ls.size(), scroll + rows) + " of " + ls.size() + (allNations() ? "  all nations (scroll)" : "  (scroll)"), lx, ly + rows * rowH + 4, DIM, false);
        CompoundTag s = lotByKey(selLot);
        int rx = left + 196;
        g.fill(rx, top + LIST_Y - 1, rx + 156, top + BH - 46, PANEL);
        if (s == null) return;
        if (s.contains("yard")) { drawYard(g, s, rx + 4, top + LIST_Y + 2); return; }
        String r = net.indcomplex.factions.Nation.shortName(s.getString("region"));
        g.drawString(font, fit("", s.getString("label"), "", 148), rx + 4, top + LIST_Y + 2, GOLD, false);
        g.drawString(font, fit("", r.isEmpty() ? "Home Park" : r, "", 148), rx + 4, top + LIST_Y + 12, DIM, false);
        var why = font.split(Component.literal(s.getString("block")), 148);
        int ph = why.size() > 4 ? 0 : why.size() > 2 ? 28 : 48;   // a long refusal takes room from the picture, not from itself
        if (ph > 0) drawPreview(g, s.getInt("tier"), s.getInt("w"), s.getInt("d"), s.getInt("wh"), s.getInt("front"), rx + 4, top + LIST_Y + 22, 148, ph);
        int y = top + LIST_Y + 26 + ph;
        g.drawString(font, fit("", s.getString("size"), "", 148), rx + 4, y, TXT, false);
        String where = "At " + s.getInt("x") + ", " + s.getInt("z"), far = " (" + s.getInt("dist") + " m)";
        g.drawString(font, font.width(where + far) > 148 ? where : where + far, rx + 4, y + 9, DIM, false);
        String o = s.getString("owner"), blk = s.getString("block");
        if (blk.isEmpty() && o.isEmpty() && s.getBoolean("land")) g.drawString(font, "Land only, build it yourself", rx + 4, y + 28, GOLD, false);
        if (!blk.isEmpty()) { var lines = font.split(Component.literal(blk), 148); for (int i = 0; i < Math.min(6, lines.size()); i++) g.drawString(font, lines.get(i), rx + 4, y + 18 + i * 10, RED, false); }
        else g.drawString(font, o.isEmpty() ? "For sale: " + money(s.getLong("price")) : fit("Owner: ", o, "", 148), rx + 4, y + 18, o.isEmpty() ? GREEN : DIM, false);
    }

    /** The panel of a shipyard: name, nation, size, price, which ships fit, where it is. 148 wide, 11 lines. */
    private void drawYard(GuiGraphics g, CompoundTag s, int x, int y) {
        y = lines(g, s.getString("label"), x, y, 2, GOLD);
        y = lines(g, net.indcomplex.factions.Nation.shortName(s.getString("region")) + " - " + s.getString("size"), x, y, 1, DIM);
        String o = s.getString("owner");
        boolean paper = s.getInt("kind") == 3;
        String say = paper ? s.getString("note") : s.getString("block");
        boolean full = font.split(Component.literal(say), 148).size() > 2;   // a long refusal: the price is on the button, the distance in the list
        if (!full) y = lines(g, o.isEmpty() ? "Price: " + money(s.getLong("price")) : fit("Owner: ", o, "", 148), x, y, 1, o.isEmpty() ? GREEN : DIM) + 2;
        y = lines(g, "Builds: " + s.getString("fits"), x, y, 4, TXT) + 2;
        String at = "At " + s.getInt("x") + ", " + s.getInt("z"), far = s.getInt("dist") < 0 ? "" : String.format(" (%,d m)", s.getInt("dist"));
        if (!full) y = lines(g, font.width(at + far) > 148 ? at.substring(3) + far : at + far, x, y, 1, DIM);
        if (!say.isEmpty()) lines(g, say, x, y, full ? 4 : 2, paper ? GOLD : RED);
    }
    private int lines(GuiGraphics g, String s, int x, int y, int max, int color) {
        var ls = font.split(Component.literal(s), 148);
        for (int i = 0; i < Math.min(max, ls.size()); i++, y += 10) g.drawString(font, ls.get(i), x, y, color, false);
        return y;
    }

    /** Draws s broken into lines of at most w; returns the y under the last one. */
    private int wrapped(GuiGraphics g, String s, int x, int y, int w, int color) {
        for (var line : font.split(Component.literal(s), w)) { g.drawString(font, line, x, y, color, false); y += 10; }
        return y;
    }

    private String fit(String before, String name, String after, int w) {
        if (font.width(before + name + after) > w) name = font.plainSubstrByWidth(name, w - font.width(before + "..." + after)).stripTrailing() + "...";
        return before + name + after;
    }

    /** Footprint outline with the front (road side) marked, plus a side elevation silhouette. */
    private void drawPreview(GuiGraphics g, int tier, int bw0, int bd0, int wh, int front, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF10161C);
        int pw = 62, ph = h - 14;   // the top of the box is for the words "plan" and "side"
        double sc = Math.min((pw - 6) / (double) bw0, (ph - 6) / (double) bd0);
        int bw = Math.max(4, (int) (bw0 * sc)), bd = Math.max(4, (int) (bd0 * sc));
        int bx = x + 2 + (pw - bw) / 2, by = y + 11 + (ph - bd) / 2;
        g.fill(bx, by, bx + bw, by + bd, 0xFF4A5866);
        g.renderOutline(bx, by, bw, bd, 0xFFB8C4D0);
        if (tier >= 4) g.fill(bx + 2, by + 2, bx + bw / 2 - 1, by + bd - 2, 0xFF5A6978);
        if (front == 0 || front == 2) {
            int fy = front == 0 ? by + bd - 1 : by;
            g.fill(bx + bw / 2 - 4, fy, bx + bw / 2 + 4, fy + 2, GOLD);
        }
        g.drawString(font, "plan", x + 2, y + 2, DIM, false);
        int ex = x + 70, ew = 74, eh = h - 18;
        double esc = Math.min((ew - 4) / (double) bw0, (eh - 4) / (double) (wh + 3));
        int ebw = Math.max(6, (int) (bw0 * esc)), ebh = (int) ((wh + 1) * esc);
        int gx = ex + (ew - ebw) / 2, gy = y + h - 4;
        g.fill(ex, gy, ex + ew, gy + 1, 0xFF5C6B4A);
        g.fill(gx, gy - ebh, gx + ebw, gy, 0xFF8A5A44);
        g.fill(gx, gy - ebh - 1, gx + ebw, gy - ebh, 0xFF3A3F46);
        if (tier == 2) g.fill(gx + ebw / 2 - 1, gy - ebh - 3, gx + ebw / 2 + 1, gy - ebh, GOLD);
        if (tier >= 3) g.fill(gx + ebw - 6, gy - ebh - 6, gx + ebw - 4, gy - ebh, 0xFF666666);
        int dw = Math.max(3, ebw / 5);
        g.fill(gx + ebw / 2 - dw / 2, gy - Math.max(3, ebh / 2), gx + ebw / 2 + dw / 2, gy, 0xFF2A2E34);
        for (int i = 1; i < 4; i++) { int wx = gx + i * ebw / 4 - 1; if (Math.abs(wx - (gx + ebw / 2)) > dw) g.fill(wx, gy - ebh + 3, wx + 2, gy - ebh + 5, 0xFF9CD4F0); }
        g.drawString(font, "side", ex, y + 2, DIM, false);
    }

    private void drawMine(GuiGraphics g) {
        List<CompoundTag> ms = mine();
        int lx = left + 8, ly = top + 44;
        g.fill(lx - 1, ly - 1, lx + 138, ly + 150, PANEL);
        if (ms.isEmpty()) {
            int ey = wrapped(g, "You don't own or share any property yet.", left + 150, top + 60, W - 154, DIM);
            wrapped(g, "Buy a lot on the Listings tab, or a Land Deed for wilderness land.", left + 150, ey + 4, W - 154, DIM);
            return;
        }
        if (confirmMove != 0) { drawMove(g, ms.get(Math.max(0, Math.min(selMine, ms.size() - 1)))); return; }
        owned.set(ms.size(), 11);
        owned.bar(g, lx + 139, ly, 143);
        for (int i = owned.off; i < ms.size() && i < owned.off + 11; i++) {
            CompoundTag m = ms.get(i);
            int y = ly + (i - owned.off) * 13;
            if (i == selMine) g.fill(lx, y, lx + 137, y + 13, 0xFF2D3B4A);
            g.drawString(font, font.plainSubstrByWidth(m.getString("name"), 130), lx + 3, y + 3, m.getBoolean("isOwner") ? TXT : GOLD, false);
        }
        CompoundTag m = ms.get(Math.max(0, Math.min(selMine, ms.size() - 1)));
        int rx = left + 150, y = top + 44;
        g.drawString(font, fit("", m.getString("name"), "", W - 154), rx, y, GOLD, false);
        String own = m.getString("owner");   // a long name is shortened, never what stands after it
        g.drawString(font, m.getBoolean("company") ? fit("Owner: ", own, m.getBoolean("isOwner") ? "  (yours to sell)" : "  (company)", W - 154)
                : m.getBoolean("isOwner") ? "Owner: you" : fit("Owner: ", own, "  (you are a partner)", W - 154), rx, y + 11, DIM, false);
        String at = "At " + m.getInt("x") + ", " + m.getInt("z") + "   ", size = m.getString("size");
        if (font.width(at + size) > W - 154) size = size.replace(" building, ", " on ");   // a town building on its lot, far from the middle
        g.drawString(font, fit(at, size, "", W - 154), rx, y + 22, TXT, false);
        String value = "Value " + money(m.getLong("value")) + "   (paid " + money(m.getLong("paid")) + ")";
        if (font.width(value) > W - 154) value = value.replace("   ", " ");
        g.drawString(font, font.plainSubstrByWidth(value, W - 154), rx, y + 33, TXT, false);
        g.drawString(font, "Sell back " + money(m.getLong("sell")) + " (85%)", rx, y + 44, GREEN, false);
        if (m.getInt("kind") == 0 && !m.getBoolean("built")) g.drawString(font, "Builders are working...", rx, y + 55, GOLD, false);
        if (confirmSell) { drawInside(g, m, rx, y + 65); }
        else {
        g.drawString(font, "Partners (build + use machines):", rx, y + 65, DIM, false);
        ListTag pl = m.getList("partners", Tag.TAG_STRING);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pl.size(); i++) sb.append(i > 0 ? ", " : "").append(pl.getString(i));
        g.drawString(font, pl.isEmpty() ? "none" : font.plainSubstrByWidth(sb.toString(), 200), rx, y + 76, TXT, false);

        g.drawString(font, "Shop sign:", rx, top + 157, DIM, false);
        }
        if (confirmSell) {   // only a park lot is pulled down; a town building stays. Under the buttons, where the longest of these fits
            String warn = m.getInt("kind") == 0 ? "Selling removes the building and its contents!" : m.getInt("kind") == 1 ? "Selling ends your claim on this land."
                    : m.getBoolean("bare") ? "What you built stays. Take your things out first."
                    : (m.getString("name").startsWith("House,") ? "The house stays." : "The building stays.") + " Take your things out first.";
            g.drawString(font, warn, left + W - 8 - font.width(warn), top + H - 12, RED, false);
        }
        if (confirmSell && m.getBoolean("company") && m.getInt("split") == 0) g.drawString(font, font.plainSubstrByWidth("Goes to " + m.getString("owner") + ".", W - 154), rx, top + BH - 31, GOLD, false);
        if (confirmSell && m.getInt("split") > 0) g.drawString(font, font.plainSubstrByWidth("Split " + m.getInt("split") + (m.getInt("split") == 1 ? " way: " : " ways: ") + m.getString("splitOf") + ".", W - 154), rx, top + BH - 31, GOLD, false);
    }

    /** On the sale's confirm page: what is still in the containers there, and what the sale does to it. */
    private void drawInside(GuiGraphics g, CompoundTag m, int x, int y) {
        CompoundTag in = inside;
        boolean known = in != null && !in.getBoolean("wait") && in.getInt("kind") == m.getInt("kind") && in.getInt("id") == m.getInt("id");
        if (!known) { g.drawString(font, insideAge > 100 ? "Could not look inside. Check it yourself." : "Checking what is still inside...", x, y, GOLD, false); return; }
        int n = in.getInt("n"), w = W - 154;
        if (in.contains("with")) {   // 042 milsite: plots under one building go together; short lines, so all of it has room
            for (var line : font.split(Component.literal(in.getString("with")), w)) { g.drawString(font, line, x, y, GOLD, false); y += 9; }
            String left = n == 0 ? "No containers with items on them." : n + (n == 1 ? " container with items stays" : " containers with items stay") + " there, open to anyone. One is at " + in.getString("at") + ".";
            for (var line : font.split(Component.literal(left), w)) { g.drawString(font, line, x, y, n == 0 ? DIM : RED, false); y += 9; }
            return;
        }
        if (n == 0) { g.drawString(font, "No containers with items inside.", x, y, DIM, false); return; }
        String then = m.getInt("kind") == 0 ? "The building comes down: take your things out first, or lose them."
                : m.getInt("kind") == 1 ? "They stay on the land, open to anyone."
                : m.getBoolean("bare") ? "They stay on the plot. The next owner gets them."
                : "They stay with the " + (m.getString("name").startsWith("House,") ? "house" : "building") + ". The next owner gets them.";
        for (var part : new String[][]{{n + (n == 1 ? " container with items is" : " containers with items are") + " still inside.", "r"}, {then, "r"}, {"One is at " + in.getString("at") + ".", "d"}})
            for (var line : font.split(Component.literal(part[0]), w)) { g.drawString(font, line, x, y, part[1].equals("r") ? RED : TXT, false); y += 10; }
    }

    /** The confirm page for moving a property between a person and the company, in plain words. */
    private void drawMove(GuiGraphics g, CompoundTag m) {
        String co = confirmMove == 1 ? m.getString("myCompany") : m.getString("owner");
        boolean deed = m.getInt("kind") == 1;
        String old = m.getInt("split") > 0 ? "Selling: only you can sell it, for 85%. That money is still split between " + m.getInt("split") + " members of " + m.getString("splitOf") + "; a new company gets none of it." : "";
        String[] say = confirmMove == 1 ? new String[]{
                "The signs will show the name " + co + ".",
                "Everyone in " + co + " can build and use everything there.",
                "The property then belongs to the company. Nothing on it is touched, nothing is charged, your partners stay.",
                "Only a boss of " + co + " can move it back to a person.",
                old.isEmpty() ? "Selling: only you can sell it, for 85%. The money goes into the " + co + " company account." : old }
            : new String[]{
                "It becomes your own property again, taken from " + co + ".",
                "The signs will show your name.",
                deed ? "Wilderness land of yours stays open to people in your company, as before." : "People in " + co + " can no longer build or use things there.",
                "Nothing on it is touched, nothing is charged, partners stay.",
                old.isEmpty() ? "Selling: only you can sell it then, for 85%." : old };
        int x = left + 12, y = top + 44;
        g.drawString(font, font.plainSubstrByWidth((confirmMove == 1 ? "Move to company: " : "Move back to you: ") + m.getString("name"), W - 24), x, y, GOLD, false);
        y += 16;
        for (String s : say) {
            for (var line : font.split(Component.literal(s), W - 24)) { g.drawString(font, line, x, y, TXT, false); y += 10; }
            y += 4;
        }
    }

    private void drawLand(GuiGraphics g) {
        CompoundTag l = t.getCompound("land");
        int x = left + 20, y = top + 50;
        g.drawString(font, "Claim wilderness land with a Land Deed.", x, y, TXT, false);
        g.drawString(font, "Buy a deed here, then right-click it where you", x, y + 12, DIM, false);
        g.drawString(font, "stand to claim that 16 x 16 chunk. Only you and your", x, y + 22, DIM, false);
        g.drawString(font, "partners can build or use machines there.", x, y + 32, DIM, false);
        g.drawString(font, "Land price: $2,400 near town, down to $300 far out.", x, y + 48, GOLD, false);
        g.drawString(font, "You are at chunk " + l.getInt("cx") + ", " + l.getInt("cz") + "  (" + l.getInt("dist") + " m from town)", x, y + 62, TXT, false);
        String why = l.getString("why");
        int under = wrapped(g, why.isEmpty() ? "Claim here: " + money(l.getLong("price")) : why, x, y + 74, W - 24, why.isEmpty() ? GREEN : RED);   // two lines for the long reasons
        g.drawString(font, "Your claims: " + l.getInt("held") + " / " + l.getInt("max"), x, under + 2, DIM, false);
        g.drawString(font, "Sell claims back at 85% on the My Properties tab.", x, y + 136, DIM, false);   // under the button
    }

    // ---------------------------------------------------------------- input
    @Override
    protected boolean click(double mx, double my, int button) {
        if (super.click(mx, my, button)) return true;
        if (tab == 0) {
            int lx = left + 8, ly = top + LIST_Y;
            if (mx >= lx && mx < lx + 180 && my >= ly && my < ly + ROWS * ROW_H) {
                int i = (int) ((my - ly) / ROW_H) + scroll;
                List<CompoundTag> ls = lots();
                if (i >= 0 && i < ls.size()) { selLot = key(ls.get(i)); rebuildWidgets(); return true; }
            }
        } else if (tab == 1 && confirmMove == 0) {
            int lx = left + 8, ly = top + 44;
            if (mx >= lx && mx < lx + 138 && my >= ly && my < ly + 150) {
                int i = (int) ((my - ly) / 13) + owned.off;
                if (i >= 0 && i < mine().size()) { selMine = i; confirmSell = false; confirmMove = 0; bizText = ""; rebuildWidgets(); return true; }
            }
        }
        return false;
    }

    @Override
    protected boolean wheel(double mx, double my, double dx, double dy) {
        if (tab == 0) { scroll -= (int) Math.signum(dy) * 2; return true; }
        if (tab == 1) { owned.wheel(dy, 2); return true; }
        return super.wheel(mx, my, dx, dy);
    }

    @Override public boolean isPauseScreen() { return false; }
}
