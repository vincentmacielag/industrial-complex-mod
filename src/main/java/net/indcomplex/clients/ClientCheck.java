/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.ContractSections;
import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** "/indc check clients": no player needed; a made-up seller, and everything it made is taken off the board again. */
final class ClientCheck {
    private ClientCheck() {}

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ContractBoard b = ContractBoard.get(s);
        ClientData d = ClientData.get(s);
        long day = Bank.now(s) / ContractBoard.DAY;
        UUID who = UUID.randomUUID();
        String seller = who.toString();
        int first = b.nextId;

        for (var c : Customers.ALL.values()) {
            List<String> goods = Customers.goods(c.id());
            if (c.id().startsWith("larkwing") || c.id().startsWith("tessaly") || c.id().startsWith("wrenfield")) {
                IndComplex.LOG.info("CHECK clients note {}: {} of {} goods exist (the rest come with the avionics package)", c.id(), goods.size(), c.goods().size());
                continue;
            }
            r.check("customer has all goods: " + c.id(), goods.size() == c.goods().size(), goods);
            if (net.indcomplex.goods.Goods.BUYERS.contains(c.id())) continue;
            for (String g : goods) r.check("in the electronics section: " + g, ContractSections.of(g).equals("electronics"));
        }

        // open orders
        ClientOrders.fill(s);
        List<ContractBoard.Contract> open = b.contracts.stream().filter(c -> c.state == ContractBoard.S_BIDDING && Customers.is(c.issuer)).toList();
        r.check("open orders on the board", open.size() >= ClientOrders.OPEN - 2, open.size());
        r.check("small ones for a new fab", open.stream().filter(c -> c.tier == 0).count() >= 3, open.stream().filter(c -> c.tier == 0).count());
        r.check("chips by the hundred", open.stream().anyMatch(c -> Customers.size(c.item.substring(11)) == 0 && c.qty >= 150),
                open.stream().map(c -> c.qty + "x " + c.item.substring(11)).toList());
        String chip = "indcomplex:processor_chip";
        r.check("locked orders say what is missing", !ClientOrders.need(s, null, chip).isEmpty(), ClientOrders.need(s, null, chip));

        // a won open order gets the time its size needs, not the usual 3 days
        var big = open.stream().filter(c -> ClientOrders.ticksFor(c.item, c.qty) > 3 * ContractBoard.DAY).findFirst().orElse(open.get(open.size() - 1));
        big.bids.put(who, 1L); big.bidderNames.put(who, "Check");
        net.indcomplex.economy.Contracts.closeNow(s, big.id);
        long left = big.deliverBy - Bank.now(s);
        r.check("a won customer order gets its own deadline", big.state == ContractBoard.S_AWARDED && left >= ClientOrders.ticksFor(big.item, big.qty), left);
        r.check("a $1 bid stays about $1 with own chips", ClientMath.ownTopUp(big.item, big.qty, big.budget, 1, big.qty) <= 20,
                ClientMath.ownTopUp(big.item, big.qty, big.budget, 1, big.qty));
        big.state = ContractBoard.S_EXPIRED;
        open = open.stream().filter(c -> c != big).toList();

        // trust and direct orders
        String cust = "pebblewave_mobile";
        r.check("no direct order for a new seller", ClientOrders.offer(s, null, seller, cust) == null);
        for (int i = 0; i < 2; i++) {
            var c = open.get(i);
            c.issuer = cust; c.state = ContractBoard.S_AWARDED; c.winner = who; c.winBid = c.budget; c.deliverBy = Bank.now(s) + 100_000;
            ClientOrders.settle(s);
            c.state = ContractBoard.S_DONE; c.endedAt = Bank.now(s);
            ClientOrders.settle(s);
        }
        r.check("two deliveries make a seller Known", ClientOrders.level(ClientOrders.trust(d, seller, cust)) == 1, ClientOrders.trust(d, seller, cust));
        var o = ClientOrders.offer(s, null, seller, cust);
        if (!r.check("Known gets a direct offer", o != null)) { clean(s, b, d, seller, first, open); r.done(); return; }
        int knownQty = o.qty;
        // the test world has no machines: the accept path is run through award's public door only when something can be made
        String err = ClientOrders.accept(s, null, seller, who, "Check", cust);
        r.check("accept is refused without the machine", err != null, err);
        d.offers.get(ClientOrders.k(seller, cust)).rounds = 4;
        var run = direct(s, b, d, seller, who, cust);
        r.check("an accepted order is an awarded contract", run != null && run.state == ContractBoard.S_AWARDED && run.winner.equals(who));

