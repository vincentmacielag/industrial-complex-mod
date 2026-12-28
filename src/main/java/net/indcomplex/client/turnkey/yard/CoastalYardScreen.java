/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.yard;

import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.yard.CoastalYardNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

/**
 * Modular Coastal Shipyard & Naval Port Tablet App:
 *  1) Overview & Build  — Survey coastline, build Base Shipyard (or full complex), switch between owned yards
 *  2) Modular Upgrades  — 1-click add Advanced Manufacturing Wing, Naval Port & Fleet Harbor, Naval Station Control Facility
 *  3) Auto-Install Equip— 1-click buy & install machines into predesigned optimized hall pads
 *  4) Defenses & Control— 1-click buy & deploy LRASM, Heavy Naval Radar, Patriot, Air Radar & CRAM on allocated coastal pads
 *  5) Staff & Security  — 1-click hire shipyard welders, warship crew, harbor sailors, CIC operators & armed security guards
 */
final class CoastalYardScreen extends FitScreen {
    private static final int W = 440, H = 252;
    private static final String[] DIRS = {"Auto", "South", "West", "North", "East"};
    private static final String[] TABS = {"build", "upgrades", "equip", "defenses", "staff"};
    private static final String[] TAB_LABELS = {"Overview & Build", "Upgrades", "Equipment", "Defenses", "Staff & Sec"};

    private final BuyUi ui = new BuyUi();
    private CompoundTag st = new CompoundTag();
    private String tier = "medium", tab = "build", say = "", selectedYard = "";
    private int dirIdx = 0; // 0 = Auto, 1..4 = S/W/N/E
    private int scroll = 0;
    private boolean mirror, allWings, asked;

    CoastalYardScreen() { super(Component.literal("Coastal Shipyard & Naval Station")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0xAA000000); }

    @Override protected void init() {
        fit(W, H);
        if (!asked) {
            asked = true;
            send("open", new CompoundTag());
        }
    }

    void show(CompoundTag t) {
        st = t;
        if (!t.getString("selectedYard").isEmpty()) selectedYard = t.getString("selectedYard");
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
    }

    private void send(String action, CompoundTag extra) {
        extra.putString("tier", tier);
        extra.putInt("dir", dirIdx == 0 ? -1 : dirIdx - 1);
        extra.putBoolean("mirror", mirror);
        extra.putBoolean("allWings", allWings);
        extra.putString("yard", selectedYard);
        PacketDistributor.sendToServer(new CoastalYardNet.Req(action, extra));
    }

    private CompoundTag currentYard(ListTag yards) {
        for (int i = 0; i < yards.size(); i++) {
            CompoundTag y = yards.getCompound(i);
            if (y.getString("id").equals(selectedYard)) return y;
        }
        if (!yards.isEmpty()) {
            CompoundTag y = yards.getCompound(0);
            selectedYard = y.getString("id");
            return y;
        }
        return null;
    }

