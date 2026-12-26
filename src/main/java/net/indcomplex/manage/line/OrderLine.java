/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage.line;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.OrderSlots;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

public final class OrderLine extends StaffLine {
    private static final int MANAGED_AT_ONCE = 2, ROWS = 12;
    private final boolean medicine;

    /** Can the robots fill a crate from their material? Replaced only by the self-check, which has no crate. */
    public static BiPredicate<ServerPlayer, ContractBoard.Contract> ready = (p, c) -> OrderManager.get(p.server).robotsReach(p);

    public OrderLine(String id, String label, boolean medicine) { super(id, label); this.medicine = medicine; }

    private boolean mine(String item) {
        boolean m = net.indcomplex.economy.PharmaOrders.medicine(item)
                || item.startsWith("indcomplex:") && net.indcomplex.pharmalab.PharmaLab.PRODUCTS.contains(item.substring(11));
        return m == medicine;
    }

    @Override public boolean runs(ServerPlayer p, String account) {
        if (Crew.role(p.server, account, p.getUUID()) < 0) return false;
        if (medicine && Crew.person(account) != null) return lab(p, account).machines() > 0 || !open(p).isEmpty() || !ordersOf(p, account).isEmpty()
                || Roster.api.count(p.server, account, StaffRole.MANAGER) > 0;
        if (Crew.person(account) != null || Roster.api.count(p.server, account, StaffRole.MANAGER) > 0) return true;
        ManageData d = ManageData.get(p.server);   // a company without a manager only lists what is already its own
        ContractBoard b = ContractBoard.get(p.server);
        return d.contracts.entrySet().stream().anyMatch(e -> e.getValue().equals(account) && b.find(e.getKey()) != null && mine(b.find(e.getKey()).item));
    }

    private static net.indcomplex.pharmalab.PharmaLab.Report lab(ServerPlayer p, String account) {
        return net.indcomplex.pharmalab.PharmaLab.report(p.server, Crew.person(account));
    }

    /** May this person take the order now? "" = yes. */
    private static String locked(ServerPlayer p, ContractBoard.Contract c) {
        if (EconData.get(p.server).tier(p.getUUID()) < c.tier) return "Needs " + EconData.TIER_NAMES[c.tier] + " reputation";
        String need = OrderSlots.need(p.server, p, c);   // 042: first, it names the machine
        if (!need.isEmpty()) return need;
        return !OrderPay.offered(p.server, p, c) || !OrderPay.equipped(p.server, p, c.item) ? "Needs the machine that makes it" : "";
    }

    public static java.util.UUID noJobsFor;

    private static boolean ordinary(ContractBoard.Contract c) { return !c.launchOnly && c.mark.isEmpty() && (c.kind == ContractBoard.BID || c.kind == ContractBoard.QUICK); }

    private List<ContractBoard.Contract> open(ServerPlayer p) {
        ContractBoard b = ContractBoard.get(p.server);
        long now = Bank.now(p.server);
        List<ContractBoard.Contract> out = new ArrayList<>();
        for (ContractBoard.Contract c : b.contracts) {
            if (!ordinary(c) || !mine(c.item)) continue;
            if (c.state == ContractBoard.S_BIDDING && now < c.closeAt && !c.bids.containsKey(p.getUUID()) && locked(p, c).isEmpty()) out.add(c);
        }
        out.sort((x, y) -> Long.compare(y.budget, x.budget));
        return out;
    }

    /** Whose this taken or bid-for order is: the recorded account, else the person himself. */
    private static String owner(ManageData d, int contract, UUID person) { return contract < 0 ? "p:" + person : d.contracts.getOrDefault(contract, "p:" + person); }

    private static Set<UUID> people(ServerPlayer p, String account) {
        Set<UUID> out = new LinkedHashSet<>();
        out.add(p.getUUID());
        BizData.Biz b = BizData.get(p.server).biz.get(Crew.bizId(account));
        if (b != null) out.addAll(b.members.keySet());
        return out;
    }

    private List<Order> ordersOf(ServerPlayer p, String account) {
        ManageData d = ManageData.get(p.server);
        OrderManager m = OrderManager.get(p.server);
        List<Order> out = new ArrayList<>();
        for (UUID u : people(p, account)) {
            if (!Business.canUse(p, u)) continue;
            for (Order o : m.orders(u)) {
                if (o.state.over() || !mine(o.item) || d.made.containsValue(o.id)) continue;   // company orders have their own rows
                if (owner(d, o.contractId, u).equals(account)) out.add(o);
            }
        }
        return out;
    }

    private static String name(ServerPlayer p, String account) {
        BizData.Biz b = BizData.get(p.server).biz.get(Crew.bizId(account));
        return b == null ? "yourself" : b.name;
    }