        // restart in between
        ClientData d2 = ClientData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        ContractBoard b2 = ContractBoard.load(b.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("trust survives a restart", ClientOrders.trust(d2, seller, cust) == ClientOrders.trust(d, seller, cust));
        r.check("the running order survives a restart", d2.runs.containsKey(run.id) && b2.find(run.id) != null && b2.find(run.id).state == ContractBoard.S_AWARDED
                && b2.find(run.id).winBid == run.winBid && d2.runs.get(run.id).rounds == 4);
        run.own = run.qty;
        r.check("own count survives a restart", ContractBoard.load(b.save(new CompoundTag(), s.registryAccess()), s.registryAccess()).find(run.id).own == run.qty);

        // deliver: trust up, the deal goes on
        int before = ClientOrders.trust(d, seller, cust), had = d.runs.size();
        run.state = ContractBoard.S_DONE; run.endedAt = Bank.now(s);
        ClientOrders.settle(s);
        ClientOrders.settle(s);
        r.check("a delivery raises trust once", ClientOrders.trust(d, seller, cust) == before + ClientOrders.DELIVERED);
        var next = d.runs.entrySet().stream().filter(e -> e.getValue().seller.equals(seller)).findFirst().orElse(null);
        r.check("a standing deal sends the next delivery once", d.runs.size() == had && next != null && next.getValue().round == 2);
        before = ClientOrders.trust(d, seller, cust);
        if (next != null) { var c = b.find(next.getKey()); c.state = ContractBoard.S_FAILED; c.endedAt = Bank.now(s); ClientOrders.settle(s); }
        r.check("a missed delivery lowers trust", ClientOrders.trust(d, seller, cust) == Math.max(0, before - ClientOrders.MISSED), ClientOrders.trust(d, seller, cust));
        ClientOrders.change(d, seller, cust, 100);
        d.offers.remove(ClientOrders.k(seller, cust));
        d.cool.remove(ClientOrders.k(seller, cust));
        var next4 = ClientOrders.offer(s, null, seller, cust);
        if (next4 != null) next4.rounds = 1;   // a one-off: dropping it costs trust
        var one = direct(s, b, d, seller, who, cust);
        before = ClientOrders.trust(d, seller, cust);
        r.check("cancel works once", one != null && ClientOrders.cancel(s, who, one.id) == null && ClientOrders.cancel(s, who, one.id) != null
                && ClientOrders.trust(d, seller, cust) == before - ClientOrders.CANCELLED);

        // size grows with trust, same goods
        List<String> sizes = new ArrayList<>();
        int[] total = new int[5];
        for (int level = 1; level <= 4; level++) {
            d.trust.put(ClientOrders.k(seller, cust), ClientOrders.NEED[level]);
            for (int i = 0; i < 12; i++) {
                d.offers.remove(ClientOrders.k(seller, cust));
                d.cool.remove(ClientOrders.k(seller, cust));
                var x = ClientOrders.offer(s, null, seller, cust);
                if (x != null) total[level] += x.qty * x.rounds / 12;
            }
            sizes.add(ClientOrders.LEVELS[level] + " " + total[level]);
        }
        r.check("orders grow with trust", total[2] > total[1] && total[4] > total[2], sizes + ", first was " + knownQty);
        r.check("more direct orders at higher levels", ClientOrders.limit(d, seller) == 5, ClientOrders.limit(d, seller));

        // pay
        for (String id : new String[]{chip, "indcomplex:logic_chip", "indcomplex:laptop", "indcomplex:ai_server"}) {
            if (!Prices.priced(id)) continue;
            long std = Math.round(ClientMath.stdUnit(id, day, FabMade.item(id)) * 100), list = Prices.base(id);
            long own = std + ClientMath.ownTopUp(id, 100, std, std, 100), bought = std + ClientMath.ownTopUp(id, 100, std, std, 0);
            r.check("own chips pay 2 to 2.5 times list: " + id, own >= 200 * list && own <= 250 * list, own / 100.0 / list);
            r.check("bought parts pay no more than own: " + id, bought <= own && bought == std, bought / 100.0 / list);
        }
        // the job index and the kept costs answer exactly as the old scan and a fresh working out do
        for (long on : new long[]{day, day + 1, day}) {
            List<String> differs = ClientMath.audit(on);
            r.check("kept job, cost and machine time answers match, day " + on, differs.isEmpty(), differs.size() + " differ: " + differs.stream().limit(5).toList());
        }
        // no loop: whatever shop parts can build is held to what those parts cost
        Set<String> all = new LinkedHashSet<>();
        for (String id : Customers.ALL.keySet()) all.addAll(Customers.goods(id));
        for (String id : all) {
            Double cost = ClientMath.shopCost(id, day);
            double list = Prices.base(id), unit = ClientMath.stdUnit(id, day, FabMade.item(id));
            if (cost != null && !FabMade.item(id) && ClientMath.machineMade(id) && net.indcomplex.economy.PriceRules.cheapest(id, day) <= 0)
                r.check("shop parts earn no more than the honest rate: " + id, unit <= Math.max(ClientMath.FLOOR * list, ClientMath.honestUnit(id, cost)) + 1, "pay " + unit + " parts " + cost);
        }
        for (String id : all) {
            long shop = net.indcomplex.economy.PriceRules.cheapest(id, day);
            if (shop <= 0 || FabMade.item(id)) continue;
            double most = ClientMath.stdUnit(id, day, false) * 1.05;   // 5 %: the spread on open orders
            r.check("a shop-bought one cannot be sold on at a gain: " + id, most <= shop, "pays " + most + " shop " + shop + " list " + Prices.base(id));
            IndComplex.LOG.info("CHECK clients note shop {}: list {} shop {} customer pays {}", id.substring(11), Prices.base(id), shop, Math.round(ClientMath.stdUnit(id, day, false)));
        }
        // the own-chips mark
        ItemStack mine = new ItemStack(ClientMath.item(chip));
        mine.set(Machines.GRADE.get(), FabMade.MADE);
        ItemStack bought = new ItemStack(ClientMath.item(chip));
        ItemStack sink = new ItemStack(ClientMath.item("indcomplex:heat_sink"));
        r.check("own chip marks the goods", ClientMath.ownFrom(List.of(mine, sink)));
        r.check("a bought chip beside it does not", !ClientMath.ownFrom(List.of(mine, bought)) && !ClientMath.ownFrom(List.of(bought, sink)));
        r.check("no chip, no mark", !ClientMath.ownFrom(List.of(sink)));

        // tables for the report: rise on the ordinary board, offered sizes, and what one machine of each kind earns an hour
        int raised = 0, seen = 0;
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString();
            if (!id.startsWith("indcomplex:") || !Prices.priced(id) || !ContractSections.of(id).equals("electronics")) continue;
            long was = Math.round(1.625 * Prices.base(id) * 100), now = ClientMath.boosted(was, id, 100, FabMade.item(id), day);
            if (net.indcomplex.economy.PriceRules.cheapest(id, day) <= 0) {   // a shop sells the others finished: they are held
                seen++;
                if (now >= was * 1.4) raised++;
            }
            IndComplex.LOG.info("CHECK clients raise | {} | list {} | shop {} | x{}", id.substring(11), Prices.base(id),
                    net.indcomplex.economy.PriceRules.cheapest(id, day), Math.round(100.0 * now / was) / 100.0);
        }
        r.check("most goods no shop sells finished pay 1.4 to 1.5 times what they did", raised * 3 >= seen * 2, raised + " of " + seen);
        for (String id : all) {
            double std = ClientMath.stdUnit(id, day, FabMade.item(id)), unit = Math.max(std, ClientMath.OWN * Prices.base(id)) * 1.05;
            double cost = ClientMath.materials(id), secs = ClientMath.bottleneck(id);
            IndComplex.LOG.info("CHECK clients sizes | {} | {}", id.substring(11), ClientOrders.sizes(id, day));
            if (!ClientMath.machineMade(id)) continue;
            IndComplex.LOG.info("CHECK clients table | {} | list {} | own pays {} | bought pays {} | materials {} | {} per hour | own ${} per hour", id.substring(11),
                    Prices.base(id), Math.round(unit), Math.round(std), Math.round(cost), Math.round(3600 / secs), Math.round((unit - cost) * 3600 / secs));
        }
        clean(s, b, d, seller, first, open);
        r.done();
    }

    /** An accepted order without the machines the test world does not have. */
    private static ContractBoard.Contract direct(MinecraftServer s, ContractBoard b, ClientData d, String seller, UUID who, String cust) {
        d.cool.remove(ClientOrders.k(seller, cust));
        var o = ClientOrders.offer(s, null, seller, cust);
        return o == null ? null : ClientOrders.take(s, b, d, seller, who, cust);
    }

    private static void clean(MinecraftServer s, ContractBoard b, ClientData d, String seller, int first, List<ContractBoard.Contract> open) {
        d.runs.values().removeIf(r -> r.seller.equals(seller));
        for (var m : List.of(d.trust, d.delivered, d.made)) m.keySet().removeIf(k -> k.startsWith(seller));
        d.cool.keySet().removeIf(k -> k.startsWith(seller));
        d.offers.keySet().removeIf(k -> k.startsWith(seller));
        b.contracts.removeIf(c -> c.id >= first || open.contains(c));
        b.setDirty();
        d.setDirty();
    }
}
