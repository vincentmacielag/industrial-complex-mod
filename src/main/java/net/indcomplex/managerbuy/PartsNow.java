/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class PartsNow {
    private PartsNow() {}
    private static final long GOOD_FOR = 1200;   // a price is good for a minute

    private record Quote(int order, long price, long until) {}
    private static final Map<UUID, Quote> ASKED = new HashMap<>();

    public static boolean on() { return Lanes.on("menus") && Supplies.on(); }

    /** The button's words for this order, for the player who sees it. */
    public static String label(ServerPlayer p, int order) {
        Quote q = ASKED.get(p.getUUID());
        return on() && q != null && q.order == order && q.until >= Bank.now(p.server) ? "Pay " + Money.fmt(q.price) + " for parts" : "Buy missing parts";
    }

    public record Said(boolean ok, String text) {}

    private record Lot(Said said, String account, Map<Item, Supplies.Offer> buy, Map<Item, Integer> count, String cannot, String what, long cost, OrderManager.Lack lack, OrderManager.Shortage sh) {
        static Lot no(String why) { return new Lot(new Said(false, why), "", Map.of(), Map.of(), "", "", 0, null, null); }
    }

    /** self = bought without asking (the daily purchase). */
    private static Lot lot(ServerPlayer p, Order o, boolean self) {
        var s = p.server;
        SupplyData data = SupplyData.get(s);
        String account = Supplies.accountOf(ManageData.get(s), data, o);
        if (Crew.role(s, account, p.getUUID()) < BizData.PARTNER) return Lot.no("Only the one who pays for this order (owner or partner) can buy its parts.");
        Map<Item, Integer> coming = Supplies.coming(s, o.owner);
        Supplies.Needs needs = Supplies.needs(p, o.owner, coming, self);
        if (needs == null && OrderManager.get(s).crewStarting(o.owner)) return Lot.no("Your factory crew is just starting work. Nothing was bought. Try again in a few seconds.");
        if (needs == null) return Lot.no("Your robots, machines and chests can't be seen right now. Stand near them and press again.");
        OrderManager.Shortage sh = needs.sh();
        OrderManager.Lack lack = sh.orders().stream().filter(l -> l.order() == o.id).findFirst().orElse(null);
        String way = Supplies.onTheWay(s, o.owner, new LinkedHashMap<>(coming), new java.util.ArrayList<>(), new HashMap<>(coming), Map.of(), null);
        String none = way.isEmpty() ? "Order #" + o.id + " lacks no parts." : "Nothing more to buy for order #" + o.id + ". " + way;
        if (lack == null) return Lot.no(none);
        if (!lack.blockers().isEmpty()) return Lot.no(String.join(". ", new java.util.LinkedHashSet<>(lack.blockers())) + ". Nothing was bought.");
        Map<Item, Supplies.Offer> buy = new LinkedHashMap<>();
        Map<Item, Integer> count = new LinkedHashMap<>();
        java.util.List<String> not = new java.util.ArrayList<>();
        for (var e : lack.missing().entrySet()) {
            if (Prices.idOf(e.getKey()).equals(o.item)) continue;
            Supplies.Offer f = Supplies.offerFor(p, o.owner, o, e.getKey(), e.getValue());
            if (f == null) not.add(Supplies.source(s, e.getKey()));
            else { buy.put(e.getKey(), f); count.put(e.getKey(), e.getValue()); }
        }
        if (lack.insert() > 0) {
            Item tip = Supplies.insert(p, o.owner, lack.insert());
            if (tip == null) not.add("No shop sells you the cutting insert the order needs.");
            else { count.merge(tip, 1, Integer::sum); buy.put(tip, Supplies.offer(p, o.owner, tip, count.get(tip))); }
        }
        String todo = needs.todo(lack);
        if (!todo.isEmpty()) not.add(todo);
        String cannot = String.join(" ", not);
        if (buy.isEmpty()) return Lot.no(!cannot.isEmpty() ? "Nothing to buy. " + cannot : needs.melts().containsKey(o.id)
                ? "Nothing more to buy: your Crystal Grower melts the " + needs.melts().get(o.id) + " Metallurgical Silicon that is still missing." + (way.isEmpty() ? "" : " " + way) : none);
        if (lack.chest() == null) return Lot.no("Put a chest next to the machines, so the parts have somewhere to go.");
        return lot(account, buy, count, cannot, lack, sh);
    }

    private static Lot lot(String account, Map<Item, Supplies.Offer> buy, Map<Item, Integer> count, String cannot, OrderManager.Lack lack, OrderManager.Shortage sh) {
        long cost = 0;
        StringBuilder what = new StringBuilder();
        for (var e : buy.entrySet()) {
            cost += e.getValue().price();
            what.append(what.isEmpty() ? "" : ", ").append(count.get(e.getKey())).append("x ").append(Prices.nice(Prices.idOf(e.getKey())));
            if (e.getValue().sup().equals(Supplies.IMPORT)) what.append(" (import)");
        }
        return new Lot(null, account, buy, count, cannot, what.toString(), cost, lack, sh);
    }

    /** As much of it as this much money buys; what is left over is named in cannot. */
    private static Lot within(ServerPlayer p, Order o, Lot l, long max) {
        Map<Item, Supplies.Offer> buy = new LinkedHashMap<>();
        Map<Item, Integer> count = new LinkedHashMap<>();
        java.util.List<String> later = new java.util.ArrayList<>();
        long room = max;
        for (var e : l.buy.entrySet()) {
            int want = l.count.get(e.getKey()), n = e.getValue().price() <= room ? want : Supplies.fitsFor(p, o.owner, o, e.getKey(), want, room);
            if (n > 0) {
                Supplies.Offer f = n == want ? e.getValue() : Supplies.offerFor(p, o.owner, o, e.getKey(), n);
                buy.put(e.getKey(), f); count.put(e.getKey(), n);
                room -= f.price();
            }
            if (n < want) later.add((want - n) + "x " + Prices.nice(Prices.idOf(e.getKey())));
        }
        return lot(l.account, buy, count, "Today's amount is used up, still to buy: " + String.join(", ", later) + "." + (l.cannot.isEmpty() ? "" : " " + l.cannot), l.lack, l.sh);
    }

    /** 040 parity: what an automatic purchase paid (0 = nothing), and why it stopped. */
    public record Auto(long paid, String why) {}

    /** 043 chain: what all this order lacks costs (paid), or why nothing can be bought. */
    public static Auto cost(ServerPlayer p, Order o) {
        Lot l = lot(p, o, true);
        return l.said != null ? new Auto(0, l.said.text()) : new Auto(l.cost, l.cannot);
    }

    /** Buys what this order lacks without asking, as much of it as max pays for. */
    public static Auto auto(ServerPlayer p, Order o, long max) {
        Lot l = lot(p, o, true);
        if (l.said != null) return new Auto(0, l.said.text());
        if (l.cost > max) {
            l = within(p, o, l, max);
            if (l.buy.isEmpty()) return new Auto(0, l.cannot);   // names all that is left
        }
        Said said = pay(p, o, l);
        return new Auto(said.ok() ? l.cost : 0, said.ok() ? l.cannot : said.text());
    }

    public static Said press(ServerPlayer p, Order o) {
        Lot l = lot(p, o, false);
        if (l.said != null) return l.said;
        long cost = l.cost;
        String what = l.what, cannot = l.cannot;
        long now = Bank.now(p.server);
        Quote q = ASKED.get(p.getUUID());
        if (q == null || q.order != o.id || q.until < now || q.until > now + GOOD_FOR || cost > q.price) {
            ASKED.put(p.getUUID(), new Quote(o.id, cost, now + GOOD_FOR));
            return new Said(true, what + ": " + Money.fmt(cost) + ". Press Pay to buy." + (what.contains("(import)") ? " Import: no shop has it for you today, so it costs more. Imported parts are for building things, orders do not take them as they are." : "") + (cannot.isEmpty() ? "" : " This is not all the order needs. " + cannot));
        }
        ASKED.remove(p.getUUID());
        return pay(p, o, l);
    }

    private static Said pay(ServerPlayer p, Order o, Lot l) {
        var s = p.server;
        SupplyData data = SupplyData.get(s);
        String account = l.account, what = l.what, cannot = l.cannot;
        long cost = l.cost, now = Bank.now(s);
        net.indcomplex.economy.ContractBoard.Contract contract = o.contractId >= 0 ? net.indcomplex.economy.ContractBoard.get(s).find(o.contractId) : null;
        for (var e : l.buy.entrySet()) {
            if (e.getValue().sup().equals(Supplies.PARTS_DESK)) {
                String id = Prices.idOf(e.getKey());
                int need = l.count.get(e.getKey());
                if (contract == null || net.indcomplex.defense.industry.PartsDesk.remaining(s, contract, id) < need) {
                    return new Said(false, "Parts Desk quota changed for " + Prices.nice(id) + ". Press again for an updated quote.");
                }
            }
        }
        if (!Crew.debit(s, account, cost, "Parts for order #" + o.id)) return new Said(false, "The account can't pay " + Money.fmt(cost) + ". Nothing was bought.");
        SupplyData.Account a = data.of(account);
        a.paid.merge(o.id, cost, Long::sum);
        for (var e : l.buy.entrySet()) {
            String id = Prices.idOf(e.getKey());
            int qty = l.count.get(e.getKey());
            boolean desk = e.getValue().sup().equals(Supplies.PARTS_DESK);
            if (desk && contract != null) net.indcomplex.defense.industry.PartsDesk.consume(s, contract, id, qty);
            SupplyData.Parcel x = new SupplyData.Parcel();
            x.account = account; x.owner = o.owner; x.item = id; x.count = qty; x.arrive = now + Supplies.LEAD;
            x.pos = l.lack.chest().asLong(); x.dim = l.sh.level().dimension().location().toString();
            x.imported = e.getValue().sup().equals(Supplies.IMPORT) || desk;
            data.parcels.add(x);
            SupplyData.Bought b = new SupplyData.Bought();
            b.item = id; b.shop = e.getValue().shop(); b.count = x.count; b.order = o.id; b.price = e.getValue().price(); b.arrive = x.arrive;
            SupplyData.add(a, b);
        }
        data.setDirty();
        String eta = Supplies.LEAD < 1200 ? Math.max(5, Supplies.LEAD / 20) + " seconds." : ((Supplies.LEAD + 1199) / 1200) + " minutes.";
        return new Said(true, "Bought " + what + " for " + Money.fmt(cost) + ". They reach your supply chest in about " + eta + (cannot.isEmpty() ? "" : " Still open: " + cannot));
    }
}