    private static List<Action> orderButtons(ServerPlayer p, Order o) {
        List<Action> a = new ArrayList<>();
        a.add(o.paused ? button("resume", "Resume", "oid", o.id) : button("pause", "Pause", "oid", o.id));
        a.add(net.indcomplex.managerbuy.PartsNow.on() ? button("buy", net.indcomplex.managerbuy.PartsNow.label(p, o.id), "oid", o.id)
                : o.buyMissing ? button("nobuy", "Stop buying parts", "oid", o.id) : button("buy", "Buy missing parts", "oid", o.id));
        a.add(sure("cancel", "Cancel order", "oid", o.id));
        return a;
    }

    private static String minutes(ServerPlayer p, long until) { return Math.max(0, (until - Bank.now(p.server)) / 1200) + " min"; }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        ManageData d = ManageData.get(p.server);
        ContractBoard b = ContractBoard.get(p.server);
        List<Row> all = new ArrayList<>();
        Set<Integer> making = new java.util.HashSet<>();
        for (Order o : ordersOf(p, account)) {
            making.add(o.contractId);
            ContractBoard.Contract c = o.contractId < 0 ? null : b.find(o.contractId);
            String state = o.paused ? "paused" : o.state.name().toLowerCase(java.util.Locale.ROOT);
            String pay = c == null ? "" : "Pays " + Money.fmt(c.kind == ContractBoard.QUICK ? c.budget : c.winBid) + ". ";
            all.add(row("o" + o.id, "Order #" + o.id + ": " + o.qty + "x " + Prices.nice(o.item), pay + "Robots: " + state + (o.note.isEmpty() ? "" : " - " + o.note), "",
                    orderButtons(p, o)).asGoing(!o.paused && o.state != Order.State.BLOCKED));
        }
        Set<UUID> people = people(p, account);
        for (ContractBoard.Contract c : b.contracts) {
            if (!ordinary(c) || !mine(c.item) || making.contains(c.id)) continue;
            String what = c.qty + "x " + Prices.nice(c.item);
            if (c.state == ContractBoard.S_AWARDED && c.winner != null && people.contains(c.winner) && owner(d, c.id, c.winner).equals(account)) {
                List<Action> a = c.winner.equals(p.getUUID()) ? List.of(button("robots", "Make with robots", "cid", c.id)) : List.of();
                all.add(row("c" + c.id, what, "Won at " + Money.fmt(c.winBid) + ", deliver within " + minutes(p, c.deliverBy) + ".", "", a));
            } else if (c.state == ContractBoard.S_BIDDING) {
                for (UUID u : people) {
                    Long bid = c.bids.get(u);
                    if (bid == null || !owner(d, c.id, u).equals(account)) continue;
                    all.add(row("c" + c.id, what, "Bid " + Money.fmt(bid) + " placed, closes in " + minutes(p, c.closeAt) + ". The lowest bid wins.", "", List.of()));
                    break;
                }
            }
        }
        for (ContractBoard.Contract c : open(p)) {
            boolean quick = c.kind == ContractBoard.QUICK;
            String detail = quick ? Money.fmt(c.budget) + " quick sale: no bidding, paid when it is delivered." : "Up to " + Money.fmt(c.budget) + ". The lowest bid wins.";
            all.add(row("c" + c.id, c.qty + "x " + Prices.nice(c.item), detail + " " + minutes(p, c.closeAt) + " left. Taken for " + name(p, account) + ".", "",
                    List.of(quick ? button("robots", "Make with robots", "cid", c.id) : button("accept", "Bid " + Money.fmt(c.budget * 9 / 10), "cid", c.id))));
        }
        if (medicine && Crew.person(account) != null) {
            var r = lab(p, account);
            if (r.machines() > 0) out.add(row("lab", "Medicine lab: " + r.machines() + " machines", r.clean() + " meet the clean rule where the area is loaded. "
                    + r.released() + " released lots. A lot is released when the QC lab machine has run its release job.", "", List.of()));
        }
        out.addAll(all.subList(0, Math.min(ROWS, all.size())));
        if (all.size() > ROWS) out.add(row("more", (all.size() - ROWS) + " more orders are not shown", "The Tablet app of the market lists them all.", "", List.of()));
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        for (Order o : ordersOf(p, account))
            if (o.state == Order.State.BLOCKED && !o.paused)
                out.add(row("o" + o.id, "Order #" + o.id + " waits: " + o.qty + "x " + Prices.nice(o.item), o.note,
                        "An order is waiting: " + (o.note.isEmpty() ? "open it at a computer to see why." : o.note), orderButtons(p, o)));
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        OrderManager m = OrderManager.get(p.server);
        if (args.contains("oid")) {
            Order o = null;
            for (Order x : ordersOf(p, account)) if (x.id == args.getInt("oid")) o = x;
            if (o == null) return Outcome.no("That order is already finished.");
            switch (action) {
                case "pause" -> { m.setPaused(o.id, true); return Outcome.yes("Order " + o.id + " paused."); }
                case "resume" -> { m.setPaused(o.id, false); return Outcome.yes("Order " + o.id + " running again."); }
                case "buy" -> { if (net.indcomplex.managerbuy.PartsNow.on()) { var said = net.indcomplex.managerbuy.PartsNow.press(p, o); return said.ok() ? Outcome.yes(said.text()) : Outcome.no(said.text()); } m.setBuyMissing(o.id, true); return Outcome.yes("Missing parts will be bought."); }
                case "nobuy" -> { m.setBuyMissing(o.id, false); return Outcome.yes("Missing parts will not be bought."); }
                case "cancel" -> { m.cancel(o.id); return Outcome.yes("Order " + o.id + " cancelled."); }
                default -> { return Outcome.no("That button does nothing here."); }
            }
        }
        ContractBoard.Contract c = ContractBoard.get(p.server).find(args.getInt("cid"));
        if (c == null) return Outcome.no("That order is gone.");
        String why = locked(p, c);
        if (!why.isEmpty() && !p.getUUID().equals(c.winner)) return Outcome.no(why + ".");
        if (action.equals("accept")) {
            why = EconNet.staffBid(p, c.id, c.budget * 9 / 10);
            if (why != null) return Outcome.no(why);
            mark(p, account, c.id);
            return Outcome.yes("Bid placed. It stays listed until bidding closes; the result is in the account's log.");
        }
        if (action.equals("robots")) {
            int kind = c.kind == ContractBoard.QUICK ? Order.QUICK : Order.BID;
            for (Order x : m.orders(p.getUUID())) if (x.contractId == c.id && !x.state.over()) return Outcome.no("Your robots already have it (order #" + x.id + ").");
            Order o = m.create(p.getUUID(), kind, c.id, c.item, c.qty);
            if (o != null) mark(p, account, c.id);
            return o != null ? Outcome.yes("Your robots have order #" + o.id + ".") : Outcome.no("No robot can take it: you need a tending robot and machines that make it.");
        }
        return super.press(p, account, action, args);
    }

    private static void mark(ServerPlayer p, String account, int contract) {
        ManageData d = ManageData.get(p.server);
        if (d.contracts.putIfAbsent(contract, account) == null) d.own.add(contract);
        d.setDirty();
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (boss.getUUID().equals(noJobsFor)) return false;
        if (Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        if (Crew.role(boss.server, account, boss.getUUID()) != BizData.OWNER) return false;
        OrderManager m = OrderManager.get(boss.server);
        ContractBoard b = ContractBoard.get(boss.server);
        ManageData d = ManageData.get(boss.server);
        d.contracts.keySet().removeIf(id -> { ContractBoard.Contract c = b.find(id); return c == null || c.state != ContractBoard.S_BIDDING && c.state != ContractBoard.S_AWARDED && c.state != ContractBoard.S_LOADED
                || c.state == ContractBoard.S_AWARDED && (c.winner == null || Crew.role(boss.server, d.contracts.get(id), c.winner) < 0); });
        d.own.retainAll(d.contracts.keySet());
        long busy = d.contracts.entrySet().stream().filter(e -> account.equals(e.getValue()) && !d.own.contains(e.getKey())).count();
        if (!m.hasRobot(boss.getUUID())) return false;
        // won bids: hand them to the robots
        for (ContractBoard.Contract c : b.contracts) {
            if (c.kind != ContractBoard.BID || c.state != ContractBoard.S_AWARDED || !mine(c.item) || !boss.getUUID().equals(c.winner) || !account.equals(d.contracts.get(c.id)) || d.own.contains(c.id)) continue;
            if (m.orders(boss.getUUID()).stream().anyMatch(o -> o.contractId == c.id && !o.state.over())) continue;
            if (Crew.as(boss, account, () -> m.create(boss.getUUID(), Order.BID, c.id, c.item, c.qty)) != null) return true;
        }
        if (busy >= MANAGED_AT_ONCE) return false;
        Boolean reach = null;   // one path test a round, not one per open order
        for (ContractBoard.Contract c : open(boss)) {
            if (d.contracts.containsKey(c.id)) continue;
            if (net.indcomplex.manage.Away.acting && (c.kind != ContractBoard.QUICK || net.indcomplex.arms.DefCo.get(c.issuer) != null)) continue;
            if (reach == null) reach = ready.test(boss, c);
            if (!reach) return false;
            boolean done = Crew.as(boss, account, () -> c.kind == ContractBoard.QUICK
                    ? m.create(boss.getUUID(), Order.QUICK, c.id, c.item, c.qty) != null
                    : EconNet.staffBid(boss, c.id, c.budget * 9 / 10) == null);
            if (!done) continue;
            d.contracts.put(c.id, account);
            d.log(account, "Manager took " + c.qty + "x " + Prices.nice(c.item) + " (" + Money.fmt(c.budget) + " budget)");
            return true;
        }
        return false;
    }
}
