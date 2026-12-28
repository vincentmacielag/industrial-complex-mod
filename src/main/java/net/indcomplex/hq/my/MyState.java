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

    private record Entry(String account, String name, Light light, boolean parent, String under, boolean inherited) {}

    private static List<Entry> entries(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        CompanyData cd = CompanyData.get(p.server);
        List<Entry> out = new ArrayList<>();
        out.add(new Entry("p:" + p.getUUID(), "Personal (No Company)", lightOf(p, "p:" + p.getUUID()), false, "", false));
        for (BizData.Biz b : bd.biz.values()) {
            if (b.role(p.getUUID()) < BizData.EMPLOYEE) continue;
            BizData.Biz parent = GroupOps.parentOf(bd, cd, b.id);
            out.add(new Entry("b:" + b.id, b.name, lightOf(p, "b:" + b.id), b.holding, parent == null ? "" : parent.name, false));
        }
        // a parent company is as red as the worst company under it
        for (int i = 0; i < out.size(); i++) {
            Entry e = out.get(i);
            if (!e.parent()) continue;
            for (Entry o : out) if (o.under().equals(e.name()) && o.light().light() < e.light().light())
                e = new Entry(e.account(), e.name(), new Light(o.light().light(), o.name() + ": " + o.light().text()), true, "", true);
            out.set(i, e);
        }
        out.sort(Comparator.<Entry>comparingInt(e -> e.parent() ? 0 : 1).thenComparingInt(e -> e.light().light()));
        return out;
    }

    private static int activeContracts(ServerPlayer p, String account, ListTag chainsOut) {
        net.indcomplex.manage.ManageData md = net.indcomplex.manage.ManageData.get(p.server);
        int n = 0;
        for (var c : net.indcomplex.economy.ContractBoard.get(p.server).contracts) {
            if (c.state != net.indcomplex.economy.ContractBoard.S_AWARDED || c.winner == null) continue;
            String ownerAcc = md.contracts.getOrDefault(c.id, "p:" + c.winner);
            boolean visible = p.getUUID().equals(c.winner)
                    || (ownerAcc.startsWith("b:") && net.indcomplex.manage.Crew.role(p.server, ownerAcc, p.getUUID()) >= BizData.EMPLOYEE);
            if (!visible) continue;
            if (!account.isEmpty() && !ownerAcc.equals(account)) continue;
            n++;
            if (chainsOut != null && chainsOut.size() < 6) {
                CompoundTag sum = net.indcomplex.chain.ChainNet.summary(p, c);
                if (sum != null) chainsOut.add(sum);
            }
        }
        return n;
    }

    private static void putTabBadges(ServerPlayer p, String account, CompoundTag out, ListTag places) {
        CompoundTag ta = new CompoundTag(), tw = new CompoundTag();
        int totalRed = 0;
        int facRed = 0, facWait = 0;
        if (places != null) {
            for (net.minecraft.nbt.Tag x : places) {
                int lt = ((CompoundTag) x).getInt("light");
                if (lt == RED) facRed++; else if (lt == AMBER) facWait++;
            }
        }
        if (facRed > 0) ta.putInt("FACILITIES", facRed);
        if (facWait > 0) tw.putInt("FACILITIES", facWait);
        for (Line.Page pg : new Line.Page[]{Line.Page.NEEDS, Line.Page.STAFF, Line.Page.JOBS}) {
            int r = 0, w = 0;
            for (Line l : Lines.all()) {
                if (!runs(l, p, account)) continue;
                for (Row row : rows(l, p, account, pg)) {
                    if (!row.alert().isEmpty()) r++;
                    else if (!row.going() && !row.detail().contains(" quick sale")
                            && row.actions().stream().anyMatch(a -> a.id().equals("staff") || a.id().equals("robots") || a.id().equals("myself"))) w++;
                }
            }
            if (r > 0) ta.putInt(pg.name(), r);
            if (w > 0) tw.putInt(pg.name(), w);
            totalRed += r;
        }
        out.put("tabAlerts", ta);
        out.put("tabWait", tw);
        out.putInt("alerts", Math.max(totalRed, facRed));
    }

    /** Reads an account's daily manager auto-buy supplies budget via the public Supplies.rows API. */
    public static long suppliesBudget(ServerPlayer p, String account) {
        if (!net.indcomplex.managerbuy.Supplies.on() || Roster.api.count(p.server, account, StaffRole.MANAGER) <= 0) return 0;
        List<Row> tmp = new ArrayList<>();
        net.indcomplex.managerbuy.Supplies.rows(p, account, tmp);
        for (Row r : tmp) {
            if (!r.key().equals("sup")) continue;
            String t = r.title();
            int dollar = t.indexOf('$');
            if (dollar < 0) return 0;
            StringBuilder digits = new StringBuilder();
            for (int i = dollar + 1; i < t.length(); i++) {
                char ch = t.charAt(i);
                if (ch >= '0' && ch <= '9') digits.append(ch);
                else if (ch != ',') break;
            }
            if (digits.length() > 0) try { return Long.parseLong(digits.toString()); } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    /** Package-private helper for Places.state so the 1-click Manager Ops Bar works inside facility pages too. */
    static void putOpsMeta(ServerPlayer p, String account, CompoundTag out) {
        putOpsMeta(p, account, out, net.indcomplex.chain.ChainNet.activeFlow(p.server, p.getUUID()), null);
    }

    private static void putOpsMeta(ServerPlayer p, String account, CompoundTag out,
            java.util.Map<String, net.indcomplex.chain.ChainNet.FlowInfo> flows, ListTag places) {
        var s = p.server;
        var md = net.indcomplex.manage.ManageData.get(s);
        var acc = md.peek(account);
        boolean hasMgr = Roster.api.count(s, account, StaffRole.MANAGER) > 0;
        int staffCount = acc.staff.size();
        int others = Math.max(0, staffCount - (hasMgr ? 1 : 0));
        String staffSum = hasMgr ? ("Mgr" + (others > 0 ? " + " + others : "")) : (staffCount > 0 ? "No Mgr (" + staffCount + " staff)" : "No staff");
        long supBudget = suppliesBudget(p, account);
        out.putBoolean("hasMgr", hasMgr);
        out.putBoolean("auto", acc.auto);
        out.putInt("staffCount", staffCount);
        out.putString("staffSum", staffSum);
        out.putLong("supBudget", supBudget);
        out.putBoolean("canManage", net.indcomplex.manage.Crew.role(s, account, p.getUUID()) >= BizData.PARTNER);
        var fl = flows == null ? null : flows.get(account);
        if (fl != null) {
            if (!fl.work().isEmpty()) out.putString("workSum", fl.work());
            if (!fl.link().isEmpty()) out.putString("flowLink", fl.link());
        } else if (!acc.runs.isEmpty()) {
            out.putString("workSum", acc.runs.get(0).title);
        }
        if (places != null) {
            long todaySum = 0;
            boolean anyToday = false;
            Set<String> seenClaims = new HashSet<>();
            for (net.minecraft.nbt.Tag pt : places) {
                CompoundTag pc = (CompoundTag) pt;
                String pa = pc.getString("account");
                boolean match = account.startsWith("p:") ? pa.startsWith("p:") : pa.equals(account);
                String pk = pc.getString("key");
                int at = pk.indexOf('@');
                String baseKey = at > 0 ? pk.substring(0, at) : pk;
                if (match && pc.contains("today") && seenClaims.add(baseKey)) { todaySum += Math.max(0, pc.getLong("today")); anyToday = true; }
            }
            if (anyToday && todaySum > 0) out.putLong("today", todaySum);
        }
    }

    /** account "" = the list; else that company's page. */
    static CompoundTag state(ServerPlayer p, String account, String pageName, String say, boolean ok) {
        CompoundTag t = new CompoundTag();
        t.putString("say", say);
        t.putBoolean("ok", ok);
        if (!account.isEmpty() && !mine(p, account)) account = "";
        t.putString("account", account);
        var flows = net.indcomplex.chain.ChainNet.activeFlow(p.server, p.getUUID());
        if (account.isEmpty()) {
            BizData bd = BizData.get(p.server);
            long myBal = Bank.balance(p), totalBal = myBal;
            int alerts = 0, waiting = 0;
            ListTag places = Places.cards(p);
            String personalAcc = "p:" + p.getUUID();
            java.util.Map<String, Integer> placeRed = new java.util.HashMap<>(), placeWait = new java.util.HashMap<>();
            for (net.minecraft.nbt.Tag pt : places) {
                CompoundTag pc = (CompoundTag) pt;
                String pa = pc.getString("account");
                String bucket = pa.startsWith("p:") || (pa.startsWith("b:") && !bd.biz.containsKey(pa.substring(2))) ? personalAcc : pa;
                int lt = pc.getInt("light");
                if (lt == RED) placeRed.merge(bucket, 1, Integer::sum);
                else if (lt == AMBER) placeWait.merge(bucket, 1, Integer::sum);
            }
            Set<String> countedAccounts = new HashSet<>();
            ListTag list = new ListTag();
            for (Entry e : entries(p)) {
                CompoundTag c = new CompoundTag();
                c.putString("account", e.account());
                c.putString("name", e.name());
                c.putInt("light", e.light().light());
                c.putString("line", e.light().text());
                c.putString("tag", e.parent() ? "Parent company" : e.under().isEmpty() ? "" : "Part of " + e.under());
                long eb = e.account().startsWith("b:") && bd.biz.containsKey(e.account().substring(2)) ? bd.biz.get(e.account().substring(2)).balance : myBal;
                c.putLong("bal", eb);
                putOpsMeta(p, e.account(), c, flows, places);
                if (e.account().startsWith("b:")) totalBal += eb;
                int pRed = placeRed.getOrDefault(e.account(), 0);
                int pWait = placeWait.getOrDefault(e.account(), 0);
                countedAccounts.add(e.account());
                if (!e.inherited()) {
                    alerts += Math.max(pRed, e.light().light() == RED ? 1 : 0);
                    waiting += Math.max(pWait, e.light().light() == AMBER ? 1 : 0);
                } else {
                    alerts += pRed;
                    waiting += pWait;
                }
                list.add(c);
            }
            for (var e : placeRed.entrySet()) if (!countedAccounts.contains(e.getKey())) alerts += e.getValue();
            for (var e : placeWait.entrySet()) if (!countedAccounts.contains(e.getKey())) waiting += e.getValue();
            ListTag chains = new ListTag();
            t.putInt("contracts", activeContracts(p, "", chains));
            t.put("chains", chains);
            t.putLong("bal", myBal);
            t.putLong("totalBal", totalBal);
            t.putInt("alerts", alerts);
            t.putInt("waiting", waiting);
            t.put("list", list);
            t.put("places", places);
            return t;
        }
        BizData bd = BizData.get(p.server);
        BizData.Biz b = account.startsWith("b:") ? bd.biz.get(account.substring(2)) : null;
        t.putString("name", b == null ? "Personal (No Company)" : b.name);
        t.putLong("bal", b == null ? Bank.balance(p) : b.balance);
        t.putBoolean("facilities", Places.on());
        t.putBoolean("owner", b == null || b.role(p.getUUID()) >= BizData.OWNER);
        Light coLight = lightOf(p, account);
        t.putInt("light", coLight.light());
        t.putString("lightText", coLight.text());
        ListTag chains = new ListTag();
        t.putInt("contracts", activeContracts(p, account, chains));
        t.put("chains", chains);
        ListTag minePlaces = new ListTag();
        if (Places.on()) {
            for (net.minecraft.nbt.Tag c : Places.cards(p)) {
                String a = ((CompoundTag) c).getString("account");
                if (b == null ? (a.startsWith("p:") || a.startsWith("b:") && !bd.biz.containsKey(a.substring(2))) : a.equals(account)) minePlaces.add(c);
            }
        }
        putOpsMeta(p, account, t, flows, minePlaces);
        putTabBadges(p, account, t, minePlaces);
        if (Places.on() && (pageName.equals("FACILITIES") || pageName.equals("ADD"))) {
            t.putString("page", pageName);
            if (pageName.equals("FACILITIES")) {
                t.put("places", minePlaces);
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
        t.putBoolean("order", page == Line.Page.JOBS);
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
