/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.shop;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.economy.Money;
import net.indcomplex.shop.ShopNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Tablet app "Shop floor": your machines (remote jobs), your crew (workers + robots), hiring, and the Automate checklist. */
public class ShopScreen extends Screen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, CYAN = 0xFF22D3EE,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, GO = 0xFF1E7B4C, GO_HI = 0xFF27A064, PANEL = 0xFF111A28, ROW = 0xFF182436, ROW_SEL = 0xFF24406A;
    public enum Tab { MACHINES, CREW, HIRE }
    private record Zone(int x, int y, int w, int h, Runnable r, String label) {}
    private Zone mk(int x, int y, int w, int h, Runnable r) { return new Zone(x, y, w, h, r, ""); }

    /** True when opened from the Tablet home (Esc goes back there). */
    public static boolean fromTablet;
    private final List<Zone> zones = new ArrayList<>();
    private Tab tab;
    private CompoundTag st = new CompoundTag();
    private CompoundTag auto;               // Automate checklist (when not null we show it)
    private int autoX, autoY, autoZ;
    private String sel = "", crewSite = "";
    private int jobIdx, cycles = 10, scrollM, scrollC, scrollH, tick;
    private final net.indcomplex.client.news.Scroll bar = new net.indcomplex.client.news.Scroll();
    private String lastMsg = "";
    private long lastMsgAt;
    private int px, py, pw, ph;

    public ShopScreen(Tab tab) { super(Component.literal("Shop floor")); this.tab = tab; }

    public static void open(Tab tab, boolean tablet) {
        fromTablet = tablet;
        Minecraft.getInstance().setScreen(new ShopScreen(tab));
    }

    /** From the machine screen: the Automate checklist for the machine at x,y,z. */
    public static void openAutomate(int x, int y, int z) {
        fromTablet = false;
        ShopScreen s = new ShopScreen(Tab.MACHINES);
        s.autoX = x; s.autoY = y; s.autoZ = z; s.auto = new CompoundTag();
        Minecraft.getInstance().setScreen(s);
    }

    @Override protected void init() {
        if (auto != null) sendAuto("autoinfo", ""); else send("refresh", new CompoundTag());
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public void tick() { if (++tick % 40 == 0) { if (auto != null) sendAuto("autoinfo", ""); else send("refresh", new CompoundTag()); } }

    @Override public void onClose() {
        if (fromTablet && auto == null) TabletApps.home(); else super.onClose();
    }

    // ------------------------------------------------------------------ net
    private void send(String action, CompoundTag d) {
        d.putString("sel", sel);
        PacketDistributor.sendToServer(new ShopNet.Req(action, d));
    }
    private void sendAuto(String action, String what) {
        CompoundTag d = new CompoundTag();
        d.putInt("x", autoX); d.putInt("y", autoY); d.putInt("z", autoZ); d.putString("view", "auto"); d.putString("what", what);
        PacketDistributor.sendToServer(new ShopNet.Req(action, d));
    }
    private CompoundTag machineMsg(CompoundTag m) { CompoundTag d = new CompoundTag(); d.putString("key", m.getString("key")); return d; }

    public void apply(String kind, CompoundTag t) {
        if (kind.equals("auto")) { auto = t; if (!t.getString("msg").isEmpty()) say(t.getString("msg")); return; }
        st = t;
        if (!t.getString("msg").isEmpty()) say(t.getString("msg"));
        if (sel.isEmpty() || machine(sel) == null) { List<CompoundTag> ms = machines(); sel = ms.isEmpty() ? "" : ms.get(0).getString("key"); }
    }
    private void say(String s) { lastMsg = s; lastMsgAt = System.currentTimeMillis(); }

    private List<CompoundTag> machines() { List<CompoundTag> l = new ArrayList<>(); for (Tag t : st.getList("machines", Tag.TAG_COMPOUND)) l.add((CompoundTag) t); return l; }
    private CompoundTag machine(String key) { for (CompoundTag m : machines()) if (m.getString("key").equals(key)) return m; return null; }
    private List<CompoundTag> crew() { List<CompoundTag> l = new ArrayList<>(); for (Tag t : st.getList("crew", Tag.TAG_COMPOUND)) l.add((CompoundTag) t); return l; }

    // ------------------------------------------------------------------ drawing helpers
    private void btn(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, boolean go, Runnable r) {
        boolean hov = on && mx >= x && mx < x + w && my >= y && my < y + h;
        int c = !on ? 0xFF1C2433 : go ? (hov ? GO_HI : GO) : (hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + h, c);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2 + 1, on ? 0xFFFFFFFF : 0xFF5A6678, false);
        if (on) zones.add(new Zone(x, y, w, h, r, label));
        else if (mx >= x && mx < x + w && my >= y && my < y + h) greyWhy = why(label);
    }
    private String greyWhy = "";
    private static String why(String label) {
        if (label.equals("-")) return "Already at 1.";
        if (label.equals("+")) return "500 runs is the most.";
        if (label.equals("Add to queue")) return "The queue is full (5 jobs).";
        if (label.equals("Stop")) return "Nothing is running or queued.";
        if (label.equals("Clear queue")) return "The queue is empty.";
        if (label.equals("Resume queue")) return "The machine is not paused.";
        if (label.equals("Auto-assign") || label.startsWith("Auto:")) return "This robot cannot work a machine by itself.";
        if (label.equals("+/- machine") || label.startsWith("Pick a machine") || label.startsWith("Hire  $")) return "Pick a machine on the MACHINES tab first.";
        return "Not enough money.";
    }
    private void txt(GuiGraphics g, String s, int x, int y, int col, int maxW) {
        if (font.width(s) > maxW) s = font.plainSubstrByWidth(s, maxW - font.width("...")) + "...";
        g.drawString(font, s, x, y, col, false);
    }
    private void bar(GuiGraphics g, int x, int y, int w, int h, float f, int col) {
        g.fill(x, y, x + w, y + h, 0xFF05080D);
        g.fill(x + 1, y + 1, x + 1 + Math.round((w - 2) * Math.max(0, Math.min(1, f))), y + h - 1, col);
    }
    private static String time(int s) { return s >= 60 ? (s / 60) + " min " + (s % 60) + " s" : s + " s"; }

    // ------------------------------------------------------------------ render
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        greyWhy = "";
        pw = Math.min(width - 14, 430); ph = Math.min(height - 14, 262);
        px = (width - pw) / 2; py = (height - ph) / 2;
        g.fill(px - 5, py - 5, px + pw + 5, py + ph + 5, 0xFF2B3446);
        g.fill(px - 3, py - 3, px + pw + 3, py + ph + 3, 0xFF080A0E);
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(px, py, px + pw, py + 15, 0xFF0C1016);
        g.drawString(font, "Shop floor", px + 6, py + 4, 0xFFFFFFFF, false);
        String cash = st.contains("cash") ? Money.fmt(st.getLong("cash")) : "";
        g.drawString(font, cash, px + pw - 52 - font.width(cash), py + 4, GREEN, false);
        btn(g, mx, my, px + pw - 48, py + 2, 44, 11, fromTablet && auto == null ? "Home" : "Close", true, false, this::onClose);
        if (auto != null) { drawAuto(g, mx, my); drawFooter(g); super.render(g, mx, my, pt); drawWhy(g, mx, my); return; }
        String[] names = {"MACHINES", "CREW", "HIRE"};
        for (int i = 0; i < 3; i++) {
            int x = px + 6 + i * 74; boolean on = tab.ordinal() == i; final int ti = i;
            g.fill(x, py + 18, x + 70, py + 31, on ? 0xFF2456B8 : 0xFF1B2638);
            g.drawString(font, names[i], x + (70 - font.width(names[i])) / 2, py + 21, on ? 0xFFFFFFFF : DIM, false);
            zones.add(mk(x, py + 18, 70, 13, () -> tab = Tab.values()[ti]));
        }
        switch (tab) {
            case MACHINES -> drawMachines(g, mx, my);
            case CREW -> drawCrew(g, mx, my);
            case HIRE -> drawHire(g, mx, my);
        }
        drawFooter(g);
        super.render(g, mx, my, pt);
        drawWhy(g, mx, my);
    }

    private void drawWhy(GuiGraphics g, int mx, int my) {
        if (!greyWhy.isEmpty() && net.indcomplex.core.Lanes.on("menus")) g.renderTooltip(font, Component.literal(greyWhy), mx, my);
    }
    private void drawFooter(GuiGraphics g) {
        boolean fresh = System.currentTimeMillis() - lastMsgAt < 12000;
        String fm = fresh ? lastMsg : "Esc: " + (fromTablet && auto == null ? "back to the Tablet" : "close");
        var fl = font.split(Component.literal(fm), pw - 12);
        int fh = Math.max(22, fl.size() * 10 + 4), fy = py + ph - fh;
        g.fill(px, fy, px + pw, py + ph, 0xFF0C1016);
        for (int i = 0; i < fl.size(); i++) g.drawString(font, fl.get(i), px + 6, fy + 3 + i * 10, fresh ? AMBER : DIM, false);
        if (fh > 22) zones.add(mk(px, fy, pw, fh, () -> lastMsgAt = 0));
    }

    // ---- machines
    private void drawMachines(GuiGraphics g, int mx, int my) {
        List<CompoundTag> ms = machines();
        int top = py + 34, bot = py + ph - 24, lw = 168;
        g.fill(px + 4, top, px + 4 + lw, bot, PANEL);
        if (ms.isEmpty()) {
            txt(g, "No machines yet.", px + 10, top + 6, TEXT, lw - 10);
            String[] help = st.getBoolean("prop")
                    ? new String[]{"Place a machine on your land", "and open it once. It shows up", "here with its job and progress."}
                    : new String[]{"1. Buy land at the Realty office", "2. Buy + place a machine on it", "3. Open it once to list it here", "(or place it anywhere and stay", "near it the first time)."};
            for (int i = 0; i < help.length; i++) txt(g, help[i], px + 10, top + 20 + i * 10, DIM, lw - 10);
        }
        int rows = (bot - top) / 28;
        bar.off = scrollM; scrollM = bar.set(ms.size(), rows); bar.bar(g, px + lw + 4, top, bot - top);
        for (int i = 0; i < rows && i + scrollM < ms.size(); i++) {
            CompoundTag m = ms.get(i + scrollM);
            int y = top + 1 + i * 28; boolean on = m.getString("key").equals(sel);
            g.fill(px + 5, y, px + 3 + lw, y + 26, on ? ROW_SEL : ROW);
            g.fill(px + 5, y, px + 8, y + 26, stateColor(m));
            txt(g, m.getString("type"), px + 12, y + 2, TEXT, lw - 16);
            String job = m.getString("job").isEmpty() ? "no part chosen" : m.getString("job");
            txt(g, job + (m.getBoolean("proc") ? "  " + (int) (m.getFloat("frac") * 100) + "%" : ""), px + 12, y + 12, DIM, lw - 16);
            bar(g, px + 12, y + 22, lw - 18, 3, m.getFloat("frac"), CYAN);
            final String k = m.getString("key");
            zones.add(mk(px + 5, y, lw - 2, 26, () -> { sel = k; jobIdx = 0; send("refresh", new CompoundTag()); }));
        }
        // detail
        int dx = px + 8 + lw, dw = pw - lw - 12;
        CompoundTag m = machine(sel);
        if (m == null) { txt(g, "Pick a machine on the left.", dx + 4, top + 6, DIM, dw); return; }
        txt(g, m.getString("type"), dx + 2, top + 1, 0xFFFFFFFF, dw);
        txt(g, "at " + m.getInt("x") + " " + m.getInt("y") + " " + m.getInt("z") + (m.getBoolean("loaded") ? "" : "  (not loaded: last seen " + time(m.getInt("ago")) + " ago)"), dx + 2, top + 11, DIM, dw);
        String problem = m.getString("problem");
        int y = top + 24;
        txt(g, "Job: " + (m.getString("job").isEmpty() ? "none" : m.getString("job")), dx + 2, y, TEXT, dw);
        y += 10;
        bar(g, dx + 2, y, dw - 4, 7, m.getFloat("frac"), problem.isEmpty() ? CYAN : RED);
        y += 10;
        String line = (m.getBoolean("run") ? (m.getBoolean("proc") ? "Running" : "Starting") : "Stopped") + (m.getBoolean("proc") ? ", " + time(m.getInt("left")) + " left" : "")
                + "   Parts made: " + m.getInt("parts") + (m.getInt("grade") >= 0 ? "   Grade " + "ABC".charAt(Math.min(2, m.getInt("grade"))) : "");
        txt(g, line, dx + 2, y, GREEN, dw - 4); y += 10;
        if (!problem.isEmpty()) { var pl = font.split(Component.literal(problem), dw - 4); for (int pi = 0; pi < Math.min(2, pl.size()); pi++) { g.drawString(font, pl.get(pi), dx + 2, y, RED, false); y += 10; } }
        if (m.getInt("cycles") > 0) { txt(g, m.getInt("cycles") + " cycles left in this run", dx + 2, y, DIM, dw - 4); y += 10; }
        y += 3;
        boolean remote = m.getBoolean("auto");
        if (!remote) {
            txt(g, "Needs an operator on site.", dx + 2, y, AMBER, dw - 4); y += 10;
            txt(g, "Press Automate to add what is missing,", dx + 2, y, DIM, dw - 4); y += 10;
            txt(g, "then you can run it from here.", dx + 2, y, DIM, dw - 4); y += 14;
        } else {
            ListTag jobs = m.getList("jobs", Tag.TAG_COMPOUND);
            if (jobs.isEmpty()) { txt(g, "Loading parts...", dx + 2, y, DIM, dw); }
            else {
                jobIdx = Math.floorMod(jobIdx, jobs.size());
                CompoundTag jt = jobs.getCompound(jobIdx);
                btn(g, mx, my, dx + 2, y, 14, 12, "<", true, false, () -> jobIdx--);
                g.fill(dx + 18, y, dx + dw - 18, y + 12, 0xFF05080D);
                txt(g, jt.getString("name"), dx + 21, y + 2, 0xFFFFFFFF, dw - 44);
                btn(g, mx, my, dx + dw - 16, y, 14, 12, ">", true, false, () -> jobIdx++);
                y += 15;
                String jid = jt.getString("id");
                btn(g, mx, my, dx + 2, y, 14, 12, "-", cycles > 1, false, () -> cycles = Math.max(1, cycles - (cycles > 10 ? 10 : 1)));
                g.fill(dx + 18, y, dx + 70, y + 12, 0xFF05080D);
                txt(g, "x" + cycles + " parts", dx + 21, y + 2, TEXT, 46);
                btn(g, mx, my, dx + 72, y, 14, 12, "+", cycles < 500, false, () -> cycles += (cycles >= 10 ? 10 : 1));
                btn(g, mx, my, dx + 92, y, 60, 12, "Run now", true, true, () -> doRun("run", m, jid));
                btn(g, mx, my, dx + 154, y, Math.max(40, dw - 156), 12, "Add to queue", m.getList("queue", Tag.TAG_STRING).size() < 5, false, () -> doRun("queue", m, jid));
                y += 16;
            }
            btn(g, mx, my, dx + 2, y, 54, 12, "Stop", m.getBoolean("run") || !m.getList("queue", Tag.TAG_STRING).isEmpty(), false, () -> send("stop", machineMsg(m)));
            btn(g, mx, my, dx + 58, y, 70, 12, "Clear queue", !m.getList("queue", Tag.TAG_STRING).isEmpty(), false, () -> send("qclear", machineMsg(m)));
            btn(g, mx, my, dx + 130, y, Math.max(40, dw - 132), 12, "Resume queue", m.getBoolean("paused"), false, () -> send("resume", machineMsg(m)));
            y += 16;
            ListTag q = m.getList("queue", Tag.TAG_STRING);
            txt(g, "Queue " + q.size() + "/5" + (q.isEmpty() ? ": empty" : ""), dx + 2, y, DIM, dw - 4); y += 10;
            for (int i = 0; i < q.size() && y < bot - 12; i++) { txt(g, (i + 1) + ". " + q.getString(i), dx + 6, y, TEXT, dw - 10); y += 9; }
        }
        btn(g, mx, my, dx + 2, bot - 14, 120, 12, "Automate this machine", true, false, () -> { autoX = m.getInt("x"); autoY = m.getInt("y"); autoZ = m.getInt("z"); auto = new CompoundTag(); sendAuto("autoinfo", ""); });
        btn(g, mx, my, dx + 126, bot - 14, 50, 12, "Hire", true, false, () -> tab = Tab.HIRE);
    }
    private void doRun(String action, CompoundTag m, String jid) {
        CompoundTag d = machineMsg(m); d.putString("job", jid); d.putInt("cycles", cycles);
        send(action, d);
    }
    private int stateColor(CompoundTag m) {
        if (!m.getString("problem").isEmpty()) return RED;
        if (m.getBoolean("run") && m.getBoolean("proc")) return GREEN;
        if (!m.getBoolean("loaded")) return 0xFF5A6678;
        return AMBER;
    }

    // ---- crew
    private void drawCrew(GuiGraphics g, int mx, int my) {
        List<CompoundTag> allCrew = crew();
        int top = py + 34, bot = py + ph - 24, x = px + 4, w = pw - 8;
        g.fill(x, top, x + w, bot, PANEL);
        if (allCrew.isEmpty()) {
            txt(g, "No workers or robots yet.", x + 8, top + 6, TEXT, w);
            txt(g, "HIRE tab: machinists, loaders, haulers, salespeople, guards.", x + 8, top + 18, DIM, w - 12);
            txt(g, "Robots: buy at Skyfield Robotics, place one, open it with the Task Tablet.", x + 8, top + 28, DIM, w - 12);
            return;
        }
        // Facility filter bar so players can separate staff & robots by which facility they belong to
        java.util.LinkedHashMap<String, Integer> siteCounts = new java.util.LinkedHashMap<>();
        for (CompoundTag c : allCrew) {
            String s = c.getString("site");
            if (!s.isEmpty()) siteCounts.merge(s, 1, Integer::sum);
        }
        if (!crewSite.isEmpty() && !siteCounts.containsKey(crewSite)) crewSite = "";
        if (siteCounts.size() > 1) {
            int fx = x + 2, fy = top + 2, rowH = 12;
            String allLbl = "All (" + allCrew.size() + ")";
            int allW = Math.min(w - 8, font.width(allLbl) + 8);
            btn(g, mx, my, fx, fy, allW, 11, allLbl, true, crewSite.isEmpty(), () -> { crewSite = ""; scrollC = 0; });
            fx += allW + 3;
            for (var e : siteCounts.entrySet()) {
                String sName = e.getKey();
                String shortName = sName.length() > 16 ? sName.substring(0, 15) + "." : sName;
                String lbl = shortName + " (" + e.getValue() + ")";
                int pwBtn = Math.min(w - 8, font.width(lbl) + 8);
                if (fx + pwBtn > x + w - 4) { fx = x + 2; fy += rowH; }
                btn(g, mx, my, fx, fy, pwBtn, 11, lbl, true, sName.equals(crewSite), () -> { crewSite = sName; scrollC = 0; });
                fx += pwBtn + 3;
            }
            top = fy + 14;
        }
        List<CompoundTag> cs = crewSite.isEmpty() ? allCrew : allCrew.stream().filter(c -> crewSite.equals(c.getString("site"))).toList();
        List<List<net.minecraft.util.FormattedCharSequence>> names = new ArrayList<>(), stats = new ArrayList<>();
        int[] hs = new int[cs.size()], nameH = new int[cs.size()];
        for (int i = 0; i < cs.size(); i++) {
            CompoundTag c = cs.get(i);
            boolean npc = c.getString("kind").equals("npc");
            boolean cf = c.getBoolean("crewfix");
            String what = cf && c.getBoolean("canAuto") ? (c.getBoolean("auto") ? "Auto" : "Manual") : net.indcomplex.chips.FabRole.of(c.getString("role")) != null ? net.indcomplex.chips.FabRole.of(c.getString("role")).title : c.getString("role");
            String siteTag = crewSite.isEmpty() && !c.getString("site").isEmpty() ? " [" + c.getString("site") + "]" : "";
            names.add(font.split(Component.literal(c.getString("name") + "  (" + what + (npc ? ", $" + c.getInt("wage") + "/day" : ", battery " + c.getInt("bat") + "%") + ")" + siteTag), w - 194));
            stats.add(new ArrayList<>(font.split(Component.literal(c.getString("status")), w - 14)));
            if (!c.getString("order").isEmpty()) stats.get(i).addAll(0, font.split(Component.literal(c.getString("order")), w - 14));
            nameH[i] = Math.max(28, 5 + names.get(i).size() * 9);
            hs[i] = nameH[i] + stats.get(i).size() * 9 + 4;
        }
        if (allCrew.stream().anyMatch(c -> c.getBoolean("crewfix"))) {
            int bw = (w - 8) / 3;
            btn(g, mx, my, x + 2, top + 2, bw, 11, "All robots: Auto", true, true, () -> allRobots("allauto"));
            btn(g, mx, my, x + 4 + bw, top + 2, bw, 11, "All off", true, false, () -> allRobots("alloff"));
            boolean sure = System.currentTimeMillis() < clearArmed;
            btn(g, mx, my, x + 6 + 2 * bw, top + 2, bw, 11, sure ? "Press again: clear" : "Clear all robots", true, false, () -> {
                if (sure) { clearArmed = 0; allRobots("allclear"); } else clearArmed = System.currentTimeMillis() + 4000;
            });
            top += 15;
        }
        int fitEnd = 0;
        for (int i = cs.size() - 1, used = 0; i >= 0 && (used += hs[i] + 2) <= bot - top; i--) fitEnd++;
        bar.off = scrollC; scrollC = bar.set(cs.size(), Math.max(1, fitEnd)); bar.bar(g, x + w, top, bot - top);
        CompoundTag selM = machine(sel);
        for (int i = scrollC, y = top + 1; i < cs.size() && (y + hs[i] <= bot || i == scrollC); y += hs[i] + 2, i++) {
            CompoundTag c = cs.get(i);
            g.fill(x + 1, y, x + w - 1, y + hs[i], ROW);
            boolean npc = c.getString("kind").equals("npc");
            for (int li = 0; li < names.get(i).size(); li++) g.drawString(font, names.get(i).get(li), x + 6, y + 3 + li * 9, 0xFFFFFFFF, false);
            boolean farBot = c.getBoolean("farbot");
            int sc = c.getBoolean("far") ? 0xFF6B7788 : farBot && c.getInt("mode") == 0 || waits(farBot ? c.getString("last") : c.getString("status")) ? AMBER : GREEN;
            for (int li = 0; li < stats.get(i).size() && y + nameH[i] + li * 9 + 9 <= bot; li++) g.drawString(font, stats.get(i).get(li), x + 6, y + nameH[i] + li * 9, sc, false);
            int bx = x + w - 182;
            if (c.getBoolean("far")) { txt(g, "far away", bx, y + 10, 0xFF6B7788, 170); continue; }
            if (npc) {
                CompoundTag d = new CompoundTag(); d.putString("id", c.getString("id"));
                boolean m = c.getString("role").equals("machinist");
                if (c.getBoolean("guard")) { btn(g, mx, my, bx + 88, y + 3, 90, 11, "Fire", true, false, () -> send("fire", d.copy())); continue; }
                btn(g, mx, my, bx, y + 3, 84, 11, c.getBoolean("paused") ? "Resume" : "Pause", true, false, () -> send("pause", d.copy()));
                btn(g, mx, my, bx + 88, y + 3, 90, 11, "Fire", true, false, () -> send("fire", d.copy()));
                btn(g, mx, my, bx, y + 16, 178, 11, m && selM != null ? "Move to: " + selM.getString("type") : "Pick a machine (MACHINES) to move", m && selM != null, false, () -> { CompoundTag e = d.copy(); e.putString("key", sel); send("assign", e); });
            } else {
                CompoundTag d = new CompoundTag(); d.putString("id", c.getString("id"));   // robotsany: "u:uuid" = not loaded
                if (!c.getString("id").startsWith("u:")) d.putInt("id", Integer.parseInt(c.getString("id")));
                boolean cf = c.getBoolean("crewfix"), auto = c.getBoolean("auto");
                btn(g, mx, my, bx, y + 3, 70, 11, !cf ? "Auto-assign" : auto ? "Auto: ON" : "Auto: off", !cf || c.getBoolean("canAuto"), !cf || auto, () -> robot(d, "auto"));
                btn(g, mx, my, bx + 72, y + 3, 40, 11, "Stop", true, false, () -> robot(d, "stop"));
                // robot picker: adds the machine picked on the MACHINES tab to this robot, or takes it away
                btn(g, mx, my, bx + 114, y + 3, 64, 11, "+/- machine", selM != null && !c.getBoolean("farbot"), false, () -> { CompoundTag e = d.copy(); e.putString("key", sel); robot(e, "link"); });
                int bw = cf ? 43 : 58, step = bw + 2;
                btn(g, mx, my, bx, y + 16, bw, 11, "Dock", true, false, () -> robot(d, "dock"));
                btn(g, mx, my, bx + step, y + 16, bw, 11, "Follow", true, false, () -> robot(d, "follow"));
                btn(g, mx, my, bx + 2 * step, y + 16, bw, 11, "Resume", true, false, () -> robot(d, c.getInt("mode") == 2 ? "tend" : "haul"));
                if (cf) btn(g, mx, my, bx + 3 * step, y + 16, bw, 11, "Clear", true, false, () -> robot(d, "clear"));
            }
        }
    }
    /** Status texts that mean the robot or worker is not getting anything done. */
    static boolean waits(String s) {
        return s.startsWith("Waiting") || s.startsWith("Needs") || s.startsWith("No ") || s.startsWith("Idle") || s.startsWith("Stopped") || s.startsWith("Can't");
    }
    private long clearArmed;
    private void allRobots(String act) { CompoundTag e = new CompoundTag(); e.putString("act", act); send("robots", e); }
    private void robot(CompoundTag d, String act) { CompoundTag e = d.copy(); e.putString("act", act); send("robot", e); }

    // ---- hire
    private static final String[][] ROLES = {
            {"machinist", "Machinist", "Runs a machine: stock in, parts out."},
            {"loader", "Loader", "Moves stock from a chest to another chest or machine."},
            {"hauler", "Hauler", "Carries full stacks over any distance to a delivery chest."},
            {"salesperson", "Salesperson", "Sells what lands in a chest at market price."},
            {"guard", "Guard", "Guards where you stand. Holds fire until provoked."},
            {"welder", "Welder", "Works one machine: weld cell, aerostructure hall, jig. +35% speed."},
            {"aircraft_tech", "Aircraft Technician", "Works one machine: engine stand, test cell, jig, airframe hall. +35% speed."},
            {"sorter", "Sorter", "Sorts your plot, stocks machines, loads shipping."}};

    private void drawHire(GuiGraphics g, int mx, int my) {
        int top = py + 34, bot = py + ph - 24, x = px + 4, w = pw - 8;
        g.fill(x, top, x + w, bot, PANEL);
        boolean prop = st.getBoolean("prop"), anyM = !machines().isEmpty();
        if (!prop && !anyM) txt(g, "You need property and a machine first (Realty office, then a machine dealer).", x + 6, top + 3, RED, w - 12);
        else txt(g, "Signing fee = 1 day's wage, then paid daily. Fire on the CREW tab.", x + 6, top + 3, DIM, w - 12);
        CompoundTag wages = st.getCompound("wages");
        CompoundTag selM = machine(sel);
        int n = wages.contains("sorter") ? ROLES.length : ROLES.length - 1;
        int stride = 34, fit = Math.max(1, (bot - top - 14) / stride);
        bar.off = scrollH; scrollH = bar.set(n, fit); bar.bar(g, x + w, top + 14, bot - top - 14);
        for (int i = scrollH; i < n && i < scrollH + fit; i++) {
            int y = top + 14 + (i - scrollH) * stride;
            String role = ROLES[i][0];
            g.fill(x + 2, y, x + w - 2, y + stride - 2, ROW);
            txt(g, ROLES[i][1] + "   $" + wages.getInt(role) + "/day", x + 8, y + 2, 0xFFFFFFFF, w - 120);
            txt(g, ROLES[i][2], x + 8, y + 12, DIM, w - 120);
            String how = role.equals("machinist") || role.equals("welder") || role.equals("aircraft_tech") ? (selM == null ? "Pick a machine on the MACHINES tab first." : "For: " + selM.getString("type") + " (selected)")
                    : role.equals("guard") ? "Stand where it should guard." : role.equals("sorter") ? "Stand on your plot. No setup." : "Then set its chests with the Task Clipboard.";
            txt(g, how, x + 8, y + 22, AMBER, w - 120);
            boolean can = !(role.equals("machinist") || role.equals("welder") || role.equals("aircraft_tech")) || selM != null;
            btn(g, mx, my, x + w - 106, y + 9, 100, 14, "Hire  $" + wages.getInt(role), can, true, () -> { CompoundTag d = new CompoundTag(); d.putString("role", role); d.putString("key", sel); send("hire", d); });
        }
    }

    // ---- automate
    private void drawAuto(GuiGraphics g, int mx, int my) {
        int top = py + 20, bot = py + ph - 24, x = px + 4, w = pw - 8;
        g.fill(x, top, x + w, bot, PANEL);
        if (!auto.contains("items")) {
            txt(g, auto.getString("error").isEmpty() ? "Loading..." : auto.getString("error"), x + 8, top + 8, auto.getString("error").isEmpty() ? DIM : RED, w - 16);
            return;
        }
        txt(g, "Automate: " + auto.getString("name"), x + 8, top + 4, 0xFFFFFFFF, w - 16);
        txt(g, "Everything with a tick is done. Buy what is missing; it is placed for you.", x + 8, top + 15, DIM, w - 16);
        ListTag items = auto.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag it = items.getCompound(i);
            int y = top + 30 + i * 26;
            g.fill(x + 4, y, x + w - 4, y + 23, ROW);
            boolean ok = it.getBoolean("ok");
            g.fill(x + 8, y + 5, x + 22, y + 18, ok ? 0xFF14532D : 0xFF5B1A1A);
            g.drawString(font, ok ? "\u2713" : "\u2717", x + 12, y + 7, ok ? GREEN : RED, false);
            { var ls = font.split(Component.literal(it.getString("label")), w - 196); for (int li = 0; li < Math.min(2, ls.size()); li++) g.drawString(font, ls.get(li), x + 28, y + (ls.size() > 1 ? 3 + li * 10 : 8), TEXT, false); }
            String act = it.getString("act");
            if (!act.isEmpty()) {
                long price = it.getLong("price");
                btn(g, mx, my, x + w - 156, y + 4, 148, 15, it.getString("btn") + "  " + Money.fmt(price), auto.getLong("cash") >= price, true, () -> sendAuto("abuy", act));
            }
        }
        boolean ready = auto.getBoolean("ready");
        int y = top + 30 + items.size() * 26 + 4;
        txt(g, ready ? "Ready. Open the Shop floor app to run jobs from anywhere." : "Not ready yet.", x + 8, y, ready ? GREEN : AMBER, w - 16);
        btn(g, mx, my, x + w - 132, bot - 16, 126, 13, "Open Shop floor", true, false, () -> { auto = null; fromTablet = false; send("refresh", new CompoundTag()); });
    }

    /** Dev/autotest: press the button whose label contains TEXT; or switch tab with tab:NAME. Returns what was pressed. */
    public String press(String text) {
        if (text.startsWith("tab:")) { tab = Tab.valueOf(text.substring(4).toUpperCase()); return "tab " + tab; }
        if (text.startsWith("hire:")) { CompoundTag d = new CompoundTag(); d.putString("role", text.substring(5)); d.putString("key", sel); send("hire", d); return text; }
        if (text.startsWith("raw@")) { String[] a = text.split("@", 4); CompoundTag d = new CompoundTag(); d.putString("key", a[2]); if (a.length > 3) d.putString("id", a[3].equals("nearest") ? nearestNpc() : a[3]); d.putString("role", "machinist"); d.putString("job", "shaft"); d.putInt("cycles", 1); send(a[1], d); return text; }
        if (text.startsWith("sel:")) { for (CompoundTag m : machines()) if (m.getString("key").endsWith("|" + net.minecraft.core.BlockPos.asLong(m.getInt("x"), m.getInt("y"), m.getInt("z"))) && m.getInt("x") == Integer.parseInt(text.substring(4))) { sel = m.getString("key"); send("refresh", new CompoundTag()); return "sel " + sel; } return "no machine at x " + text.substring(4); }
        if (text.startsWith("cycles:")) { cycles = Integer.parseInt(text.substring(7)); return "cycles " + cycles; }
        if (text.startsWith("job:")) {
            CompoundTag m = machine(sel); if (m == null) return "no machine";
            ListTag jobs = m.getList("jobs", Tag.TAG_COMPOUND);
            for (int i = 0; i < jobs.size(); i++) if (jobs.getCompound(i).getString("id").equals(text.substring(4))) { jobIdx = i; return "job " + text.substring(4); }
            return "no job " + text.substring(4) + " in " + jobs.size();
        }
        for (Zone z : zones) if (!z.label.isEmpty() && z.label.toLowerCase().contains(text.toLowerCase())) { z.r.run(); return z.label; }
        return "no button " + text;
    }
    private static String nearestNpc() {
        var mc = Minecraft.getInstance(); double best = 1e9; String id = "";
        for (var e : mc.level.entitiesForRendering()) if (e instanceof net.indcomplex.world.IndustrialNpc && e.distanceTo(mc.player) < best) { best = e.distanceTo(mc.player); id = e.getUUID().toString(); }
        return id;
    }
    public String debug() { StringBuilder ids = new StringBuilder(); for (CompoundTag c : crew()) ids.append(c.getString("role")).append("=").append(c.getString("id")).append(c.getBoolean("far") ? "(far)" : "").append(" [").append(c.getString("status")).append("] "); for (CompoundTag m : machines()) ids.append("M ").append(m.getString("key")).append(" parts=").append(m.getInt("parts")).append(" run=").append(m.getBoolean("run")).append(" prob=").append(m.getString("problem")).append(" "); return ids + "tab=" + tab + " machines=" + machines().size() + " crew=" + crew().size() + " sel=" + sel + " auto=" + (auto != null) + " msg=" + lastMsg; }

    // ------------------------------------------------------------------ input
    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        }
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int d = (int) -Math.signum(sy);
        if (tab == Tab.MACHINES) scrollM += d; else if (tab == Tab.CREW) scrollC += d; else scrollH += d;
        return true;
    }
}
