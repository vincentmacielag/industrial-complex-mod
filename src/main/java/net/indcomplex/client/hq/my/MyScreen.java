/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.hq.my;

import net.indcomplex.chain.ChainNet;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.computer.ComputerServer;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MyScreen extends FitScreen {
    private static final int W = 456, H = 260, FOOT = 24;
    private static final int BG = 0xF212171E, PANEL = 0xFF1B222B, PANEL_HI = 0xFF242E3A, CARD = 0xFF161C24,
            EDGE = 0xFF334150, BAR = 0xFF0C1016, GOLD = 0xFFE8A838, TXT = 0xFFF2F5F8, DIM = 0xFF9AA7B6,
            GREEN = 0xFF5CD07A, GREEN_BG = 0xFF153824, GREEN_BTN = 0xFF1B6E3E, GREEN_BTN_HI = 0xFF238A4F,
            CYAN = 0xFF38BDF8, CYAN_BG = 0xFF123244, CYAN_BTN = 0xFF175573, CYAN_BTN_HI = 0xFF1E7199,
            AMBER = 0xFFFBBF24, AMBER_BG = 0xFF3A2B10, AMBER_BTN = 0xFF6E4E14, AMBER_BTN_HI = 0xFF8C641B,
            RED = 0xFFF87171, RED_BG = 0xFF3D1719, RED_BTN = 0xFF7A2427, RED_BTN_HI = 0xFF9C2E32,
            GREY = 0xFF7A8694, GREY_BG = 0xFF202730, BTN = 0xFF25303C, BTN_HI = 0xFF344354;

    private static final int[] LIGHT = {RED, AMBER, GREEN, GREY};
    private static final int[] LIGHT_BG = {RED_BG, AMBER_BG, GREEN_BG, GREY_BG};
    private static final String[] LIGHT_LBL = {"ACTION", "WAITING", "RUNNING", "IDLE"};
    private static final int GREY_LIGHT = 3;

    private static final String[][] PAGES = {{"NEEDS", "Stock"}, {"STAFF", "Staff"}, {"JOBS", "Orders"}, {"MONEY", "Money"}};
    private static final String[][] PLACE_PAGES = {{"JOBS", "Overview"}, {"NEEDS", "Stock"}, {"STAFF", "Staff"}, {"MONEY", "Money"},
            {"DELIVER", "Transit"}, {"MACHINES", "Machines"}};
    private static final String[] EMPTY = {
            "Nothing is stored or missing. Open a facility to inspect its stock.",
            "Nobody is hired yet. Open a facility, then its Staff tab, to hire.",
            "No active orders yet. Open a facility's Production tab to set production, or take a contract in Market.",
            "No money history to show yet. Sales and transfers appear here."};

    private String place = "";
    private String from = "";
    private final CompoundTag where = new CompoundTag();
    private CompoundTag data = new CompoundTag();
    private String account = "", page = "JOBS", say = "";
    private boolean sayOk = true, loaded;
    private final Scroll scroll = new Scroll();
    private int ticks;
    private Row askRow;
    private Action ask;
    private Row typeRow;
    private String typeDo, typed = "";
    private CompoundTag typeArgs = new CompoundTag();
    private boolean picking;
    private String filter = "", pick = "", pageFilter = "";
    private int qty = 1;
    private final List<String[]> items = new ArrayList<>();
    private List<Component> tip;

    private static String displayName(String raw) { return "Myself".equals(raw) ? "Personal (No Company)" : raw; }

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    MyScreen(CompoundTag start) {
        super(Component.literal("My Company"));
        for (String k : new String[]{"desk", "computer"}) if (start.contains(k)) where.putLong(k, start.getLong(k));
        account = start.getString("account");
        if (!account.isEmpty()) page = "FACILITIES";
    }

    void apply(CompoundTag d) {
        if (d.contains("no")) { say = d.getString("no"); sayOk = false; return; }
        String got = d.getString("account");
        if (d.contains("askedPlace") && !d.getString("askedPlace").equals(place)) return;
        if (d.contains("asked") && place.isEmpty() && (!d.getString("asked").equals(account) || !account.isEmpty() && !d.getString("askedPage").equals(page)))
            return;
        if (!place.isEmpty() && !d.getString("place").isEmpty() && !d.getString("page").equals(page)) return;
        if (!got.equals(account) || !d.getString("page").equals(got.isEmpty() ? "" : page)) scroll.off = 0;
        data = d;
        place = d.getString("place");
        loaded = true;
        account = got;
        if (!got.isEmpty()) page = d.getString("page");
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
    }

    void ask() { send(account.isEmpty() && place.isEmpty() ? "list" : "open", null); }

    private void send(String action, CompoundTag extra) {
        CompoundTag t = where.copy();
        t.putString("account", account);
        t.putString("page", page);
        t.putString("place", place);
        if (extra != null) t.merge(extra);
        MyClient.send(action, t);
    }

    private void openChain(int cid) {
        CompoundTag t = new CompoundTag();
        t.putInt("cid", cid);
        PacketDistributor.sendToServer(new ChainNet.Req("open", t));
    }

    void jump(String key, String toAccount, String toPage) { if (key.isEmpty()) go(toAccount, toPage); else goPlace(key, toAccount, toPage); }
    private void goPlace(String key, String toAccount, String toPage) {
        if (place.isEmpty()) from = account;
        place = key;
        show(toAccount, toPage);
    }
    private void go(String toAccount, String toPage) {
        place = "";
        show(toAccount, toPage);
    }

    private void back() {
        if (!place.isEmpty() && !from.isEmpty()) go(from, "FACILITIES");
        else if (place.isEmpty() && page.equals("ADD")) go(account, "FACILITIES");
        else go("", "JOBS");
    }

    private void show(String toAccount, String toPage) {
        account = toAccount; page = toPage; scroll.off = 0; say = ""; loaded = false; data = new CompoundTag(); ask = null; typeRow = null; typeArgs = new CompoundTag(); picking = false; pageFilter = "";
        ask();
    }

    @Override protected void init() { fit(W, H); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (++ticks % 100 == 0 && ask == null && typeRow == null && !picking) ask();
    }

    private void press(Row row, Action a) {
        if (a.id().equals("client:open")) { go(a.args().getString("account"), "FACILITIES"); return; }
        if (a.id().equals("client:rename")) { typeRow = row; typeDo = "rename"; typeArgs = new CompoundTag(); typed = ""; return; }
        if (a.id().equals("client:place")) { goPlace(a.args().getString("key"), account, page); return; }
        if (a.id().equals("client:mine")) { net.indcomplex.client.minemgmt.MineClient.open(a.args().getString("pad"), where); return; }
        if (a.id().equals("client:site")) { net.indcomplex.client.estate.SiteClient.open(a.args().getInt("claim")); return; }
        if (a.id().equals("client:app")) {
            var app = TabletApps.get(a.args().getString("app"));
            if (app != null) app.open().run();
            if (app != null && a.args().contains("cid")) {
                CompoundTag c = new CompoundTag();
                c.putString("id", a.args().getString("cid"));
                net.indcomplex.client.business.BizClient.send("select", c);
            }
            return;
        }
        if (a.id().equals("client:heli")) { net.indcomplex.client.ship.FlightClient.openAt(a.args().getInt("x"), a.args().getInt("z")); return; }
        if (a.id().equals("client:build")) { net.indcomplex.client.estate.BuildClient.open(a.args().getInt("claim")); return; }
        if (a.id().equals("client:paywith")) { send("paywith", a.args().copy()); return; }
        if (a.id().equals("client:sites")) { net.indcomplex.client.campus.CampusClient.openSites(); return; }
        if (a.id().equals("client:equip")) { net.indcomplex.client.turnkey.install.EquipScreen.open(a.args().getString("key")); return; }
        if (a.id().equals("client:why")) { say = a.args().getString("why"); sayOk = false; return; }
        if (a.id().equals("client:page")) { goPlace(place, account, a.args().getString("page")); return; }
        if (a.id().equals("client:staff")) { goPlace(place, account, "STAFF"); return; }
        if (a.id().equals("client:type")) { typeRow = row; typeDo = a.args().getString("do"); typeArgs = a.args().copy(); typed = ""; return; }
        if (a.id().equals("client:parent")) { MyClient.back = where.copy(); send("parent", null); return; }
        if (a.id().equals("showme") && a.args().contains("x")) {
            CompoundTag p = a.args();
            BlockPos at = new BlockPos(p.getInt("x"), p.getInt("y"), p.getInt("z"));
            RealtyClient.setWaypoint(at, row.title());
            say = "Waypoint set: " + at.getX() + ", " + at.getY() + ", " + at.getZ() + " — follow the arrow at the top of the screen.";
            sayOk = true;
            return;
        }
        if (a.confirm() || a.id().equals("fire") || a.id().equals("cancel")) { askRow = row; ask = a; return; }
        act(row, a);
    }

    private void act(Row row, Action a) {
        say = "";
        if (a.id().equals("move")) { send("move", a.args().copy()); return; }
        CompoundTag t = new CompoundTag();
        t.putString("line", row.provider());
        t.putString("do", a.id());
        t.put("args", a.args());
        send("act", t);
    }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), Math.max(20, w)); }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (FormattedCharSequence line : wrap(s, w)) { g.drawString(font, line, x, y, colour, false); y += 10; }
        return y;
    }

    private String cut(String s, int w) {
        if (w <= 4) return "";
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 7)) + "..";
    }

    private int pill(GuiGraphics g, int x, int y, String label, int fg, int bg) {
        int pw = font.width(label) + 8;
        g.fill(x, y, x + pw, y + 10, bg);
        g.renderOutline(x, y, pw, 10, fg);
        g.drawString(font, label, x + 4, y + 1, fg, false);
        return pw;
    }

    private void btn(GuiGraphics g, int x, int y, int w, int h, String label, int bg, int hovBg, int edge, int fg, int mx, int my, int top, int bottom, Runnable run) {
        int lo = Math.max(y, top), hi = Math.min(y + h, bottom);
        boolean seen = hi - lo >= 9, over = seen && run != null && mx >= x && mx < x + w && my >= lo && my < hi;
        g.fill(x, y, x + w, y + h, over ? TXT : edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, over ? hovBg : bg);
        String s = cut(label, w - 6);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, fg, false);
        if (seen && run != null) hits.add(new Hit(x, lo, w, hi - lo, run));
    }

    private int topBtn(GuiGraphics g, int x, int y, String label, int mx, int my, Runnable run) {
        int w = font.width(label) + 12;
        btn(g, x - w, y, w, 14, label, BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, run);
        return x - w - 4;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        tip = null;
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x8C000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        boolean list = account.isEmpty() && place.isEmpty();
        boolean cards = !list && place.isEmpty() && page.equals("FACILITIES");
        int head = list ? 40 : 44;

        g.fill(x, y, x + W, y + head, BAR);
        g.fill(x, y + head - 1, x + W, y + head, GOLD);

        // Top-right navigation controls
        int right = topBtn(g, x + W - 4, y + 3, "Close", mx, my, this::onClose);
        if (where.isEmpty()) right = topBtn(g, right, y + 3, "Home", mx, my, TabletApps::home);
        if (!list && place.isEmpty() && account.startsWith("b:")) {
            String bizId = account.substring(2);
            right = topBtn(g, right, y + 3, "Members & Invites", mx, my, () -> net.indcomplex.client.business.BizScreen.openPeople(bizId));
        }

        if (list) {
            g.drawString(font, "MY COMPANY", x + 8, y + 6, GOLD, false);
            if (where.contains("desk")) right = topBtn(g, right, y + 3, "Headquarters", mx, my, () -> send("hq", null));
            // KPI Strip (row 2 of header)
            if (loaded) {
                int ky = y + 22;
                long totalBal = data.contains("totalBal") ? data.getLong("totalBal") : data.getLong("bal");
                int alerts = data.getInt("alerts"), waiting = data.getInt("waiting"), contracts = data.getInt("contracts");
                int kx = x + 8;
                String cashTxt = "Total Cash: " + Money.fmt(totalBal);
                g.drawString(font, cashTxt, kx, ky + 3, GREEN, false);
                kx += font.width(cashTxt) + 12;
                String conTxt = "Active Contracts: " + contracts;
                g.drawString(font, conTxt, kx, ky + 3, contracts > 0 ? CYAN : DIM, false);
                kx += font.width(conTxt) + 12;
                if (alerts > 0) {
                    pill(g, kx, ky + 2, alerts + (alerts == 1 ? " ALERT" : " ALERTS"), RED, RED_BG);
                } else if (waiting > 0) {
                    pill(g, kx, ky + 2, waiting + " WAITING", AMBER, AMBER_BG);
                } else {
                    pill(g, kx, ky + 2, "ALL CLEAR", GREEN, GREEN_BG);
                }
            }
        } else {
            btn(g, x + 4, y + 3, 40, 14, "Back", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, this::back);
            int nx = x + 48;
            // Status pill right next to company/facility name
            if (loaded && data.contains("light")) {
                int lt = Math.max(0, Math.min(3, data.getInt("light")));
                nx += pill(g, nx, y + 5, LIGHT_LBL[lt], LIGHT[lt], LIGHT_BG[lt]) + 6;
            }
            // Right-side KPIs on top row: Balance + Contracts + Alerts
            int rx = right - 2;
            if (loaded) {
                int alerts = data.getInt("alerts");
                if (alerts > 0) {
                    String aLbl = alerts + "!";
                    int aw = font.width(aLbl) + 8;
                    rx -= aw;
                    pill(g, rx, y + 5, aLbl, RED, RED_BG);
                    rx -= 6;
                }
                int cons = data.getInt("contracts");
                if (place.isEmpty() && cons > 0) {
                    String cLbl = cons + " contract" + (cons == 1 ? "" : "s");
                    int cw = font.width(cLbl) + 8;
                    rx -= cw;
                    pill(g, rx, y + 5, cLbl, CYAN, CYAN_BG);
                    rx -= 6;
                }
                String bal = Money.fmt(data.getLong("bal"));
                int bw = font.width(bal);
                rx -= bw;
                g.drawString(font, bal, rx, y + 6, GREEN, false);
                rx -= 8;
            }
            String name = displayName(data.getString("name"));
            g.drawString(font, cut(name, Math.max(20, rx - nx)), nx, y + 6, GOLD, false);

            // Tab Bar (row 2 of header) with red/amber alert badges
            List<String[]> tabs = new ArrayList<>(Arrays.asList(place.isEmpty() ? PAGES : PLACE_PAGES));
            if (place.isEmpty() && data.getBoolean("facilities")) tabs.add(0, new String[]{"FACILITIES", "Facilities"});
            boolean make = !place.isEmpty() && data.getBoolean("make");
            if (make) tabs.add(1, new String[]{"MAKE", "Production"});
            String on = page.equals("ADD") ? "FACILITIES" : page;
            CompoundTag ta = data.getCompound("tabAlerts"), tw = data.getCompound("tabWait");

            int availW = W - 12, gap = 3;
            int totalMin = 0;
            int[] widths = new int[tabs.size()];
            for (int i = 0; i < tabs.size(); i++) {
                String id = tabs.get(i)[0];
                int badgeExtra = ta.getInt(id) > 0 ? 12 : tw.getInt(id) > 0 ? 6 : 0;
                widths[i] = Math.max(44, font.width(tabs.get(i)[1]) + 12 + badgeExtra);
                totalMin += widths[i] + (i > 0 ? gap : 0);
            }
            if (totalMin > availW) {
                double scale = (double) (availW - gap * (tabs.size() - 1)) / Math.max(1, totalMin - gap * (tabs.size() - 1));
                for (int i = 0; i < widths.length; i++) widths[i] = Math.max(32, (int) Math.floor(widths[i] * scale));
            }

            int px = x + 6;
            for (int i = 0; i < tabs.size(); i++) {
                String to = tabs.get(i)[0], lbl = tabs.get(i)[1];
                int bw = widths[i];
                boolean sel = to.equals(on);
                int redN = ta.getInt(to), waitN = tw.getInt(to);
                btn(g, px, y + 23, bw, 16, lbl, sel ? 0xFF283444 : CARD, BTN_HI, sel ? GOLD : EDGE, sel ? TXT : DIM, mx, my, 0, height,
                        () -> { if (place.isEmpty()) go(account, to); else goPlace(place, account, to); });
                if (sel) g.fill(px + 1, y + 38, px + bw - 1, y + 40, GOLD);
                if (redN > 0) {
                    String bStr = redN > 9 ? "9+" : Integer.toString(redN);
                    int dotW = Math.max(9, font.width(bStr) + 4);
                    int dx = px + bw - dotW - 1, dy = y + 21;
                    g.fill(dx, dy, dx + dotW, dy + 9, RED);
                    g.drawString(font, bStr, dx + (dotW - font.width(bStr)) / 2, dy + 1, 0xFF140808, false);
                } else if (waitN > 0) {
                    g.fill(px + bw - 6, y + 24, px + bw - 2, y + 28, AMBER);
                }
                px += bw + gap;
            }
        }

        // --- Quick Active Supply Chains Strip + Company Operations Control Bar ---
        ListTag chains = loaded && place.isEmpty() && !picking ? data.getList("chains", Tag.TAG_COMPOUND) : new ListTag();
        int chainBarH = !chains.isEmpty() ? 22 : 0;
        boolean showOpsBar = !list && loaded && !picking && data.getBoolean("canManage") && !page.equals("ADD");
        int opsBarH = showOpsBar ? 22 : 0;

        boolean order = !list && place.isEmpty() && data.getBoolean("order") && !picking;
        int said = say.isEmpty() ? 1 : Math.min(10, wrap(say, W - 16).size()), footer = Math.max(FOOT, said * 10 + 6);
        String foot1 = list && loaded ? "+ New Company" : cards && loaded && data.getBoolean("owner") ? "+ Add Facility" : null;
        int bottomBtnH = (order || foot1 != null) && !picking ? 18 : 0;

        int ly = y + head + 4;
        if (showOpsBar) {
            drawOpsBar(g, x + 5, ly, W - 10, mx, my);
            ly += opsBarH + 2;
        }
        if (chainBarH > 0) {
            drawChainStrip(g, chains, x + 5, ly, W - 10, mx, my);
            ly += chainBarH + 3;
        }
        int lh = y + H - footer - bottomBtnH - 3 - ly;
        int lx = x + 5, lw = W - 14;

        if (!loaded) g.drawString(font, "Loading...", lx + 6, ly + 8, DIM, false);
        else if (picking) picker(g, lx, ly, lw, lh, mx, my);
        else if (list || cards) listPage(g, lx, ly, lw, lh, mx, my);
        else companyPage(g, lx, ly, lw, lh, mx, my);

        int botX = lx;
        if (order) {
            btn(g, botX, y + H - footer - 18, 86, 15, "+ Robot Order", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height,
                    () -> { picking = true; filter = ""; pick = ""; qty = 1; scroll.off = 0; });
            botX += 90;
        }
        if (foot1 != null && !picking) btn(g, botX, y + H - footer - 18, 102, 15, foot1, GREEN_BTN, GREEN_BTN_HI, GREEN, TXT, mx, my, 0, height,
                list ? () -> MyClient.newCompany(where) : () -> go(account, "ADD"));

        // Footer
        g.fill(x, y + H - footer, x + W, y + H, BAR);
        g.fill(x, y + H - footer, x + W, y + H - footer + 1, EDGE);
        String foot = say;
        int colour = sayOk ? GREEN : RED;
        if (foot.isEmpty()) {
            foot = list ? "Click any company or facility to open it. Red = needs action, amber = waiting, green = running." : "";
            colour = DIM;
        }
        List<FormattedCharSequence> lines = wrap(foot, W - 16);
        for (int i = 0; i < Math.min(10, lines.size()); i++)
            g.drawString(font, lines.get(i), x + 8, y + H - footer + (lines.size() == 1 ? 8 : 4) + i * 10, colour, false);

        if (ask != null) confirm(g, x, y, mx, my);
        if (typeRow != null) amount(g, x, y, mx, my);
        if (tip != null && !tip.isEmpty() && ask == null && typeRow == null) g.renderComponentTooltip(font, tip, mx, my);
    }

    /** Compact 1-click operations control bar inside every Company page: Autonomous ON/OFF, Hire Manager, Auto-Buy budget, Integration link. */
    private void drawOpsBar(GuiGraphics g, int x, int y, int w, int mx, int my) {
        g.fill(x, y, x + w, y + 20, CARD);
        g.renderOutline(x, y, w, 20, EDGE);
        boolean auto = data.getBoolean("auto");
        boolean hasMgr = data.getBoolean("hasMgr");
        long sup = data.getLong("supBudget");
        int cx = x + 5;
        String autoLbl = auto ? "Auto: ON" : "Auto: OFF";
        int aw = font.width(autoLbl) + 12;
        btn(g, cx, y + 3, aw, 14, autoLbl, auto ? GREEN_BTN : GREY_BG, auto ? GREEN_BTN_HI : BTN_HI, auto ? GREEN : GREY, auto ? TXT : DIM, mx, my, 0, height,
                () -> send("toggle_auto", new CompoundTag()));
        cx += aw + 5;
        if (!hasMgr) {
            String mgrLbl = "+ Hire Manager";
            int mw = font.width(mgrLbl) + 12;
            btn(g, cx, y + 3, mw, 14, mgrLbl, GREEN_BTN, GREEN_BTN_HI, GREEN, TXT, mx, my, 0, height,
                    () -> send("hire_manager", new CompoundTag()));
            cx += mw + 6;
            int hintW = x + w - 6 - cx;
            if (hintW > 20) g.drawString(font, cut("Hire a manager to auto-buy supplies & run contracts", hintW), cx, y + 6, AMBER, false);
        } else {
            cx += pill(g, cx, y + 5, "MANAGER", GREEN, GREEN_BG) + 5;
            String buyLbl = sup > 0 ? "Auto-Buy: " + shortMoney(sup) + "/d" : "Auto-Buy: OFF";
            int bw = font.width(buyLbl) + 12;
            btn(g, cx, y + 3, bw, 14, buyLbl, sup > 0 ? CYAN_BTN : GREY_BG, sup > 0 ? CYAN_BTN_HI : BTN_HI, sup > 0 ? CYAN : GREY, sup > 0 ? TXT : DIM, mx, my, 0, height,
                    () -> send("toggle_autobuy", new CompoundTag()));
            if (mx >= cx && mx < cx + bw && my >= y + 3 && my < y + 17) {
                tip = List.of(
                        Component.literal(sup > 0 ? "Manager Auto-Buy: " + Money.fmt(sup) + "/day" : "Manager Auto-Buy: OFF"),
                        Component.literal(sup > 0 ? "Click to turn automatic supply buying OFF." : "Click to turn ON automatic supply buying ($50,000/day)."));
            }
            cx += bw + 3;
            if (sup > 0) {
                btn(g, cx, y + 3, 16, 14, "+", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> {
                    CompoundTag t = new CompoundTag(); t.putBoolean("bump", true); send("toggle_autobuy", t);
                });
                if (mx >= cx && mx < cx + 16 && my >= y + 3 && my < y + 17) {
                    tip = List.of(
                            Component.literal("Raise Daily Auto-Buy Budget"),
                            Component.literal("Current: " + Money.fmt(sup) + "/day. Click to cycle ($50k -> $100k -> $250k -> $500k -> $1M -> $2.5M)."));
                }
                cx += 20;
            }
            String link = data.getString("flowLink");
            if (!link.isEmpty()) {
                int avail = x + w - 5 - cx;
                String lbl = cut("Supply " + link, Math.max(10, avail - 10));
                int pw = font.width(lbl) + 8;
                if (pw <= avail) pill(g, x + w - 5 - pw, y + 5, lbl, CYAN, CYAN_BG);
            } else {
                String stSum = data.getString("staffSum");
                if (!stSum.isEmpty() && cx + font.width(stSum) + 6 < x + w) {
                    g.drawString(font, stSum, x + w - 6 - font.width(stSum), y + 6, DIM, false);
                }
            }
        }
    }

    private static String shortMoney(long v) {
        if (Math.abs(v) >= 1_000_000) return String.format("$%.1fM", v / 1_000_000.0);
        if (Math.abs(v) >= 10_000) return String.format("$%.0fk", v / 1_000.0);
        return Money.fmt(v);
    }

    private int chainPage = 0;

    /** Sleek 1-click bar at the top showing active contract supply chains so players never hunt across menus. */
    private void drawChainStrip(GuiGraphics g, ListTag chains, int x, int y, int w, int mx, int my) {
        g.fill(x, y, x + w, y + 20, CYAN_BG);
        g.renderOutline(x, y, w, 20, CYAN);
        int cx = x + 6;
        String hdr = chains.size() > 2 ? "CHAINS (" + chains.size() + "):" : "ACTIVE CHAINS:";
        g.drawString(font, hdr, cx, y + 6, CYAN, false);
        cx += font.width(hdr) + 6;
        int pages = (chains.size() + 1) / 2;
        if (chainPage >= pages) chainPage = 0;
        int navW = pages > 1 ? 30 : 0;
        int avail = x + w - 4 - navW - cx;
        int start = chainPage * 2;
        int shown = Math.min(2, chains.size() - start);
        int slotW = (avail - (shown - 1) * 4) / Math.max(1, shown);
        for (int i = 0; i < shown; i++) {
            CompoundTag ch = chains.getCompound(start + i);
            int cid = ch.getInt("cid");
            boolean on = ch.getBoolean("on");
            int stuck = ch.getInt("stuck");
            int sx = cx + i * (slotW + 4);
            int dot = stuck > 0 ? RED : on ? GREEN : AMBER;
            String pct = ch.contains("pct") ? " " + ch.getInt("pct") + "%" : "";
            String title = cut(ch.getString("title") + pct, slotW - 84);
            g.fill(sx + 2, y + 7, sx + 6, y + 13, dot);
            g.drawString(font, title, sx + 9, y + 6, TXT, false);
            int bw = 74;
            btn(g, sx + slotW - bw, y + 3, bw, 14, "Supply Chain", CYAN_BTN, CYAN_BTN_HI, CYAN, TXT, mx, my, 0, height, () -> openChain(cid));
        }
        if (pages > 1) {
            int nx = x + w - navW - 2;
            btn(g, nx, y + 3, 13, 14, "<", BTN, BTN_HI, CYAN, TXT, mx, my, 0, height, () -> chainPage = (chainPage + pages - 1) % pages);
            btn(g, nx + 15, y + 3, 13, 14, ">", BTN, BTN_HI, CYAN, TXT, mx, my, 0, height, () -> chainPage = (chainPage + 1) % pages);
        }
    }

    // ------------------------------------------------------------------ input modals
    private void amount(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 270, bx = x + (W - bw) / 2, bh = 80, by = y + (H - bh) / 2;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        boolean name = typeDo.equals("rename");
        boolean isQty = typeArgs.getBoolean("qty");
        String prompt = name ? "Type new name, then Enter (empty = auto)."
                : !typeArgs.getString("prompt").isEmpty() ? cut(typeArgs.getString("prompt"), bw - 20)
                : typeDo.equals("money") ? cut(typeRow.title() + ": enter dollars, Enter.", bw - 20)
                : "Enter amount in dollars, then Enter.";
        g.drawString(font, prompt, bx + 10, by + 10, TXT, false);
        g.fill(bx + 10, by + 24, bx + bw - 10, by + 40, PANEL_HI);
        g.renderOutline(bx + 10, by + 24, bw - 20, 16, GOLD);
        g.drawString(font, (name || isQty ? "" : "$") + typed + "_", bx + 14, by + 28, TXT, false);
        btn(g, bx + 32, by + 54, 90, 15, "Set", GREEN_BTN, GREEN_BTN_HI, GREEN, TXT, mx, my, 0, height, this::setAmount);
        btn(g, bx + bw - 122, by + 54, 90, 15, "Cancel", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> { typeRow = null; typeArgs = new CompoundTag(); });
        g.pose().popPose();
    }

    private void setAmount() {
        if (typeRow != null && typeDo.equals("rename")) {
            CompoundTag n = new CompoundTag();
            n.putString("key", place);
            n.putString("to", typed);
            typeRow = null;
            typeArgs = new CompoundTag();
            send("rename", n);
            return;
        }
        if (typeRow == null || typed.isEmpty()) return;
        long val;
        try { val = Long.parseLong(typed); } catch (NumberFormatException ex) { return; }
        if (typeDo.equals("money")) {
            CompoundTag m = new CompoundTag();
            m.putString("to", typeRow.key().substring(3));
            m.putLong("n", val);
            typeRow = null;
            typeArgs = new CompoundTag();
            send("money", m);
            return;
        }
        CompoundTag t = typeArgs.copy();
        if (typeArgs.getBoolean("qty")) t.putInt("qty", (int) Math.min(Integer.MAX_VALUE, val));
        else t.putLong("value", val);
        Row row = typeRow;
        typeRow = null;
        typeArgs = new CompoundTag();
        act(row, new Action(typeDo, "", t, false));
    }

    // ------------------------------------------------------------------ companies & facilities tree
    private record Entry(int indent, CompoundTag tag, boolean isPlace) {}

    private List<Entry> tree() {
        List<Entry> out = new ArrayList<>();
        ListTag places = data.getList("places", Tag.TAG_COMPOUND), list = data.getList("list", Tag.TAG_COMPOUND);
        if (!account.isEmpty()) {
            for (Tag t : places) out.add(new Entry(0, (CompoundTag) t, true));
            return out;
        }
        Set<String> done = new HashSet<>();
        for (Tag t : list) {
            CompoundTag c = (CompoundTag) t;
            if (!c.getString("tag").equals("Parent company")) continue;
            company(out, done, c, 0, places);
            for (Tag u : list) if (((CompoundTag) u).getString("tag").equals("Part of " + c.getString("name"))) company(out, done, (CompoundTag) u, 12, places);
        }
        for (Tag t : list) if (!((CompoundTag) t).getString("account").startsWith("p:")) company(out, done, (CompoundTag) t, 0, places);
        for (Tag t : list) if (((CompoundTag) t).getString("account").startsWith("p:")) company(out, done, (CompoundTag) t, 0, places);
        for (Tag t : places) {
            String a = ((CompoundTag) t).getString("account");
            if (!a.startsWith("p:") && !done.contains(a)) out.add(new Entry(12, (CompoundTag) t, true));
        }
        return out;
    }

    private static void company(List<Entry> out, Set<String> done, CompoundTag c, int indent, ListTag places) {
        String account = c.getString("account");
        if (!done.add(account)) return;
        out.add(new Entry(indent, c, false));
        for (Tag t : places) {
            String a = ((CompoundTag) t).getString("account");
            if (account.startsWith("p:") ? a.startsWith("p:") : a.equals(account)) out.add(new Entry(indent + 12, (CompoundTag) t, true));
        }
    }

    private void listPage(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        List<Entry> all = tree();
        if (all.isEmpty()) {
            text(g, "No facilities yet. Click \"+ Add Facility\" below to register land or mines, or to buy land and build.", x + 6, y + 8, w - 12, DIM);
            return;
        }
        int[] heights = new int[all.size()];
        int total = 0;
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            int in = e.indent();
            CompoundTag c = e.tag();
            String displayLine = !e.isPlace() && !c.getString("workSum").isEmpty() && c.getInt("light") != 0 ? c.getString("workSum") : c.getString("line");
            int lineH = wrap(two(displayLine, w - in - 32), w - in - 32).size() * 10;
            String s = sub(e);
            boolean hasOpsRow = !e.isPlace() && c.contains("staffSum");
            heights[i] = 10 + 11 + (hasOpsRow ? 12 : 0) + (s.isEmpty() ? 0 : 10) + lineH + 4;
            total += heights[i];
        }
        int cy = y - scroll.set(total, h);
        clip(g, x, y, x + w + 8, y + h);
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            CompoundTag c = e.tag();
            int left = x + e.indent();
            int rh = heights[i] - 3, light = Math.max(0, Math.min(3, c.getInt("light")));
            if (cy + rh > y && cy < y + h) {
                boolean over = ask == null && mx >= left && mx < x + w && my >= Math.max(y, cy) && my < Math.min(y + h, cy + rh);
                // Tree connector lines for nested facilities / subsidiaries
                if (e.indent() > 0) {
                    g.fill(left - 7, cy, left - 6, cy + rh / 2 + 1, EDGE);
                    g.fill(left - 6, cy + rh / 2, left, cy + rh / 2 + 1, EDGE);
                }
                g.fill(left, cy, x + w, cy + rh, over ? PANEL_HI : e.isPlace() ? PANEL : CARD);
                if (!e.isPlace()) g.renderOutline(left, cy, x + w - left, rh, over ? GOLD : EDGE);
                g.fill(left, cy, left + 3, cy + rh, LIGHT[light]);

                int inX = left + 8;
                // Status pill + Name on row 1
                int pw = pill(g, inX, cy + 4, LIGHT_LBL[light], LIGHT[light], LIGHT_BG[light]);
                int nameX = inX + pw + 5;
                if (!e.isPlace() && c.contains("hasMgr")) {
                    boolean hasMgr = c.getBoolean("hasMgr"), auto = c.getBoolean("auto");
                    String mLbl = hasMgr ? (auto ? "AUTO" : "PAUSED") : "MANUAL";
                    int mFg = hasMgr ? (auto ? GREEN : AMBER) : GREY;
                    int mBg = hasMgr ? (auto ? GREEN_BG : AMBER_BG) : GREY_BG;
                    nameX += pill(g, nameX, cy + 4, mLbl, mFg, mBg) + 5;
                }
                int rightLim = x + w - 16;
                if (!e.isPlace() && c.contains("bal")) {
                    String rev = c.getLong("today") > 0 ? " (+" + shortMoney(c.getLong("today")) + ")" : "";
                    String bal = Money.fmt(c.getLong("bal")) + rev;
                    g.drawString(font, bal, rightLim - font.width(bal), cy + 5, GREEN, false);
                    rightLim -= font.width(bal) + 8;
                } else if (c.contains("today")) {
                    String money = "Today +" + Money.fmt(c.getLong("today"));
                    g.drawString(font, money, rightLim - font.width(money), cy + 5, c.getLong("today") > 0 ? GREEN : DIM, false);
                    rightLim -= font.width(money) + 8;
                }
                g.drawString(font, cut(displayName(c.getString("name")), Math.max(20, rightLim - nameX)), nameX, cy + 5, e.isPlace() ? TXT : GOLD, false);

                int ty = cy + 16;
                if (!e.isPlace() && c.contains("staffSum")) {
                    int ox = inX;
                    String stTxt = "Staff: " + c.getString("staffSum");
                    g.drawString(font, stTxt, ox, ty + 1, c.getBoolean("hasMgr") ? DIM : AMBER, false);
                    ox += font.width(stTxt) + 8;
                    long sup = c.getLong("supBudget");
                    if (c.getBoolean("hasMgr")) {
                        String buyTxt = "Auto-Buy: " + (sup > 0 ? shortMoney(sup) + "/d" : "Off");
                        g.drawString(font, buyTxt, ox, ty + 1, sup > 0 ? CYAN : DIM, false);
                        ox += font.width(buyTxt) + 8;
                    }
                    String flow = c.getString("flowLink");
                    if (!flow.isEmpty() && ox + 24 < x + w - 16) {
                        pill(g, ox, ty, cut(flow, x + w - 22 - ox), CYAN, CYAN_BG);
                    }
                    ty += 12;
                }
                String s = sub(e);
                if (!s.isEmpty()) {
                    g.drawString(font, cut(s, x + w - inX - 16), inX, ty, DIM, false);
                    ty += 10;
                }
                String workSum = !e.isPlace() ? c.getString("workSum") : "";
                boolean showWork = !workSum.isEmpty() && light != 0;
                text(g, two(showWork ? workSum : c.getString("line"), x + w - inX - 16), inX, ty, x + w - inX - 16,
                        showWork ? CYAN : light == GREY_LIGHT ? DIM : LIGHT[light]);
                g.drawString(font, ">", x + w - 10, cy + rh / 2 - 4, over ? GOLD : DIM, false);

                int hy = Math.max(y, cy), hh = Math.min(y + h, cy + rh) - hy;
                if (hh > 0) {
                    boolean isPlace = e.isPlace();
                    String key = c.getString("key"), to = c.getString("account");
                    hits.add(new Hit(left, hy, x + w - left, hh, () -> {
                        if (isPlace) goPlace(key, to.isEmpty() ? "p:" + minecraft.player.getUUID() : to, "JOBS"); else go(to, "FACILITIES");
                    }));
                }
            }
            cy += heights[i];
        }
        g.disableScissor();
        scroll.bar(g, x + w + 3, y, h);
    }

    private String two(String s, int w) {
        if (wrap(s, w).size() <= 2) return s;
        int n = s.length();
        while (n > 0 && wrap(s.substring(0, n) + "...", w).size() > 2) n = Math.max(0, s.lastIndexOf(' ', n - 1));
        return s.substring(0, n) + "...";
    }

    private static String sub(Entry e) {
        CompoundTag c = e.tag();
        if (!e.isPlace()) return c.getString("tag");
        if (c.getBoolean("auto") || c.getString("name").startsWith(c.getString("kind") + " at ")) return c.getString("owner");
        return c.getString("kind") + (c.getString("where").isEmpty() ? "" : " at " + c.getString("where")) + "  -  " + c.getString("owner");
    }

    private static boolean isAuto(Row r) { return !r.actions().isEmpty() && r.actions().get(0).id().equals("auto"); }
    private record Item(String heading, Row row) {}

    private List<Item> content(String query) {
        String ql = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Item> autos = new ArrayList<>();
        Map<String, List<Row>> groups = new LinkedHashMap<>();
        for (Tag t : data.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Row r = Row.fromTag(c);
            String line = c.getString("line");
            if (!ql.isEmpty() && !r.title().toLowerCase(Locale.ROOT).contains(ql)
                    && !r.detail().toLowerCase(Locale.ROOT).contains(ql)
                    && !line.toLowerCase(Locale.ROOT).contains(ql)) continue;
            if (isAuto(r) && place.isEmpty()) autos.add(new Item("", r));
            else groups.computeIfAbsent(line, k -> new ArrayList<>()).add(r);
        }
        groups.forEach((label, rows) -> {
            autos.add(new Item(label, null));
            for (Row r : rows) autos.add(new Item("", r));
        });
        return autos;
    }

    private boolean canPageFilter() {
        boolean list = account.isEmpty() && place.isEmpty();
        boolean cards = !list && place.isEmpty() && page.equals("FACILITIES");
        return !list && !cards && loaded && !picking && ask == null && typeRow == null
                && data.getList("rows", Tag.TAG_COMPOUND).size() >= 10;
    }

    private String placeEmpty() {
        return switch (page) {
            case "STAFF" -> "Facility staff appear here. Buy machines first (Machines tab), then hire a crew here.";
            case "MAKE" -> "Choose what this facility produces and sells once machines are installed (Machines tab).";
            case "NEEDS" -> "Stored inventory and missing supplies appear here. See Overview for status.";
            default -> "Work, earnings, and deliveries for this facility appear here.";
        };
    }

    private void companyPage(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int rawCount = data.getList("rows", Tag.TAG_COMPOUND).size();
        if (rawCount >= 10) {
            g.fill(x, y, x + w, y + 15, CARD);
            g.renderOutline(x, y, w, 15, pageFilter.isEmpty() ? EDGE : CYAN);
            String hint = pageFilter.isEmpty() ? "Type to filter (" + rawCount + " items)..." : "Filter: " + pageFilter + "_";
            g.drawString(font, cut(hint, w - (pageFilter.isEmpty() ? 10 : 48)), x + 5, y + 4, pageFilter.isEmpty() ? DIM : TXT, false);
            if (!pageFilter.isEmpty()) {
                btn(g, x + w - 40, y + 1, 39, 13, "Clear", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> { pageFilter = ""; scroll.off = 0; });
            }
            y += 18;
            h -= 18;
        }
        List<Item> all = content(rawCount >= 10 ? pageFilter : "");
        if (all.isEmpty()) {
            if (!pageFilter.isEmpty() && rawCount >= 10) {
                text(g, "No matches for \"" + pageFilter + "\". Press Esc to clear.", x + 6, y + 8, w - 12, DIM);
                return;
            }
            int at = 0;
            for (int i = 0; i < PAGES.length; i++) if (PAGES[i][0].equals(page)) at = i;
            text(g, page.equals("ADD") ? "Nothing available to add right now. Press Back." : place.isEmpty() ? EMPTY[at] : placeEmpty(), x + 6, y + 8, w - 12, DIM);
            return;
        }
        int[] heights = new int[all.size()];
        int total = 0, more = data.getInt("more");
        for (int i = 0; i < all.size(); i++)
            total += heights[i] = all.get(i).row() == null ? wrap(all.get(i).heading(), w - 4).size() * 10 + 7 : height(all.get(i).row(), w) + 4;
        if (more > 0) total += 14;
        int cy = y - scroll.set(total, h);
        clip(g, x, y, x + w + 8, y + h);
        for (int i = 0; i < all.size(); i++) {
            if (cy + heights[i] > y && cy < y + h) {
                Item it = all.get(i);
                if (it.row() == null) {
                    g.fill(x, cy + heights[i] - 3, x + w, cy + heights[i] - 2, EDGE);
                    text(g, it.heading().toUpperCase(Locale.ROOT), x + 2, cy + 4, w - 4, GOLD);
                } else {
                    card(g, it.row(), x, cy, w, heights[i] - 4, mx, my, y, y + h);
                }
            }
            cy += heights[i];
        }
        if (more > 0) g.drawString(font, more + " more lines are not shown.", x + 6, cy + 3, DIM, false);
        g.disableScissor();
        scroll.bar(g, x + w + 3, y, h);
    }

    private String warning(Row r) { return r.title().contains(r.alert()) || r.detail().contains(r.alert()) ? "" : r.alert(); }

    private record Badge(String title, String label, int fg, int bg) {}

    private static final String[][] STATUS_TAGS = {
            {"[MAKING]", "MAKING"},
            {"[STUCK]", "STUCK"},
            {"[READY TO SHIP]", "READY TO SHIP"},
            {"[PAUSED]", "PAUSED"},
            {"[IN TRANSIT]", "IN TRANSIT"},
            {"[ON]", "ON"}
    };

    private static Badge splitBadge(String title) {
        for (String[] pair : STATUS_TAGS) {
            if (title.endsWith(pair[0])) {
                String clean = title.substring(0, title.length() - pair[0].length()).trim();
                int fg, bg;
                switch (pair[1]) {
                    case "MAKING", "ON" -> { fg = GREEN; bg = GREEN_BG; }
                    case "STUCK" -> { fg = RED; bg = RED_BG; }
                    case "READY TO SHIP", "IN TRANSIT" -> { fg = CYAN; bg = CYAN_BG; }
                    default -> { fg = AMBER; bg = AMBER_BG; }
                }
                return new Badge(clean, pair[1], fg, bg);
            }
        }
        return null;
    }

    private int height(Row r, int w) {
        int iw = w - 14;
        Badge badge = splitBadge(r.title());
        int titleW = badge == null ? iw : Math.max(40, iw - (font.width(badge.label()) + 14));
        int h = 7 + wrap(badge == null ? r.title() : badge.title(), titleW).size() * 10 + (r.detail().isEmpty() ? 0 : wrap(r.detail(), iw).size() * 10);
        if (!warning(r).isEmpty()) h += wrap(warning(r), iw).size() * 10;
        if (!r.actions().isEmpty()) {
            int lines = 1, used = 0;
            for (Action a : r.actions()) {
                int bw = buttonWidth(a, iw);
                if (used > 0 && used + bw > iw) { lines++; used = 0; }
                used += bw + 4;
            }
            h += lines * 17 + 3;
        }
        return h + 2;
    }

    private int buttonWidth(Action a, int max) { return Math.min(max, Math.max(48, font.width(a.label()) + 14)); }

    private static int[] buttonPalette(Row r, Action a) {
        String id = a.id(), label = a.label().toLowerCase(Locale.ROOT);
        if (id.equals("client:why")) return new int[]{GREY_BG, GREY_BG, GREY, DIM};
        if (id.equals("chain") || id.equals("client:page") || id.equals("client:staff") || id.equals("client:app")
                || id.equals("client:place") || id.equals("client:mine") || id.equals("client:site")
                || id.equals("client:equip") || id.equals("showme"))
            return new int[]{CYAN_BTN, CYAN_BTN_HI, CYAN, TXT};
        if (id.equals("floor:fire") || id.equals("floor:cancel") || id.equals("fire") || id.equals("cancel")
                || id.equals("giveup") || id.equals("drop") || id.equals("desk:stop") || id.equals("refund")
                || id.equals("desk:cancel") || id.equals("operator_fire"))
            return new int[]{RED_BTN, RED_BTN_HI, RED, TXT};
        if (id.equals("auto")) {
            boolean off = r.title().toLowerCase(Locale.ROOT).contains(": off");
            return off ? new int[]{GREY_BG, BTN_HI, GREY, DIM} : new int[]{GREEN_BTN, GREEN_BTN_HI, GREEN, TXT};
        }
        if (id.equals("desk:resume") || id.equals("floor:resume") || id.equals("resume") || id.equals("desk:parts")
                || id.equals("buy") || id.equals("desk:ore") || id.equals("desk:crate") || id.equals("desk:sellall")
                || id.equals("desk:sellticked") || id.equals("desk:tickall") || id.equals("desk:ship") || id.equals("ship")
                || id.equals("desk:keep") || id.equals("floor:make") || id.equals("sup_ok") || id.equals("operator")
                || id.equals("operator_all") || id.equals("site_hire") || id.equals("floor:hire") || id.equals("floor:all")
                || id.equals("accept") || id.equals("sign") || id.equals("build") || id.equals("launch")
                || id.equals("welder") || id.equals("tradehire")
                || label.startsWith("accept") || label.startsWith("buy") || label.startsWith("hire") || label.startsWith("start"))
            return new int[]{GREEN_BTN, GREEN_BTN_HI, GREEN, TXT};
        if (id.equals("desk:orderpause") || id.equals("floor:pause") || id.equals("pause") || id.equals("desk:who")
                || id.equals("staff") || id.equals("robots") || id.equals("myself"))
            return new int[]{AMBER_BTN, AMBER_BTN_HI, AMBER, TXT};
        return new int[]{BTN, BTN_HI, EDGE, TXT};
    }

    private void card(GuiGraphics g, Row r, int x, int y, int w, int h, int mx, int my, int top, int bottom) {
        boolean idle = !r.detail().contains(" quick sale")
                && r.actions().stream().anyMatch(a -> a.id().equals("staff") || a.id().equals("robots") || a.id().equals("myself"));
        boolean hasAlert = !r.alert().isEmpty();
        g.fill(x, y, x + w, y + h, hasAlert ? 0xFF23191D : PANEL);
        g.fill(x, y, x + 3, y + h, hasAlert ? RED : r.going() ? GREEN : idle ? AMBER : EDGE);
        int in = x + 8, iw = w - 14, cy = y + 4;
        Badge badge = splitBadge(r.title());
        if (badge != null) {
            int pw = font.width(badge.label()) + 8;
            pill(g, in + iw - pw, cy - 1, badge.label(), badge.fg(), badge.bg());
            cy = text(g, badge.title(), in, cy, Math.max(40, iw - pw - 6), hasAlert ? RED : TXT);
        } else {
            cy = text(g, r.title(), in, cy, iw, hasAlert ? RED : TXT);
        }
        if (!r.detail().isEmpty()) cy = text(g, r.detail(), in, cy, iw, DIM);
        if (!warning(r).isEmpty()) cy = text(g, warning(r), in, cy, iw, RED);
        cy += 3;
        int bx = in;
        for (Action a : r.actions()) {
            int bw = buttonWidth(a, iw);
            if (bx > in && bx + bw > in + iw) { bx = in; cy += 17; }
            int[] pal = buttonPalette(r, a);
            btn(g, bx, cy, bw, 15, a.label(), pal[0], pal[1], pal[2], pal[3], mx, my, top, bottom, ask == null ? () -> press(r, a) : null);
            bx += bw + 4;
        }
    }

    private void confirm(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 276, bx = x + (W - bw) / 2;
        String q = ask.args().contains("ask") ? ask.args().getString("ask")
                : ask.label() + ": " + askRow.title().trim() + "?"
                + (ask.id().equals("hire") && net.indcomplex.core.Lanes.on("menus") ? " " + askRow.detail() + (askRow.detail().endsWith(".") ? "" : ".") : "");
        List<FormattedCharSequence> lines = wrap(q, bw - 20);
        int bh = 48 + lines.size() * 11, by = y + (H - bh) / 2;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        int cy = by + 10;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 11; }
        cy += 10;
        Row row = askRow;
        Action a = ask;
        boolean danger = a.id().equals("fire") || a.id().equals("cancel") || a.id().equals("giveup") || a.id().equals("drop")
                || a.id().equals("desk:cancel") || a.id().equals("floor:cancel") || a.id().equals("floor:fire")
                || a.id().equals("operator_fire") || a.id().equals("refund");
        btn(g, bx + 32, cy, 94, 15, "Confirm", danger ? RED_BTN : GREEN_BTN, danger ? RED_BTN_HI : GREEN_BTN_HI, danger ? RED : GREEN, TXT, mx, my, 0, height, () -> { ask = null; act(row, a); });
        btn(g, bx + bw - 126, cy, 94, 15, "Cancel", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> ask = null);
        g.pose().popPose();
    }

    private List<String[]> items() {
        if (items.isEmpty()) {
            Map<String, String> m = new LinkedHashMap<>();
            for (Job j : Jobs.all()) {
                String id = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
                if (!m.containsKey(id) && ComputerServer.orderable(id))
                    m.put(id, BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString());
            }
            m.forEach((id, name) -> items.add(new String[]{id, name}));
            items.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
        }
        return items;
    }

    private void picker(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.drawString(font, filter.isEmpty() ? "New robot order: pick a part, type to search." : "Search: " + filter + "_", x + 2, y + 2, TXT, false);
        List<String[]> shown = items().stream().filter(i -> i[1].toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))).toList();
        int lt = y + 14, rows = Math.max(1, (h - 32) / 13), off = scroll.set(shown.size(), rows);
        scroll.bar(g, x + w + 3, lt, rows * 13);
        for (int i = 0; i < rows && off + i < shown.size(); i++) {
            String[] it = shown.get(off + i);
            int ry = lt + i * 13;
            boolean on = it[0].equals(pick), over = mx >= x && mx < x + w && my >= ry && my < ry + 13;
            g.fill(x, ry, x + w, ry + 12, on ? CYAN_BG : over ? PANEL_HI : PANEL);
            if (on) g.fill(x, ry, x + 2, ry + 12, CYAN);
            g.drawString(font, cut(it[1], w - 10), x + 5, ry + 2, TXT, false);
            hits.add(new Hit(x, ry, w, 13, () -> pick = it[0]));
        }
        int by = y + h - 16, bx = x;
        for (int step : new int[]{-10, -1}) { btn(g, bx, by, 26, 15, String.valueOf(step), BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> qty = Math.max(1, qty + step)); bx += 29; }
        g.drawString(font, qty + "x", bx + 4, by + 4, TXT, false);
        bx += 34;
        for (int step : new int[]{1, 10}) { btn(g, bx, by, 26, 15, "+" + step, BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> qty = Math.min(ComputerServer.MAX_QTY, qty + step)); bx += 29; }
        bx += 8;
        if (!pick.isEmpty()) {
            btn(g, bx, by, 62, 15, "Order", GREEN_BTN, GREEN_BTN_HI, GREEN, TXT, mx, my, 0, height, () -> {
                CompoundTag t = new CompoundTag();
                t.putString("item", pick);
                t.putInt("qty", qty);
                picking = false;
                send("order", t);
            });
            bx += 66;
        }
        btn(g, bx, by, 58, 15, "Cancel", BTN, BTN_HI, EDGE, TXT, mx, my, 0, height, () -> { picking = false; scroll.off = 0; });
    }

    // ------------------------------------------------------------------ input
    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            h.run().run();
            return true;
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (ask == null && typeRow == null) scroll.wheel(dy, picking ? 3 : 24);
        return true;
    }

    @Override public boolean charTyped(char c, int mods) {
        if (typeRow != null) { if (typeDo.equals("rename") ? c >= ' ' && typed.length() < 28 : c >= '0' && c <= '9' && typed.length() < 9) typed += c; return true; }
        if (ask != null) return false;
        if (picking) {
            if (filter.length() >= 24) return false;
            filter += c;
            scroll.off = 0;
            return true;
        }
        if (canPageFilter() && c >= ' ' && pageFilter.length() < 28) {
            pageFilter += c;
            scroll.off = 0;
            return true;
        }
        return false;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (typeRow != null) {
            if (key == 256) { typeRow = null; typeArgs = new CompoundTag(); }
            else if (key == 257 || key == 335) setAmount();
            else if (key == 259 && !typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
            return true;
        }
        if (picking && key == 259) { if (!filter.isEmpty()) filter = filter.substring(0, filter.length() - 1); return true; }
        if (key == 256 && picking) { picking = false; scroll.off = 0; return true; }
        if (key == 256 && ask != null) { ask = null; return true; }
        if (ask == null && key == 259 && !pageFilter.isEmpty()) { pageFilter = pageFilter.substring(0, pageFilter.length() - 1); scroll.off = 0; return true; }
        if (ask == null && key == 256 && !pageFilter.isEmpty()) { pageFilter = ""; scroll.off = 0; return true; }
        if (key == 256 && (!account.isEmpty() || !place.isEmpty())) { back(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
