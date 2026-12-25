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

    private static Lot lot(ServerPlayer p, Order o) {
        var s = p.server;
        SupplyData data = SupplyData.get(s);
        String account = Supplies.accountOf(ManageData.get(s), data, o);
        if (Crew.role(s, account, p.getUUID()) < BizData.PARTNER) return Lot.no("Only the one who pays for this order (owner or partner) can buy its parts.");
        Map<Item, Integer> coming = new HashMap<>();
        for (SupplyData.Parcel x : data.parcels) if (x.owner.equals(o.owner)) coming.merge(Prices.item(x.item), x.count, Integer::sum);
        OrderManager.Shortage sh = OrderManager.get(s).shortage(o.owner, coming, i -> Supplies.offer(p, o.owner, i, 1) != null);
        if (sh == null) return Lot.no("Your robots, machines and chests can't be seen right now. Stand near them and press again.");
        OrderManager.Lack lack = sh.orders().stream().filter(l -> l.order() == o.id).findFirst().orElse(null);
        if (lack == null) return Lot.no("Order #" + o.id + " lacks no parts.");
        if (!lack.blockers().isEmpty()) return Lot.no(lack.blockers().get(0) + ". Nothing was bought.");
        Map<Item, Supplies.Offer> buy = new LinkedHashMap<>();
        Map<Item, Integer> count = new LinkedHashMap<>();
        String cannot = "";
        for (var e : lack.missing().entrySet()) {
            if (Prices.idOf(e.getKey()).equals(o.item)) continue;
            Supplies.Offer f = Supplies.offer(p, o.owner, e.getKey(), e.getValue());
            if (f == null) cannot = Supplies.source(s, e.getKey());
            else { buy.put(e.getKey(), f); count.put(e.getKey(), e.getValue()); }
        }
        if (buy.isEmpty()) return Lot.no(!cannot.isEmpty() ? cannot : lack.insert() > 0 ? "It needs a cutting insert: buy one and put it in a supply chest." : "Order #" + o.id + " lacks no parts.");
        if (lack.chest() == null) return Lot.no("Put a chest next to the machines, so the parts have somewhere to go.");
        long cost = 0;
        StringBuilder what = new StringBuilder();
        int named = 0;
        for (var e : buy.entrySet()) {
            cost += e.getValue().price();
            if (named++ < 3) what.append(what.isEmpty() ? "" : ", ").append(count.get(e.getKey())).append("x ").append(Prices.nice(Prices.idOf(e.getKey())));
        }
        if (named > 3) what.append(" and ").append(named - 3).append(" more");
        return new Lot(null, account, buy, count, cannot, what.toString(), cost, lack, sh);
    }

    /** 040 parity: what an automatic purchase paid (0 = nothing), and why it stopped. */
    public record Auto(long paid, String why) {}

    /** Buys what this order lacks without asking, if all of it costs no more than max. */
    public static Auto auto(ServerPlayer p, Order o, long max) {
        Lot l = lot(p, o);
        if (l.said != null) return new Auto(0, l.said.text());
        if (l.cost > max) return new Auto(0, l.what + " cost " + Money.fmt(l.cost) + ", more than is left of today's amount.");
        Said said = pay(p, o, l);
        return new Auto(said.ok() ? l.cost : 0, said.ok() ? l.cannot : said.text());
    }

    public static Said press(ServerPlayer p, Order o) {
        Lot l = lot(p, o);
        if (l.said != null) return l.said;
        long cost = l.cost;
        String what = l.what, cannot = l.cannot;
        long now = Bank.now(p.server);
        Quote q = ASKED.get(p.getUUID());
        if (q == null || q.order != o.id || q.until < now || q.until > now + GOOD_FOR || cost > q.price) {
            ASKED.put(p.getUUID(), new Quote(o.id, cost, now + GOOD_FOR));
            return new Said(true, what + ": " + Money.fmt(cost) + ". Press Pay to buy." + (cannot.isEmpty() ? "" : " " + cannot));
        }
        ASKED.remove(p.getUUID());
        return pay(p, o, l);
    }

    private static Said pay(ServerPlayer p, Order o, Lot l) {
        var s = p.server;
        SupplyData data = SupplyData.get(s);
        String account = l.account, what = l.what, cannot = l.cannot;
        long cost = l.cost, now = Bank.now(s);
        if (!Crew.debit(s, account, cost, "Parts for order #" + o.id)) return new Said(false, "The account can't pay " + Money.fmt(cost) + ". Nothing was bought.");
        SupplyData.Account a = data.of(account);
        a.paid.merge(o.id, cost, Long::sum);
        for (var e : l.buy.entrySet()) {
            String id = Prices.idOf(e.getKey());
            SupplyData.Parcel x = new SupplyData.Parcel();
            x.account = account; x.owner = o.owner; x.item = id; x.count = l.count.get(e.getKey()); x.arrive = now + Supplies.LEAD;
            x.pos = l.lack.chest().asLong(); x.dim = l.sh.level().dimension().location().toString();
            data.parcels.add(x);
            SupplyData.Bought b = new SupplyData.Bought();
            b.item = id; b.shop = e.getValue().shop(); b.count = x.count; b.order = o.id; b.price = e.getValue().price(); b.arrive = x.arrive;
            SupplyData.add(a, b);
        }
        data.setDirty();
        return new Said(true, "Bought " + what + " for " + Money.fmt(cost) + ". They reach your supply chest in about 2 minutes." + (cannot.isEmpty() ? "" : " " + cannot));
    }
}
