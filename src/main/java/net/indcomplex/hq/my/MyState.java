/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import net.indcomplex.IndComplex;
import net.indcomplex.business.BizData;
import net.indcomplex.company.CompanyData;
import net.indcomplex.economy.Bank;
import net.indcomplex.group.GroupOps;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MyState {
    private MyState() {}

    public static final int RED = 0, AMBER = 1, GREEN = 2, GREY = 3;
    private static final int MAX_ROWS = 150;
    private static final Set<String> BROKEN = new HashSet<>();

    record Light(int light, String text) {}

    /** jobs = the Jobs and Needs rows, staff = the Staff rows. */
    static Light light(List<Row> jobs, List<Row> staff) {
        int waiting = 0, offers = 0, going = 0;
        for (List<Row> list : List.of(jobs, staff)) for (Row r : list) {
            if (!r.alert().isEmpty()) return new Light(RED, "Needs attention: " + r.alert());
        }
        for (Row r : jobs) {
            if (r.going()) { going++; continue; }
            boolean idle = false, offer = false;
            for (Action a : r.actions()) switch (a.id()) {
                case "staff", "robots", "myself" -> idle = true;
                case "accept" -> offer = true;
                default -> {}
            }
            if (idle && r.detail().contains(" quick sale")) { idle = false; offer = true; }   // a quick job nobody took on is only an offer
            if (idle) waiting++; else if (offer) offers++;
        }
        if (waiting > 0) return new Light(AMBER, waiting == 1 ? "1 job waiting, nobody on it" : waiting + " jobs waiting, nobody on them");
        if (going > 0) return new Light(GREEN, "Running");
        if (offers > 0) return new Light(GREY, offers == 1 ? "1 job you can accept" : offers + " jobs you can accept");
        return new Light(GREY, staff.stream().anyMatch(r -> r.actions().stream().anyMatch(a -> a.id().equals("fire"))) ? "Staff hired, nothing running" : "Nothing running");
    }

    static boolean mine(ServerPlayer p, String account) {
        if (account.equals("p:" + p.getUUID())) return true;
        if (!account.startsWith("b:")) return false;
        BizData.Biz b = BizData.get(p.server).biz.get(account.substring(2));
        return b != null && b.role(p.getUUID()) >= BizData.EMPLOYEE;
    }

    static List<Row> rows(Line l, ServerPlayer p, String account, Line.Page page) {
        try {
            List<Row> out = new ArrayList<>();
            for (Row r : l.rows(p, account, page)) out.add(r.from(l.id()));
            return out;
        } catch (Exception ex) {
            if (BROKEN.add(l.id())) IndComplex.LOG.error("[manage] rows of {} failed", l.id(), ex);
            return List.of(new Row(l.id(), "broken", l.label(), "This could not be shown.", "", List.of()));
        }
    }

    static boolean runs(Line l, ServerPlayer p, String account) {
        try { return l.runs(p, account); }
        catch (Exception ex) {
            if (BROKEN.add(l.id())) IndComplex.LOG.error("[manage] {} failed", l.id(), ex);
            return false;
        }
    }

    /** A light is worked out at most every 10 seconds per viewer and account (and anew after a press). */
    private static final java.util.Map<String, Object[]> LIGHTS = new java.util.HashMap<>();

    static void changed() { LIGHTS.clear(); }

    private static Light lightOf(ServerPlayer p, String account) {
        String key = p.getUUID() + "|" + account;
        int tick = p.server.getTickCount();
        Object[] old = LIGHTS.get(key);
        if (old != null && old[1] == p.server && tick - (int) old[0] >= 0 && tick - (int) old[0] < 200) return (Light) old[2];
        if (LIGHTS.size() > 500) LIGHTS.clear();
        Light now = work(p, account);
        LIGHTS.put(key, new Object[]{tick, p.server, now});
        return now;
    }

    private static Light work(ServerPlayer p, String account) {
        List<Row> jobs = new ArrayList<>(), staff = new ArrayList<>();
        for (Line l : Lines.all()) {
            if (!runs(l, p, account)) continue;
            jobs.addAll(rows(l, p, account, Line.Page.JOBS));
            jobs.addAll(rows(l, p, account, Line.Page.NEEDS));
            staff.addAll(rows(l, p, account, Line.Page.STAFF));
        }
        return light(jobs, staff);
    }

    private record Entry(String account, String name, Light light, boolean parent, String under) {}

    private static List<Entry> entries(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        CompanyData cd = CompanyData.get(p.server);
        List<Entry> out = new ArrayList<>();
        out.add(new Entry("p:" + p.getUUID(), "Myself", lightOf(p, "p:" + p.getUUID()), false, ""));
        for (BizData.Biz b : bd.biz.values()) {
            if (b.role(p.getUUID()) < BizData.EMPLOYEE) continue;
            BizData.Biz parent = GroupOps.parentOf(bd, cd, b.id);
            out.add(new Entry("b:" + b.id, b.name, lightOf(p, "b:" + b.id), b.holding, parent == null ? "" : parent.name));
        }
        // a parent company is as red as the worst company under it
        for (int i = 0; i < out.size(); i++) {
            Entry e = out.get(i);
            if (!e.parent()) continue;
            for (Entry o : out) if (o.under().equals(e.name()) && o.light().light() < e.light().light())
                e = new Entry(e.account(), e.name(), new Light(o.light().light(), o.name() + ": " + o.light().text()), true, "");
            out.set(i, e);
        }
        out.sort(Comparator.<Entry>comparingInt(e -> e.parent() ? 0 : 1).thenComparingInt(e -> e.light().light()));
        return out;
    }

    /** account "" = the list; else that company's page. */
    static CompoundTag state(ServerPlayer p, String account, String pageName, String say, boolean ok) {
        CompoundTag t = new CompoundTag();
        t.putString("say", say);
        t.putBoolean("ok", ok);
        if (!account.isEmpty() && !mine(p, account)) account = "";
        t.putString("account", account);
        if (account.isEmpty()) {
            ListTag list = new ListTag();
            for (Entry e : entries(p)) {
                CompoundTag c = new CompoundTag();
                c.putString("account", e.account());
                c.putString("name", e.name());
                c.putInt("light", e.light().light());
                c.putString("line", e.light().text());
                c.putString("tag", e.parent() ? "Parent company" : e.under().isEmpty() ? "" : "Part of " + e.under());
                list.add(c);
            }
            t.put("list", list);
            t.put("places", Places.cards(p));
            return t;
        }
        BizData bd = BizData.get(p.server);
        BizData.Biz b = account.startsWith("b:") ? bd.biz.get(account.substring(2)) : null;
        t.putString("name", b == null ? "Myself" : b.name);
        t.putLong("bal", b == null ? Bank.balance(p) : b.balance);
        t.putBoolean("facilities", Places.on());
        t.putBoolean("owner", b == null || b.role(p.getUUID()) >= BizData.OWNER);
        if (Places.on() && (pageName.equals("FACILITIES") || pageName.equals("ADD"))) {
            t.putString("page", pageName);
            if (pageName.equals("FACILITIES")) {
                ListTag mine = new ListTag();
                for (net.minecraft.nbt.Tag c : Places.cards(p)) {
                    String a = ((CompoundTag) c).getString("account");
                    if (b == null ? a.startsWith("p:") : a.equals(account)) mine.add(c);
                }
                t.put("places", mine);
            } else {
                ListTag rows = new ListTag();
                for (Row r : Assign.addRows(p, account)) add(rows, "Add what you own to " + t.getString("name"), r);
                for (Row r : Assign.buildRows(p, account)) add(rows, "Build a new one", r);
                t.put("rows", rows);
            }
            return t;
        }
        Line.Page page = Line.Page.JOBS;
        for (Line.Page x : Line.Page.values()) if (x.name().equals(pageName)) page = x;
        t.putString("page", page.name());
        t.putBoolean("order", b == null && page == Line.Page.JOBS);
        ListTag rows = new ListTag();
        int more = 0;
        for (var group : CompanyPage.groups(p, account, page.name()).entrySet())
            for (Row r : group.getValue()) {
                if (rows.size() < MAX_ROWS) add(rows, group.getKey(), r); else more++;
            }
        if (b != null && b.holding && page == Line.Page.JOBS) {
            CompanyData cd = CompanyData.get(p.server);
            for (BizData.Biz d : GroupOps.daughters(bd, cd, b.id)) {
                if (d.role(p.getUUID()) < BizData.EMPLOYEE) continue;
                CompoundTag args = new CompoundTag();
                args.putString("account", "b:" + d.id);
                Light lt = lightOf(p, "b:" + d.id);
                add(rows, "Companies under it", new Row("", "d:" + d.id, d.name, lt.text(), lt.light() == RED ? lt.text() : "",
                        List.of(new Action("client:open", "Open", args, false))));
            }
            add(rows, "Companies under it", new Row("", "parent", "Parent company", "Add or remove companies and move money between them.", "",
                    List.of(Action.of("client:parent", "Parent company screen"))));
        }
        for (Line l : Lines.all()) {
            if (!runs(l, p, account)) continue;
            for (Row r : rows(l, p, account, page)) {
                if (rows.size() < MAX_ROWS) add(rows, l.label(), r); else more++;
            }
        }
        t.put("rows", rows);
        t.putInt("more", more);
        return t;
    }

    private static void add(ListTag rows, String label, Row r) {
        CompoundTag c = r.toTag();
        c.putString("line", label);
        rows.add(c);
    }
}
