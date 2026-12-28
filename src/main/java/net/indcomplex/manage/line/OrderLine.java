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
    private static final int MANAGED_AT_ONCE = 4, OPEN_OFFERS = 6;
    private final boolean medicine;

    /** Can the robots or hired factory crew fill a crate from their material? Replaced only by the self-check, which has no crate. */
    public static BiPredicate<ServerPlayer, ContractBoard.Contract> ready = (p, c) -> OrderManager.get(p.server).handsReach(p);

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

    /** 043 chain: an order for a contract also opens its supply chain. */
    private static List<Action> chain(ServerPlayer p, Order o, String account) {
        List<Action> a = orderButtons(p, o, account);
        if (o.contractId >= 0) a.addAll(net.indcomplex.chain.ChainNet.button(p, ContractBoard.get(p.server).find(o.contractId)));
        return a;
    }
    private static List<Action> orderButtons(ServerPlayer p, Order o, String account) {
        List<Action> a = new ArrayList<>();
        if (o.state == Order.State.LOADING && o.contractId >= 0) {
            a.add(button("ship", "Ship now", "id", o.id));
        }
        if (net.indcomplex.managerbuy.Supplies.heldReason(p.server, account, o.id).startsWith("h|")) {
            a.add(button("sup_ok", "Buy anyway", "id", o.id));
        }
        a.add(o.paused ? button("resume", "Resume", "oid", o.id) : button("pause", "Pause", "oid", o.id));
        a.add(net.indcomplex.managerbuy.PartsNow.on() ? button("buy", net.indcomplex.managerbuy.PartsNow.label(p, o.id), "oid", o.id)
                : o.buyMissing ? button("nobuy", "Stop buying parts", "oid", o.id) : button("buy", "Buy missing parts", "oid", o.id));
        a.add(sure("cancel", "Cancel", "oid", o.id));
        return a;
    }

    private static String statusTag(Order o) {
        if (o.paused) return "[PAUSED]";
        if (o.state == Order.State.LOADING) return "[READY TO SHIP]";
        if (o.state == Order.State.SHIPPING || o.awaiting()) return "[IN TRANSIT]";
        if (o.state == Order.State.BLOCKED) return "[STUCK]";
        return "[MAKING]";
    }

    /** Strips verbose multi-sentence Share logistics notes so order cards stay scannable and show only concise blockers. */
    private static String conciseNote(Order o) {
        if (!o.shipProblem.isEmpty()) return clip(o.shipProblem, 120);
        if (!o.noWay.isEmpty()) return clip(o.noWay, 120);
        if (o.note == null || o.note.isEmpty()) return "";
        List<String> kept = new ArrayList<>();
        for (String part : o.note.split("(?<=\\.) ")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("Taken from ") || s.startsWith("Made ") || s.startsWith("To be made ")) continue;
            kept.add(s);
        }
        String joined = kept.isEmpty() ? o.note : String.join(" ", kept);
        return clip(joined, 120);
    }

    private static String clip(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 3) + "..."; }

    private Row stuck(ServerPlayer p, ContractBoard.Contract c, Order o, String why) {
        String what = (o == null ? "" : "Order #" + o.id + ": ") + c.qty + "x " + Prices.nice(c.item), pay = "Pays " + Money.fmt(c.kind == ContractBoard.QUICK ? c.budget : c.winBid) + ". ";
        int pen = c.state == ContractBoard.S_AWARDED ? net.indcomplex.economy.Contracts.penalty(c) : 0;
        List<Action> a = new ArrayList<>();
        if (c.state != ContractBoard.S_AWARDED) { if (o != null) a.add(sure("cancel", "Drop order", "oid", o.id)); }
        else if (p.getUUID().equals(c.winner)) a.add(sure("drop", "Drop order" + (pen > 0 ? " (-" + pen + " reputation)" : ""), "cid", c.id));
        return row(o == null ? "c" + c.id : "o" + o.id, what + " can't be made", pay + why + "." + (pen > 0 ? " Dropping it costs " + pen + " reputation, the same as delivering too late (" + minutes(p, c.deliverBy) + " left)." : ""), what + " can't be made: " + why, a);
    }
    private static String cannot(ServerPlayer p, UUID owner, ContractBoard.Contract c) { return c == null || c.launchOnly ? "" : OrderManager.get(p.server).cannotMake(owner, c); }

    private static String minutes(ServerPlayer p, long until) { return Math.max(0, (until - Bank.now(p.server)) / 1200) + " min"; }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        ManageData d = ManageData.get(p.server);
        ContractBoard b = ContractBoard.get(p.server);
        List<Row> active = new ArrayList<>();
        Set<Integer> making = new java.util.HashSet<>();
        for (Order o : ordersOf(p, account)) {
            making.add(o.contractId);
            ContractBoard.Contract c = o.contractId < 0 ? null : b.find(o.contractId);
            String none = o.state == Order.State.BLOCKED && !o.awaiting() ? cannot(p, o.owner, c) : "";
            if (!none.isEmpty()) { active.add(stuck(p, c, o, none)); continue; }
            String tag = statusTag(o);
            String pay = c == null ? "" : "Pays " + Money.fmt(c.kind == ContractBoard.QUICK ? c.budget : c.winBid) + ". ";
            long dl = o.deadline > 0 ? o.deadline : c != null ? c.deliverBy : 0;
            String time = dl > 0 ? minutes(p, dl) + " left. " : "";
            String note = conciseNote(o);
            String held = net.indcomplex.managerbuy.Supplies.heldReason(p.server, account, o.id);
            String heldText = held.length() > 2 && held.charAt(1) == '|' ? held.substring(2) : held;
            String alert = !heldText.isEmpty() ? heldText : o.state == Order.State.BLOCKED && !o.paused && !o.awaiting() ? note : "";
            active.add(row("o" + o.id,
                    "Order #" + o.id + ": " + o.done() + " / " + o.qty + " " + Prices.nice(o.item) + " " + tag,
                    pay + time + note,
                    alert,
                    chain(p, o, account)).asGoing(!o.paused && (o.state != Order.State.BLOCKED || o.awaiting())));
        }
        Set<UUID> people = people(p, account);
        for (ContractBoard.Contract c : b.contracts) {
            if (!ordinary(c) || !mine(c.item) || making.contains(c.id)) continue;
            String what = c.qty + "x " + Prices.nice(c.item);
            if (c.state == ContractBoard.S_AWARDED && c.winner != null && people.contains(c.winner) && owner(d, c.id, c.winner).equals(account)) {
                String none = cannot(p, c.winner, c);
                if (!none.isEmpty()) { active.add(0, stuck(p, c, null, none)); continue; }
                List<Action> a = c.winner.equals(p.getUUID()) ? new ArrayList<>(List.of(button("robots", "Auto-Make", "cid", c.id))) : new ArrayList<>();
                a.addAll(net.indcomplex.chain.ChainNet.button(p, c));   // 043 chain
                active.add(row("c" + c.id, what, "Won at " + Money.fmt(c.winBid) + ", deliver within " + minutes(p, c.deliverBy) + ".", "", a));
            } else if (c.state == ContractBoard.S_BIDDING) {
                for (UUID u : people) {
                    Long bid = c.bids.get(u);
                    if (bid == null || !owner(d, c.id, u).equals(account)) continue;
                    active.add(row("c" + c.id, what, "Bid " + Money.fmt(bid) + " placed, closes in " + minutes(p, c.closeAt) + ". The lowest bid wins.", "", List.of()));
                    break;
                }
            }
        }
        if (medicine && Crew.person(account) != null) {
            var r = lab(p, account);
            if (r.machines() > 0) out.add(row("lab", "Medicine lab: " + r.machines() + " machines", r.clean() + " meet the clean rule where the area is loaded. "
                    + r.released() + " released lots. A lot is released when the QC lab machine has run its release job.", "", List.of()));
        }
        // Always emit ALL active orders, won contracts, and active bids first; cap only open market offers so they never crowd out live work.
        out.addAll(active);
        List<ContractBoard.Contract> offers = open(p);
        int shown = Math.min(OPEN_OFFERS, offers.size());
        for (int i = 0; i < shown; i++) {
            ContractBoard.Contract c = offers.get(i);
            boolean quick = c.kind == ContractBoard.QUICK;
            String detail = quick ? Money.fmt(c.budget) + " quick sale: no bidding, paid when it is delivered." : "Up to " + Money.fmt(c.budget) + ". The lowest bid wins.";
            out.add(row("c" + c.id, c.qty + "x " + Prices.nice(c.item), detail + " " + minutes(p, c.closeAt) + " left. Taken for " + name(p, account) + ".", "",
                    List.of(quick ? button("robots", "Auto-Make", "cid", c.id) : button("accept", "Bid " + Money.fmt(c.budget * 9 / 10), "cid", c.id))));
        }
        if (offers.size() > OPEN_OFFERS) out.add(row("more", (offers.size() - OPEN_OFFERS) + " more open market offers are not shown", "The Tablet Market app lists them all.", "", List.of()));
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        ContractBoard b = ContractBoard.get(p.server);
        Set<Integer> taken = new java.util.HashSet<>();
        for (Order o : ordersOf(p, account)) {
            taken.add(o.contractId);
            String none = o.state != Order.State.BLOCKED || o.paused || o.awaiting() || o.contractId < 0 ? "" : cannot(p, o.owner, b.find(o.contractId));
            if (!none.isEmpty()) out.add(stuck(p, b.find(o.contractId), o, none));
            else if (o.state == Order.State.BLOCKED && !o.paused && !o.awaiting()) {
                String note = conciseNote(o);
                out.add(row("o" + o.id, "Order #" + o.id + " waits: " + o.done() + " / " + o.qty + " " + Prices.nice(o.item), note,
                        "An order is waiting: " + (note.isEmpty() ? "check Supply Chain or Stock tab." : note), chain(p, o, account)));
            }
        }
        ManageData d = ManageData.get(p.server);
        Set<UUID> people = people(p, account);
        for (ContractBoard.Contract c : b.contracts) {
            if (!ordinary(c) || !mine(c.item) || c.state != ContractBoard.S_AWARDED || c.winner == null || taken.contains(c.id) || !people.contains(c.winner) || !owner(d, c.id, c.winner).equals(account)) continue;
            String none = cannot(p, c.winner, c);
            if (!none.isEmpty()) out.add(stuck(p, c, null, none));
        }
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.equals("chain")) return net.indcomplex.chain.ChainNet.open(p, args.getInt("cid"));   // 043 chain
        OrderManager m = OrderManager.get(p.server);
        int oid = args.contains("oid") ? args.getInt("oid") : args.contains("id") ? args.getInt("id") : args.contains("order") ? args.getInt("order") : -1;
        if (action.equals("sup_ok") && oid >= 0) {
            CompoundTag supArgs = new CompoundTag();
            supArgs.putInt("order", oid);
            return net.indcomplex.managerbuy.Supplies.press(p, account, "sup_ok", supArgs);
        }
        if (oid >= 0) {
            Order o = null;
            for (Order x : ordersOf(p, account)) if (x.id == oid) o = x;
            if (o == null) return Outcome.no("That order is already finished.");
            switch (action) {
                case "ship" -> {
                    net.indcomplex.ship.ShipCrateBE box = net.indcomplex.ship.Ship.crateForOrder(p, o);
                    if (box == null) return Outcome.no("No loaded Shipping Crate found for order #" + o.id + ".");
                    String err = net.indcomplex.ship.AutoShip.book(p.server, o, box);
                    if (err == null) { m.booked(o); return Outcome.yes("Shipment booked for order #" + o.id + "."); }
                    return Outcome.no("Could not ship: " + err + ".");
                }
                case "pause" -> { m.setPaused(o.id, true); return Outcome.yes("Order " + o.id + " paused."); }
                case "resume" -> { if (o.contractId >= 0) net.indcomplex.chain.ChainRun.releaseContract(p.server, o.contractId); m.setPaused(o.id, false); return Outcome.yes("Order " + o.id + " running again."); }
                case "buy" -> { String none = o.contractId < 0 ? "" : m.cannotMake(o.owner, o.item); if (!none.isEmpty()) return Outcome.no(none + ". Nothing was bought."); if (net.indcomplex.managerbuy.PartsNow.on()) { var said = net.indcomplex.managerbuy.PartsNow.press(p, o); return said.ok() ? Outcome.yes(said.text()) : Outcome.no(said.text()); } m.setBuyMissing(o.id, true); return Outcome.yes("Missing parts will be bought."); }
                case "nobuy" -> { m.setBuyMissing(o.id, false); return Outcome.yes("Missing parts will not be bought."); }
                case "cancel" -> { m.cancel(o.id); if (o.contractId >= 0) net.indcomplex.chain.ChainRun.cancelContractOrder(p.server, o.contractId); return Outcome.yes("Order " + o.id + " cancelled."); }
                default -> { return Outcome.no("That button does nothing here."); }
            }
        }
        ContractBoard.Contract c = ContractBoard.get(p.server).find(args.getInt("cid"));
        if (c == null) return Outcome.no("That order is gone.");
        if (action.equals("drop")) {
            String no = net.indcomplex.economy.Contracts.drop(p.server, p.getUUID(), c.id);
            if (!no.isEmpty()) return Outcome.no(no);
            for (Order x : m.orders(p.getUUID())) if (x.contractId == c.id && !x.state.over()) m.cancel(x.id);
            return Outcome.yes("Dropped. The material stays yours.");
        }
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
            net.indcomplex.chain.ChainData.clearCancelled(p.server, c.id);
            Order o = m.create(p.getUUID(), kind, c.id, c.item, c.qty);
            if (o != null) {
                mark(p, account, c.id);
                net.indcomplex.chain.ChainNet.autoStart(p, c);
            }
            String none = o != null ? "" : m.cannotMake(p.getUUID(), c);
            if (!none.isEmpty()) return Outcome.no(none + ".");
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
        if (!m.hasHands(boss.getUUID())) return false;
        // won & accepted contracts: hand them to the robots or hired factory crew immediately (unless explicitly cancelled)
        for (ContractBoard.Contract c : b.contracts) {
            if ((c.kind != ContractBoard.BID && c.kind != ContractBoard.QUICK) || c.state != ContractBoard.S_AWARDED || !mine(c.item) || !boss.getUUID().equals(c.winner) || !account.equals(d.contracts.get(c.id))) continue;
            if (net.indcomplex.chain.ChainData.isCancelled(boss.server, c.id)) continue;
            if (m.orders(boss.getUUID()).stream().anyMatch(o -> o.contractId == c.id && !o.state.over())) continue;
            var created = Crew.as(boss, account, () -> m.create(boss.getUUID(), c.kind == ContractBoard.QUICK ? Order.QUICK : Order.BID, c.id, c.item, c.qty));
            if (created != null) { m.setBuyMissing(created.id, true); return true; }
        }
        if (!m.hasHands(boss.getUUID()) || busy >= MANAGED_AT_ONCE) return false;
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