    @Override protected boolean click(double mx, double my, int b) {
        return (b == 0 && ui.click(mx, my)) || super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) Math.signum(dy) * 28);
        return true;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        // Header bar
        g.fill(x, y, x + W, y + 18, 0xFF0E1622);
        g.drawString(font, title, x + 8, y + 5, TXT, false);
        if (Lanes.on("menus")) ui.button(g, font, x + W - 50, y + 2, 44, 14, "Home", true, TXT, mx, my, TabletApps::home);
        String cash = st.getString("payer") + ": " + Money.fmt(st.getLong("balance"));
        g.drawString(font, cut(font, cash, 175), x + W - 56 - Math.min(175, font.width(cash)), y + 5, 0xFF4ADE80, false);

        // 5 clean tabs
        int tw = (W - 20) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            String tId = TABS[i];
            boolean on = tab.equals(tId);
            int tx = x + 6 + i * (tw + 2);
            ui.button(g, font, tx, y + 21, tw, 15, TAB_LABELS[i], true, on ? 0xFFFFFFFF : DIM, mx, my, () -> { tab = tId; scroll = 0; });
            if (on) g.fill(tx, y + 35, tx + tw, y + 36, ACC);
        }

        ListTag yards = st.getList("yards", Tag.TAG_COMPOUND);
        CompoundTag cur = currentYard(yards);

        // Yard selector bar on management tabs (or summary strip on Overview)
        int bodyTop = y + 40;
        if (!tab.equals("build")) {
            bodyTop = drawYardSelector(g, x, y + 40, yards, cur, mx, my);
        }

        switch (tab) {
            case "upgrades" -> drawUpgrades(g, x, bodyTop, y + H - 22, cur, mx, my);
            case "equip" -> drawEquipment(g, x, bodyTop, y + H - 22, cur, mx, my);
            case "defenses" -> drawDefenses(g, x, bodyTop, y + H - 22, cur, mx, my);
            case "staff" -> drawStaff(g, x, bodyTop, y + H - 22, cur, mx, my);
            default -> drawBuild(g, x, bodyTop, yards, cur, mx, my);
        }

        g.fill(x, y + H - 20, x + W, y + H, 0xFF0C121B);
        g.fill(x, y + H - 20, x + W, y + H - 19, 0xFF233245);
        String foot = !say.isEmpty() ? say : "Tip: Build a Base Shipyard on owned coastline, then add Wings, Auto-Install Equipment, Defenses & Staff.";
        g.drawString(font, cut(font, foot, W - 16), x + 8, y + H - 14, !say.isEmpty() ? 0xFFFDE047 : DIM, false);
    }

    private int drawYardSelector(GuiGraphics g, int x, int y, ListTag yards, CompoundTag cur, int mx, int my) {
        g.fill(x + 6, y, x + W - 6, y + 18, 0xFF131C28);
        g.renderOutline(x + 6, y, W - 12, 18, 0xFF243447);
        if (cur == null) {
            g.drawString(font, cut(font, "No Coastal Shipyard built yet — survey an owned coastline on Overview & Build first.", W - 24), x + 12, y + 5, WARN, false);
            return y + 22;
        }
        String info = cur.getString("name") + " (" + cur.getString("size").toUpperCase() + ") | " + cur.getString("ship");
        int subBloc = cur.getInt("subBloc");
        int rightReserve = yards.size() > 1 ? 100 : 12;
        if (subBloc != 0) {
            String badge = subBloc > 0 ? "WEST SUBS ONLY" : "EAST SUBS ONLY";
            int bw = font.width(badge) + 10;
            int bx = x + W - rightReserve - bw - 4;
            g.fill(bx, y + 2, bx + bw, y + 16, subBloc > 0 ? 0xFF10314A : 0xFF45141C);
            g.renderOutline(bx, y + 2, bw, 14, subBloc > 0 ? 0xFF38BDF8 : 0xFFEF4444);
            g.drawString(font, badge, bx + 5, y + 5, subBloc > 0 ? 0xFF7DD3FC : 0xFFFCA5A5, false);
            rightReserve += bw + 8;
        }
        g.drawString(font, cut(font, info, W - 20 - rightReserve), x + 12, y + 5, TXT, false);
        if (yards.size() > 1) {
            ui.button(g, font, x + W - 92, y + 2, 82, 14, "Next Yard (" + yards.size() + ")", true, ACC, mx, my, () -> {
                for (int i = 0; i < yards.size(); i++) {
                    if (yards.getCompound(i).getString("id").equals(selectedYard)) {
                        selectedYard = yards.getCompound((i + 1) % yards.size()).getString("id");
                        send("select_yard", new CompoundTag());
                        break;
                    }
                }
            });
        }
        return y + 22;
    }

    // ------------------------------------------------------------------ Tab 1: Overview & Build

    private void drawBuild(GuiGraphics g, int x, int y, ListTag yards, CompoundTag cur, int mx, int my) {
        ListTag tiers = st.getList("tiers", Tag.TAG_COMPOUND);
        long basePrice = 0;
        String selSummary = "";
        int bw = (W - 18) / Math.max(1, tiers.size());
        for (int i = 0; i < tiers.size(); i++) {
            CompoundTag t = tiers.getCompound(i);
            String sz = t.getString("size");
            boolean on = sz.equals(tier);
            if (on) { basePrice = t.getLong("price"); selSummary = t.getString("summary"); }
            String lbl = sz.substring(0, 1).toUpperCase() + sz.substring(1) + " Base (" + Money.fmt(t.getLong("price")) + ")";
            ui.button(g, font, x + 6 + i * (bw + 3), y, bw, 16, lbl, true, on ? ACC : DIM, mx, my, () -> {
                tier = sz; say = "";
                send("open", new CompoundTag());
            });
            if (on) g.renderOutline(x + 6 + i * (bw + 3), y, bw, 16, ACC);
        }

        g.drawString(font, cut(font, selSummary, W - 16), x + 8, y + 20, 0xFF9FB3C8, false);
        g.drawString(font, cut(font, "Base includes: Floodable Drydock + Gantry + Slipway + Project Board + Reserved Upgrade & Defense Pads", W - 16), x + 8, y + 31, DIM, false);

        int cy = y + 44;
        ui.button(g, font, x + 6, cy, 108, 15, "Sea: " + DIRS[dirIdx], true, TXT, mx, my, () -> dirIdx = (dirIdx + 1) % DIRS.length);
        ui.button(g, font, x + 117, cy, 94, 15, mirror ? "Mirror: On" : "Mirror: Off", true, TXT, mx, my, () -> mirror = !mirror);
        long wingsAdd = st.getLong("allWingsPrice");
        ui.button(g, font, x + 214, cy, 118, 15, (allWings ? "[x] +All Wings" : "[ ] Base Only"), true, allWings ? 0xFF4ADE80 : TXT, mx, my, () -> allWings = !allWings);
        ui.button(g, font, x + 335, cy, 99, 15, "Survey (Free)", true, ACC, mx, my, () -> send("survey", new CompoundTag()));

        int sy = cy + 19;
        g.fill(x + 6, sy, x + W - 6, sy + 56, 0xFF141B24);
        g.renderOutline(x + 6, sy, W - 12, 56, 0xFF2B3A4D);
        if (st.contains("survey")) {
            CompoundTag sv = st.getCompound("survey");
            boolean ok = sv.getBoolean("ok");
            g.drawString(font, ok ? "SURVEY PASSED — READY TO BUILD" : "SURVEY REFUSED", x + 12, sy + 5, ok ? 0xFF4ADE80 : WARN, false);
            text(g, font, sv.getString("reason"), x + 12, sy + 16, W - 24, 2, TXT);
            if (ok) {
                String info = "Quay: " + sv.getInt("gx") + ", " + sv.getInt("gz") + " (Y=" + sv.getInt("deckY") + ") | Sea: " + sv.getString("dir").toUpperCase()
                        + " | Water " + sv.getInt("waterPct") + "% (" + sv.getInt("depth") + "m) | Land " + sv.getInt("landPct") + "%";
                g.drawString(font, cut(font, info, W - 24), x + 12, sy + 42, 0xFF93C5FD, false);
            }
        } else {
            text(g, font, "Stand on owned coastline facing open ocean and press Survey (Free). After building the Base Shipyard, use the Upgrades, Equipment, Defenses and Staff tabs to customize everything from your tablet.", x + 12, sy + 8, W - 24, 4, DIM);
        }

        long totalPrice = basePrice + (allWings ? wingsAdd : 0L);
        CompoundTag sv = st.contains("survey") ? st.getCompound("survey") : null;
        boolean canBuild = sv != null && sv.getBoolean("ok") && sv.getString("tier").equals(tier) && st.getLong("balance") >= totalPrice;
        final long pay = totalPrice;
        ui.button(g, font, x + 6, sy + 60, W - 12, 17,
                canBuild ? "Build " + (allWings ? "Full Shipyard Complex" : "Base Shipyard") + " — Pay " + Money.fmt(pay)
                        : "Survey valid owned coastline first (" + Money.fmt(pay) + ")",
                canBuild, canBuild ? 0xFF4ADE80 : DIM, mx, my, () -> {
                    CompoundTag d = new CompoundTag();
                    d.putLong("shown", pay);
                    send("build", d);
                });

        // Owned Shipyards quick summary card at the bottom
        int oy = sy + 82;
        g.fill(x + 6, oy, x + W - 6, y + 186, 0xFF121923);
        g.renderOutline(x + 6, oy, W - 12, Math.max(24, y + 186 - oy), 0xFF233245);
        if (cur == null) {
            g.drawString(font, "Owned Shipyards: 0  (Build your first coastal shipyard above)", x + 12, oy + 7, DIM, false);
        } else {
            int sb = cur.getInt("subBloc");
            String subTag = cur.getBoolean("wingNucSub") ? (sb > 0 ? "[NucSub:WEST]" : sb < 0 ? "[NucSub:EAST]" : "[NucSub]") : "";
            String wingsTxt = (cur.getBoolean("wingMfg") ? "[Mfg] " : "") + (cur.getBoolean("wingPort") ? "[Port] " : "") + (cur.getBoolean("wingCtrl") ? "[Ctrl] " : "") + subTag;
            if (wingsTxt.isEmpty()) wingsTxt = "Base Shipyard Only";
            g.drawString(font, cut(font, "Active Yard (" + yards.size() + "): " + cur.getString("name") + " — " + wingsTxt, W - 148), x + 12, oy + 5, TXT, false);
            g.drawString(font, cut(font, "Drydock: " + cur.getInt("x") + ", " + cur.getInt("z") + " | " + cur.getString("ship"), W - 148), x + 12, oy + 16, 0xFF93C5FD, false);
            ui.button(g, font, x + W - 134, oy + 6, 122, 15, "Manage & Upgrade >", true, ACC, mx, my, () -> { tab = "upgrades"; scroll = 0; });
        }
    }

    // ------------------------------------------------------------------ Tab 2: Modular Upgrades

    private void drawUpgrades(GuiGraphics g, int x, int top, int bot, CompoundTag cur, int mx, int my) {
        if (cur == null) return;
        ListTag wings = cur.getList("wings", Tag.TAG_COMPOUND);
        long bal = st.getLong("balance");
        int subBloc = cur.getInt("subBloc");
        int listTop = top;
        if (subBloc != 0) {
            boolean west = subBloc > 0;
            g.fill(x + 6, top, x + W - 6, top + 16, west ? 0xFF0E293D : 0xFF3E1219);
            g.renderOutline(x + 6, top, W - 12, 16, west ? 0xFF38BDF8 : 0xFFEF4444);
            String banner = west ? "SUBMARINE PROGRAM LOCKED: WESTERN (US/NATO) ONLY" : "SUBMARINE PROGRAM LOCKED: EASTERN (RUSSIA/PLAN) ONLY";
            g.drawString(font, cut(font, banner, W - 24), x + 12, top + 4, west ? 0xFFFDE047 : 0xFFFCA5A5, false);
            listTop = top + 20;
        }

        int totalH = 0;
        for (int i = 0; i < wings.size(); i++) {
            CompoundTag w = wings.getCompound(i);
            boolean isSubWing = "nuclear_sub_hall".equals(w.getString("id"));
            totalH += (isSubWing && !w.getBoolean("built") ? 68 : 52) + 5;
        }
        int viewH = bot - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - viewH)));

        clip(g, x + 4, listTop, x + W - 4, bot);
        ui.clip(listTop, bot);
        int row = listTop - scroll;
        for (int i = 0; i < wings.size(); i++) {
            CompoundTag w = wings.getCompound(i);
            String id = w.getString("id");
            boolean built = w.getBoolean("built");
            long price = w.getLong("price");
            boolean isSubWing = "nuclear_sub_hall".equals(id);
            int cardH = (isSubWing && !built) ? 68 : 52;
            int bg = built ? (isSubWing ? (subBloc > 0 ? 0xFF102838 : 0xFF35131B) : 0xFF13221C)
                    : (isSubWing ? 0xFF1A1B2E : 0xFF141C27);
            int outline = built ? (isSubWing ? (subBloc > 0 ? 0xFF38BDF8 : 0xFFEF4444) : 0xFF285942)
                    : (isSubWing ? 0xFF6366F1 : 0xFF2A3B50);
            g.fill(x + 6, row, x + W - 10, row + cardH, bg);
            g.renderOutline(x + 6, row, W - 16, cardH, outline);

            if (isSubWing && !built) {
                g.drawString(font, cut(font, w.getString("title") + "  (CHOOSE ONE SIDE — PERMANENT)", W - 28), x + 12, row + 5, 0xFFFDE047, false);
                text(g, font, w.getString("desc"), x + 12, row + 16, W - 28, 2, DIM);
                int halfW = (W - 34) / 2;
                boolean canWest = bal >= price && subBloc >= 0;
                boolean canEast = bal >= price && subBloc <= 0;
                ui.button(g, font, x + 12, row + 44, halfW, 18, "Build Western (US/NATO) (" + Money.fmt(price) + ")", canWest, canWest ? 0xFF38BDF8 : DIM, mx, my, () -> {
                    CompoundTag d = new CompoundTag();
                    d.putString("wing", id);
                    d.putLong("shown", price);
                    d.putInt("subBloc", 1);
                    send("add_wing", d);
                });
                ui.button(g, font, x + 18 + halfW, row + 44, halfW, 18, "Build Eastern (Russia/PLAN) (" + Money.fmt(price) + ")", canEast, canEast ? 0xFFF87171 : DIM, mx, my, () -> {
                    CompoundTag d = new CompoundTag();
                    d.putString("wing", id);
                    d.putLong("shown", price);
                    d.putInt("subBloc", -1);
                    send("add_wing", d);
                });
            } else {
                g.drawString(font, w.getString("title"), x + 12, row + 6, built ? 0xFF4ADE80 : TXT, false);
                text(g, font, w.getString("desc"), x + 12, row + 18, W - 136, 3, DIM);
                boolean can = !built && bal >= price;
                String lbl = built ? (isSubWing ? (subBloc > 0 ? "BUILT: WEST" : "BUILT: EAST") : "BUILT") : "Add " + Money.fmt(price);
                int btnColor = built ? (isSubWing ? (subBloc > 0 ? 0xFF38BDF8 : 0xFFF87171) : 0xFF4ADE80) : can ? ACC : DIM;
                ui.button(g, font, x + W - 118, row + 17, 102, 18, lbl, can, btnColor, mx, my, () -> {
                    CompoundTag d = new CompoundTag();
                    d.putString("wing", id);
                    d.putLong("shown", price);
                    send("add_wing", d);
                });
            }
            row += cardH + 5;
        }
        g.disableScissor();
        ui.clip(0, height);
        drawScrollBar(g, x + W - 8, listTop, viewH, totalH);
    }

    // ------------------------------------------------------------------ Tab 3: Auto-Install Equipment

    private void drawEquipment(GuiGraphics g, int x, int top, int bot, CompoundTag cur, int mx, int my) {
        if (cur == null) return;
        ListTag list = cur.getList("equip", Tag.TAG_COMPOUND);
        long bal = st.getLong("balance");
        int cardH = 34;
        int totalH = list.size() * (cardH + 4);
        int viewH = bot - top;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - viewH)));

        clip(g, x + 4, top, x + W - 4, bot);
        ui.clip(top, bot);
        int row = top - scroll;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag eq = list.getCompound(i);
            String id = eq.getString("id");
            boolean inst = eq.getBoolean("installed");
            boolean locked = eq.getBoolean("locked");
            long price = eq.getLong("price");
            g.fill(x + 6, row, x + W - 10, row + cardH, inst ? 0xFF13221C : 0xFF141C27);
            g.renderOutline(x + 6, row, W - 16, cardH, inst ? 0xFF285942 : 0xFF2A3B50);
            g.drawString(font, eq.getString("title"), x + 12, row + 5, inst ? 0xFF4ADE80 : locked ? DIM : TXT, false);
            g.drawString(font, cut(font, eq.getString("note"), W - 142), x + 12, row + 18, DIM, false);

            boolean can = !inst && !locked && bal >= price;
            String lockLbl = eq.getString("lockLabel");
            if (lockLbl.isEmpty()) lockLbl = "Needs Mfg Wing";
            String lbl = inst ? "INSTALLED" : locked ? lockLbl : "Install " + Money.fmt(price);
            ui.button(g, font, x + W - 122, row + 9, 108, 16, lbl, can, inst ? 0xFF4ADE80 : locked ? WARN : can ? ACC : DIM, mx, my, () -> {
                CompoundTag d = new CompoundTag();
                d.putString("slot", id);
                d.putLong("shown", price);
                send("install_equip", d);
            });
            row += cardH + 4;
        }
        g.disableScissor();
        ui.clip(0, height);
        drawScrollBar(g, x + W - 8, top, viewH, totalH);
    }

    // ------------------------------------------------------------------ Tab 4: Defenses & Control

    private void drawDefenses(GuiGraphics g, int x, int top, int bot, CompoundTag cur, int mx, int my) {
        if (cur == null) return;
        ListTag list = cur.getList("defenses", Tag.TAG_COMPOUND);
        long bal = st.getLong("balance");
        boolean hasCtrl = cur.getBoolean("wingCtrl");
        g.drawString(font, hasCtrl ? "Naval Station Control Facility: ACTIVE (" + cur.getInt("cx") + ", " + cur.getInt("cz") + ")"
                : "Naval Station Control Facility: Not built yet (add in Upgrades tab)", x + 8, top, hasCtrl ? 0xFF4ADE80 : 0xFFFDE047, false);

        int listTop = top + 13;
        int cardH = 34;
        int totalH = list.size() * (cardH + 4);
        int viewH = bot - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - viewH)));

        clip(g, x + 4, listTop, x + W - 4, bot);
        ui.clip(listTop, bot);
        int row = listTop - scroll;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag df = list.getCompound(i);
            String id = df.getString("id");
            boolean inst = df.getBoolean("installed");
            long price = df.getLong("price");
            g.fill(x + 6, row, x + W - 10, row + cardH, inst ? 0xFF13221C : 0xFF141C27);
            g.renderOutline(x + 6, row, W - 16, cardH, inst ? 0xFF285942 : 0xFF2A3B50);
            g.drawString(font, df.getString("title"), x + 12, row + 5, inst ? 0xFF4ADE80 : TXT, false);
            g.drawString(font, cut(font, df.getString("note"), W - 142), x + 12, row + 18, DIM, false);

            boolean can = !inst && bal >= price;
            String lbl = inst ? "DEPLOYED" : "Deploy " + Money.fmt(price);
            ui.button(g, font, x + W - 122, row + 9, 108, 16, lbl, can, inst ? 0xFF4ADE80 : can ? ACC : DIM, mx, my, () -> {
                CompoundTag d = new CompoundTag();
                d.putString("slot", id);
                d.putLong("shown", price);
                send("install_defense", d);
            });
            row += cardH + 4;
        }
        g.disableScissor();
        ui.clip(0, height);
        drawScrollBar(g, x + W - 8, listTop, viewH, totalH);
    }

    // ------------------------------------------------------------------ Tab 5: Staff & Security

    private void drawStaff(GuiGraphics g, int x, int top, int bot, CompoundTag cur, int mx, int my) {
        if (cur == null) return;
        ListTag list = cur.getList("staff", Tag.TAG_COMPOUND);
        long bal = st.getLong("balance");
        int cardH = 32;
        int totalH = list.size() * (cardH + 4);
        int viewH = bot - top;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, totalH - viewH)));

        clip(g, x + 4, top, x + W - 4, bot);
        ui.clip(top, bot);
        int row = top - scroll;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag sr = list.getCompound(i);
            String id = sr.getString("id");
            int have = sr.getInt("have"), max = sr.getInt("max");
            boolean locked = sr.getBoolean("locked");
            long fee = sr.getLong("fee");
            boolean full = have >= max;

            g.fill(x + 6, row, x + W - 10, row + cardH, 0xFF141C27);
            g.renderOutline(x + 6, row, W - 16, cardH, full ? 0xFF285942 : 0xFF2A3B50);
            g.drawString(font, sr.getString("title") + "  [" + have + "/" + max + "]", x + 12, row + 5, full ? 0xFF4ADE80 : locked ? DIM : TXT, false);
            g.drawString(font, cut(font, sr.getString("note"), W - 134), x + 12, row + 17, DIM, false);

            boolean can = !locked && !full && bal >= fee;
            String lbl = locked ? "Add Wing First" : full ? "Full Roster" : "Hire " + Money.fmt(fee);
            ui.button(g, font, x + W - 114, row + 8, 100, 16, lbl, can, locked ? WARN : full ? 0xFF4ADE80 : can ? ACC : DIM, mx, my, () -> {
                CompoundTag d = new CompoundTag();
                d.putString("role", id);
                d.putLong("shown", fee);
                send("hire_staff", d);
            });
            row += cardH + 4;
        }
        g.disableScissor();
        ui.clip(0, height);
        drawScrollBar(g, x + W - 8, top, viewH, totalH);
    }

    private void drawScrollBar(GuiGraphics g, int bx, int top, int viewH, int totalH) {
        if (totalH <= viewH) return;
        g.fill(bx, top, bx + 3, top + viewH, 0xFF1C2736);
        int th = Math.max(14, viewH * viewH / totalH);
        int ty = top + (viewH - th) * scroll / Math.max(1, totalH - viewH);
        g.fill(bx, ty, bx + 3, ty + th, 0xFF64748B);
    }
}
