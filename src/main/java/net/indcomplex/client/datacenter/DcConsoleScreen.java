/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.datacenter;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.datacenter.DcNet;
import net.indcomplex.datacenter.Rentals;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DcConsoleScreen extends FitScreen {
    private static final int W = 450, H = 264;
    private static final int BG = 0xF212171E, PANEL = 0xFF1B222B, CARD = 0xFF161C24, EDGE = 0xFF334150, BAR = 0xFF0C1016;
    private static final int TXT = 0xFFF2F5F8, DIM = 0xFF9AA7B6, GOLD = 0xFFE8A838;
    private static final int GREEN = 0xFF5CD07A, GREEN_BG = 0xFF153824, GREEN_BTN = 0xFF1B6E3E, GREEN_BTN_HI = 0xFF238A4F;
    private static final int CYAN = 0xFF38BDF8, CYAN_BG = 0xFF123244, CYAN_BTN = 0xFF175573, CYAN_BTN_HI = 0xFF1E7199;
    private static final int AMBER = 0xFFFBBF24, AMBER_BG = 0xFF3A2B10, AMBER_BTN = 0xFF6E4E14, AMBER_BTN_HI = 0xFF8C641B;
    private static final int RED = 0xFFF87171, RED_BG = 0xFF3D1719, RED_BTN = 0xFF7A2427, RED_BTN_HI = 0xFF9C2E32;
    private static final int BTN = 0xFF25303C, BTN_HI = 0xFF344354, GREY = 0xFF64748B;

    private final BlockPos pos;
    private CompoundTag st;
    private int tab = 0;        // 0 = Overview, 1 = Hosting Contracts, 2 = Business Link
    private int filter = 0;     // 0 = All, 1 = Active, 2 = Companies, 3 = Countries
    private int scroll = 0;
    private int tick = 0;
    private final List<int[]> zones = new ArrayList<>();
    private final List<Runnable> runs = new ArrayList<>();

    public DcConsoleScreen(BlockPos pos, CompoundTag initial) {
        super(Component.literal("Data Center Console"));
        this.pos = pos;
        this.st = initial;
    }

    boolean at(BlockPos p) { return pos.equals(p); }
    void apply(CompoundTag t) { this.st = t; }

    private void send(String action, String arg) {
        PacketDistributor.sendToServer(new DcNet.Req(pos, action, arg));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++tick % 40 == 0) send("refresh", ""); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    private String cut(String s, int maxW) {
        if (s == null || maxW <= 8) return "";
        return font.width(s) <= maxW ? s : font.plainSubstrByWidth(s, maxW - font.width("...")) + "...";
    }

    private void box(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void pill(GuiGraphics g, int x, int y, String text, int fg, int bg) {
        int pw = font.width(text) + 10;
        g.fill(x, y, x + pw, y + 12, bg);
        g.drawString(font, text, x + 5, y + 2, fg, false);
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, int col, int hi, String label, int mx, int my, Runnable run) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, over ? hi : col);
        g.drawString(font, cut(label, w - 6), x + (w - font.width(cut(label, w - 6))) / 2, y + (h - 8) / 2, TXT, false);
        zones.add(new int[]{x, y, w, h});
        runs.add(run);
    }

    private void disabledBtn(GuiGraphics g, int x, int y, int w, int h, String label) {
        g.fill(x, y, x + w, y + h, 0xFF1F2731);
        String c = cut(label, w - 6);
        g.drawString(font, c, x + (w - font.width(c)) / 2, y + (h - 8) / 2, GREY, false);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        zones.clear();
        runs.clear();
        int px = (width - W) / 2, py = (height - H) / 2;

        // Outer frame
        box(g, px, py, W, H, BG, EDGE);
        // Header bar
        g.fill(px + 1, py + 1, px + W - 1, py + 24, BAR);
        g.drawString(font, "DATA CENTER CONSOLE", px + 10, py + 8, TXT, false);

        String bizName = st.getString("bizName");
        if (!bizName.isEmpty()) {
            int bx = px + 132;
            pill(g, bx, py + 6, cut(bizName, 120), st.getBoolean("isBiz") ? CYAN : DIM, PANEL);
        }

        // Live Status Pill
        String status = st.getString("status");
        int sFg = GREEN, sBg = GREEN_BG;
        if (status.equals("OVERHEATING")) { sFg = AMBER; sBg = AMBER_BG; }
        else if (status.equals("NO POWER") || status.equals("NO UPLINK")) { sFg = RED; sBg = RED_BG; }
        else if (status.equals("PAUSED") || status.equals("IDLE")) { sFg = DIM; sBg = PANEL; }
        int spw = font.width(status) + 10;
        pill(g, px + W - 26 - spw, py + 6, status, sFg, sBg);
        button(g, px + W - 22, py + 5, 16, 14, RED_BTN, RED_BTN_HI, "X", mx, my, () -> onClose());

        // Navigation Tabs
        int ty = py + 28;
        int activeCount = st.getList("active", Tag.TAG_COMPOUND).size();
        String[] tabs = {"Overview & Health", "Hosting Contracts (" + activeCount + "/" + Rentals.MAX_RENTALS + ")", "Business Link"};
        int tx = px + 10;
        for (int i = 0; i < tabs.length; i++) {
            int tw = font.width(tabs[i]) + 18;
            boolean sel = tab == i;
            int idx = i;
            button(g, tx, ty, tw, 18, sel ? CYAN_BTN : PANEL, sel ? CYAN_BTN_HI : BTN_HI, tabs[i], mx, my, () -> { tab = idx; scroll = 0; });
            if (sel) g.fill(tx, ty + 16, tx + tw, ty + 18, CYAN);
            tx += tw + 6;
        }
        g.fill(px + 10, ty + 18, px + W - 10, ty + 19, EDGE);

        int cy = ty + 23;
        if (tab == 0) drawOverview(g, px, cy, mx, my);
        else if (tab == 1) drawContracts(g, px, cy, mx, my);
        else drawBusiness(g, px, cy, mx, my);

        String msg = st.getString("msg");
        g.fill(px + 1, py + H - 20, px + W - 1, py + H - 1, BAR);
        if (!msg.isEmpty()) {
            g.drawString(font, cut(msg, W - 20), px + 10, py + H - 14, st.getBoolean("ok") ? GREEN : AMBER, false);
        } else {
            g.drawString(font, "Auto-refreshes every 2s  |  Payouts deposit per in-game day (24,000 ticks)", px + 10, py + H - 14, DIM, false);
        }
    }

    // =========================================================================
    // TAB 0: OVERVIEW & HEALTH
    // =========================================================================
    private void drawOverview(GuiGraphics g, int px, int y, int mx, int my) {
        int cardW = (W - 20 - 18) / 4;
        int cardH = 48;

        int inst = st.getInt("inst"), cooled = st.getInt("cooled"), alloc = st.getInt("alloc"), free = st.getInt("free"), maxSrv = st.getInt("maxSrv");
        double loadKw = st.getDouble("loadKw"), coolKw = st.getDouble("coolKw");
        int sla = st.getInt("sla");
        long netDay = st.getLong("netDay");

        // Card 1: Servers
        box(g, px + 10, y, cardW, cardH, CARD, EDGE);
        g.drawString(font, "SERVERS", px + 16, y + 6, DIM, false);
        g.drawString(font, cooled + " / " + inst + " active", px + 16, y + 18, cooled > 0 ? GREEN : AMBER, false);
        g.drawString(font, cut(alloc + " rented | " + free + " free", cardW - 10), px + 16, y + 32, CYAN, false);

        // Card 2: Power
        int x2 = px + 10 + (cardW + 6);
        boolean powered = st.getBoolean("powered"), genFree = st.getBoolean("genFree");
        box(g, x2, y, cardW, cardH, CARD, EDGE);
        g.drawString(font, "POWER DRAW", x2 + 6, y + 6, DIM, false);
        g.drawString(font, String.format(Locale.ROOT, "%.1f kW", loadKw), x2 + 6, y + 18, powered ? TXT : RED, false);
        g.drawString(font, cut(st.getString("powerSrc"), cardW - 10), x2 + 6, y + 32, genFree ? GREEN : powered ? CYAN : RED, false);

        // Card 3: Cooling
        int x3 = px + 10 + (cardW + 6) * 2;
        double ratio = coolKw <= 0 ? (loadKw > 0 ? 2.0 : 0.0) : loadKw / coolKw;
        int coolCol = ratio > 1.0 ? RED : ratio > 0.8 ? AMBER : GREEN;
        box(g, x3, y, cardW, cardH, CARD, EDGE);
        g.drawString(font, "COOLING", x3 + 6, y + 6, DIM, false);
        g.drawString(font, String.format(Locale.ROOT, "%.0f / %.0f kW", loadKw, coolKw), x3 + 6, y + 18, coolCol, false);
        // Progress bar
        int bw = cardW - 12;
        g.fill(x3 + 6, y + 33, x3 + 6 + bw, y + 39, BAR);
        int fillW = (int) Math.min(bw, Math.round(bw * Math.min(1.0, ratio)));
        g.fill(x3 + 6, y + 33, x3 + 6 + fillW, y + 39, coolCol);

        // Card 4: Daily Net & SLA
        int x4 = px + 10 + (cardW + 6) * 3;
        box(g, x4, y, cardW, cardH, CARD, EDGE);
        g.drawString(font, "DAILY NET", x4 + 6, y + 6, DIM, false);
        g.drawString(font, Money.fmt(netDay) + "/day", x4 + 6, y + 18, netDay > 0 ? GREEN : DIM, false);
        g.drawString(font, "SLA Uptime: " + sla + "%", x4 + 6, y + 32, sla >= 95 ? GREEN : sla >= 80 ? AMBER : RED, false);

        // Hardware & Revenue Breakdown
        int y2 = y + cardH + 7;
        int halfW = (W - 26) / 2;
        box(g, px + 10, y2, halfW, 74, PANEL, EDGE);
        g.drawString(font, "HARDWARE & RACKS", px + 16, y2 + 6, GOLD, false);
        g.drawString(font, "Compute: " + st.getInt("cCooled") + " active (" + st.getInt("cAlloc") + " rented)", px + 16, y2 + 19, TXT, false);
        g.drawString(font, "Storage: " + st.getInt("sCooled") + " active (" + st.getInt("sAlloc") + " rented)", px + 16, y2 + 30, TXT, false);
        g.drawString(font, "AI Nodes: " + st.getInt("aCooled") + " active (" + st.getInt("aAlloc") + " rented)", px + 16, y2 + 41, TXT, false);
        g.drawString(font, "Racks: " + st.getInt("racks") + "  |  Fiber Uplink: " + st.getInt("fiber") + "/" + st.getInt("fiberMax")
                + "  |  Cap: " + inst + "/" + maxSrv, px + 16, y2 + 54, DIM, false);

        int rx = px + 16 + halfW;
        box(g, rx, y2, halfW, 74, PANEL, EDGE);
        g.drawString(font, "COOLING, UPS & DAILY EARNINGS", rx + 6, y2 + 6, GOLD, false);
        g.drawString(font, "Coolers: " + st.getInt("coolers") + "  |  Chillers: " + st.getInt("chillers")
                + "  |  UPS: " + st.getInt("upsN") + " (" + st.getInt("upsPct") + "%)", rx + 6, y2 + 19, TXT, false);
        g.drawString(font, "Base Hosting:  +" + Money.fmt(st.getLong("baseDay")) + " / game day", rx + 6, y2 + 32, GREEN, false);
        g.drawString(font, "Rental Contracts: +" + Money.fmt(st.getLong("rentDay")) + " / game day", rx + 6, y2 + 43, CYAN, false);
        g.drawString(font, "Power Bill: -" + Money.fmt(st.getLong("billDay")) + " / day" + (genFree ? " (Own Gen = $0)" : ""), rx + 6, y2 + 54, DIM, false);

        // Plain-English Fix Banner or Healthy Banner
        int y3 = y2 + 80;
        String fix = st.getString("fix");
        if (!fix.isEmpty()) {
            box(g, px + 10, y3, W - 20, 26, AMBER_BG, AMBER);
            g.drawString(font, "ACTION NEEDED: " + cut(fix, W - 110), px + 16, y3 + 9, AMBER, false);
        } else {
            double headroom = Math.max(0, coolKw - loadKw);
            String okLine = String.format(Locale.ROOT, "ALL SYSTEMS HEALTHY  |  Cooling Headroom: +%.1f kW  |  %d free cooled servers ready to rent!", headroom, free);
            box(g, px + 10, y3, W - 20, 26, GREEN_BG, GREEN);
            g.drawString(font, cut(okLine, W - 32), px + 16, y3 + 9, GREEN, false);
        }

        // Quick Actions Row
        int y4 = y3 + 32;
        int pause = st.getInt("pause");
        button(g, px + 10, y4, 118, 20, pause == 1 ? GREEN_BTN : AMBER_BTN, pause == 1 ? GREEN_BTN_HI : AMBER_BTN_HI,
                pause == 1 ? "Resume Data Center" : "Pause Data Center", mx, my, () -> send("pause", ""));

        int broken = st.getInt("broken");
        if (broken > 0) {
            button(g, px + 134, y4, 130, 20, RED_BTN, RED_BTN_HI, "Repair " + broken + " Broken Server" + (broken == 1 ? "" : "s"),
                    mx, my, () -> send("repair", ""));
        } else {
            disabledBtn(g, px + 134, y4, 130, 20, "0 Broken Servers");
        }

        button(g, px + 270, y4, 170, 20, CYAN_BTN, CYAN_BTN_HI, "Rent Server Capacity ->", mx, my, () -> { tab = 1; scroll = 0; });
    }

    // =========================================================================
    // TAB 1: HOSTING CONTRACTS (NPC COMPANIES & COUNTRIES)
    // =========================================================================
    private void drawContracts(GuiGraphics g, int px, int y, int mx, int my) {
        int cooled = st.getInt("cooled"), alloc = st.getInt("alloc"), free = st.getInt("free");
        int cFree = Math.max(0, st.getInt("cCooled") - st.getInt("cAlloc"));
        int sFree = Math.max(0, st.getInt("sCooled") - st.getInt("sAlloc"));
        int aFree = Math.max(0, st.getInt("aCooled") - st.getInt("aAlloc"));

        // Capacity bar
        box(g, px + 10, y, W - 20, 24, CARD, EDGE);
        String capText = "FREE COOLED: " + free + " (" + cFree + " Compute, " + sFree + " Storage, " + aFree + " AI)   |   ALLOCATED: " + alloc + "/" + cooled;
        g.drawString(font, cut(capText, W - 150), px + 16, y + 4, TXT, false);
        String rentDayStr = Money.fmt(st.getLong("rentDay")) + "/day";
        g.drawString(font, rentDayStr, px + W - 16 - font.width(rentDayStr), y + 4, GREEN, false);

        int barW = W - 32;
        g.fill(px + 16, y + 16, px + 16 + barW, y + 20, BAR);
        if (cooled > 0) {
            int aw = (int) Math.round(barW * (Math.min(alloc, cooled) / (double) cooled));
            g.fill(px + 16, y + 16, px + 16 + aw, y + 20, CYAN);
            g.fill(px + 16 + aw, y + 16, px + 16 + barW, y + 20, GREEN);
        }

        // Filter pills
        int fy = y + 28;
        String[] filters = {"All", "Active Tenants", "NPC Companies", "Countries"};
        int fx = px + 10;
        for (int i = 0; i < filters.length; i++) {
            int fw = font.width(filters[i]) + 14;
            int idx = i;
            boolean sel = filter == i;
            button(g, fx, fy, fw, 14, sel ? CYAN_BTN : PANEL, sel ? CYAN_BTN_HI : BTN_HI, filters[i], mx, my, () -> { filter = idx; scroll = 0; });
            fx += fw + 5;
        }
        g.drawString(font, "Scroll wheel for more", px + W - 10 - font.width("Scroll wheel for more"), fy + 3, DIM, false);

        // Build filtered list of items (active first, then offers)
        ListTag active = st.getList("active", Tag.TAG_COMPOUND);
        ListTag offers = st.getList("offers", Tag.TAG_COMPOUND);
        record Entry(boolean isActive, CompoundTag tag) {}
        List<Entry> rows = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            CompoundTag t = active.getCompound(i);
            boolean country = t.getBoolean("country");
            if (filter == 0 || filter == 1 || (filter == 2 && !country) || (filter == 3 && country)) rows.add(new Entry(true, t));
        }
        if (filter != 1) {
            for (int i = 0; i < offers.size(); i++) {
                CompoundTag t = offers.getCompound(i);
                boolean country = t.getBoolean("country");
                if (filter == 0 || (filter == 2 && !country) || (filter == 3 && country)) rows.add(new Entry(false, t));
            }
        }

        int listY = fy + 18;
        int rowH = 44;
        int visible = 3;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));

        if (rows.isEmpty()) {
            box(g, px + 10, listY, W - 20, 40, PANEL, EDGE);
            g.drawString(font, "No hosting contracts match this filter.", px + 18, listY + 16, DIM, false);
            return;
        }

        for (int i = scroll; i < Math.min(rows.size(), scroll + visible); i++) {
            Entry e = rows.get(i);
            CompoundTag t = e.tag();
            int ry = listY + (i - scroll) * (rowH + 4);
            boolean country = t.getBoolean("country");
            String req = formatReq(t.getInt("c"), t.getInt("s"), t.getInt("a"), t.getBoolean("ups"));

            if (e.isActive()) {
                boolean fault = t.getBoolean("fault");
                box(g, px + 10, ry, W - 20, rowH, fault ? RED_BG : 0xFF142620, fault ? RED : GREEN);
                pill(g, px + 16, ry + 5, country ? "COUNTRY" : "COMPANY", country ? GOLD : CYAN, BAR);
                g.drawString(font, cut(t.getString("title") + " (" + t.getString("tenant") + ")", 215), px + 70, ry + 7, TXT, false);

                String payStr = Money.fmt(t.getLong("pay")) + " / day";
                g.drawString(font, payStr, px + W - 92 - font.width(payStr), ry + 7, GREEN, false);

                String meta = "Allocated: " + req + "  |  " + t.getInt("days") + "d left  |  SLA: " + t.getInt("sla") + "% (min " + t.getInt("minSla") + "%)";
                g.drawString(font, cut(meta, W - 110), px + 16, ry + 20, DIM, false);

                String sub = fault ? "PAUSED: " + t.getString("why") + " (Misses: " + t.getInt("misses") + "/3)"
                        : "ACTIVE  |  Earned so far: " + Money.fmt(t.getLong("earned")) + "  |  Misses: " + t.getInt("misses") + "/3";
                g.drawString(font, cut(sub, W - 110), px + 16, ry + 31, fault ? AMBER : GREEN, false);

                String id = t.getString("id");
                button(g, px + W - 82, ry + 13, 66, 18, RED_BTN, RED_BTN_HI, "Cancel", mx, my, () -> send("cancel", id));
            } else {
                String cant = t.getString("cant");
                boolean can = cant.isEmpty();
                box(g, px + 10, ry, W - 20, rowH, PANEL, can ? EDGE : 0xFF262D36);
                pill(g, px + 16, ry + 5, country ? "COUNTRY" : "COMPANY", country ? GOLD : CYAN, BAR);
                g.drawString(font, cut(t.getString("title") + " (" + t.getString("tenant") + ")", 205), px + 70, ry + 7, TXT, false);

                String payStr = Money.fmt(t.getLong("pay")) + " / day";
                g.drawString(font, payStr, px + W - 114 - font.width(payStr), ry + 7, GREEN, false);

                String stInfo = country ? "  |  Standing: " + t.getInt("st") + " (min " + t.getInt("minSt") + ")" : "";
                String meta = "Needs: " + req + "  |  " + t.getInt("days") + " days  |  Min SLA: " + t.getInt("minSla") + "%" + stInfo;
                g.drawString(font, cut(meta, W - 126), px + 16, ry + 20, DIM, false);

                String bottom = can ? t.getString("sum") : cant;
                g.drawString(font, cut(bottom, W - 126), px + 16, ry + 31, can ? CYAN : AMBER, false);

                String id = t.getString("id");
                if (can) {
                    button(g, px + W - 106, ry + 13, 90, 18, GREEN_BTN, GREEN_BTN_HI, "Sign & Allocate", mx, my, () -> send("sign", id));
                } else {
                    disabledBtn(g, px + W - 106, ry + 13, 90, 18, "Requirements");
                }
            }
        }
    }

    private void drawBusiness(GuiGraphics g, int px, int y, int mx, int my) {
        int halfW = (W - 26) / 2;

        // Company Account Card
        box(g, px + 10, y, halfW, 74, PANEL, EDGE);
        g.drawString(font, "BUSINESS ACCOUNT LINK", px + 16, y + 6, GOLD, false);
        g.drawString(font, cut(st.getString("bizName"), halfW - 14), px + 16, y + 19, st.getBoolean("isBiz") ? CYAN : TXT, false);
        g.drawString(font, "Balance: " + Money.fmt(st.getLong("bizBal")), px + 16, y + 32, GREEN, false);
        g.drawString(font, cut(st.getBoolean("isBiz")
                ? "All hosting & rental payouts deposit to company."
                : "Claim land for a company to route pay to it.", halfW - 12), px + 16, y + 46, DIM, false);
        g.drawString(font, "Offline Earnings: " + (st.getBoolean("offlineOk") ? "ACTIVE (Manager on shift)" : "OFF (Hire Manager)"),
                px + 16, y + 58, st.getBoolean("offlineOk") ? GREEN : AMBER, false);

        // Staffing Card
        int rx = px + 16 + halfW;
        int techs = st.getInt("techs"), mgrs = st.getInt("mgrs");
        box(g, rx, y, halfW, 74, PANEL, EDGE);
        g.drawString(font, "DATA CENTER STAFFING", rx + 6, y + 6, GOLD, false);
        g.drawString(font, "Technicians: " + techs + "  (auto-mends broken servers)", rx + 6, y + 19, techs > 0 ? GREEN : AMBER, false);
        g.drawString(font, "Managers: " + mgrs + "  (keeps hosting earning offline)", rx + 6, y + 31, mgrs > 0 ? GREEN : AMBER, false);

        int bw = (halfW - 18) / 2;
        if (techs == 0) button(g, rx + 6, y + 46, bw, 20, GREEN_BTN, GREEN_BTN_HI, "Hire Tech $350", mx, my, () -> send("hire_tech", ""));
        else disabledBtn(g, rx + 6, y + 46, bw, 20, "Tech Active");
        if (mgrs == 0) button(g, rx + 12 + bw, y + 46, bw, 20, CYAN_BTN, CYAN_BTN_HI, "Hire Mgr $600", mx, my, () -> send("hire_mgr", ""));
        else disabledBtn(g, rx + 12 + bw, y + 46, bw, 20, "Mgr Active");

        // Upstream Chip Fab & Computer Manufacturing 4-Step Pipeline Strip
        int py2 = y + 82;
        box(g, px + 10, py2, W - 20, 102, CARD, EDGE);
        g.drawString(font, "LINKED CHIP FAB & COMPUTER MANUFACTURING PIPELINE", px + 16, py2 + 7, GOLD, false);

        CompoundTag pipe = st.getCompound("pipe");
        String[] labels = {"1. Wafer", "2. Litho / EUV", "3. Package & Test", "4. PC / Server"};
        int[] counts = {pipe.getInt("s1M"), pipe.getInt("s2M"), pipe.getInt("s3M"), pipe.getInt("s4M")};
        int[] states = {pipe.getInt("s1St"), pipe.getInt("s2St"), pipe.getInt("s3St"), pipe.getInt("s4St")};
        String[] extras = {
                counts[0] + " machine" + (counts[0] == 1 ? "" : "s"),
                counts[1] + (pipe.getBoolean("euv") ? " (EUV)" : " machines"),
                counts[2] + (pipe.getBoolean("lab") ? " + Lab" : " (No Lab)"),
                counts[3] + " line" + (counts[3] == 1 ? "" : "s")
        };

        int stepW = (W - 32 - 30) / 4;
        int sx = px + 16;
        int sy = py2 + 22;
        for (int i = 0; i < 4; i++) {
            int col = states[i] == 2 ? GREEN : states[i] == 1 ? AMBER : GREY;
            int bg = states[i] == 2 ? GREEN_BG : states[i] == 1 ? AMBER_BG : PANEL;
            box(g, sx, sy, stepW, 38, bg, col);
            g.drawString(font, labels[i], sx + 5, sy + 5, TXT, false);
            g.drawString(font, extras[i], sx + 5, sy + 16, col, false);
            g.drawString(font, states[i] == 2 ? "READY" : states[i] == 1 ? "NEEDS CREW/LAB" : "NOT BUILT", sx + 5, sy + 27, col, false);
            if (i < 3) g.drawString(font, "->", sx + stepW + 1, sy + 15, DIM, false);
            sx += stepW + 10;
        }

        g.drawString(font, "Fab Crew: " + pipe.getInt("fabCrew") + "  |  Computer Plant Crew: " + pipe.getInt("pcCrew")
                + "  |  Open Supply Orders: " + pipe.getInt("openOrders"), px + 16, py2 + 67, DIM, false);
        g.drawString(font, cut(pipe.getString("bottleneck"), W - 32), px + 16, py2 + 82, CYAN, false);
    }

    private static String formatReq(int c, int s, int a, boolean ups) {
        List<String> parts = new ArrayList<>();
        if (c > 0) parts.add(c + " Compute");
        if (s > 0) parts.add(s + " Storage");
        if (a > 0) parts.add(a + " AI");
        if (ups) parts.add("UPS");
        return String.join(" + ", parts);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) {
            for (int i = 0; i < zones.size(); i++) {
                int[] z = zones.get(i);
                if (mx >= z[0] && mx < z[0] + z[2] && my >= z[1] && my < z[1] + z[3]) {
                    runs.get(i).run();
                    return true;
                }
            }
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (tab == 1) scroll -= (int) Math.signum(dy);
        return true;
    }
}
