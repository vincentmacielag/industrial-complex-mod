/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.clients;

import net.indcomplex.business.Business;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.OrderSlots;
import net.indcomplex.economy.Prices;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class ClientOrders {
    private ClientOrders() {}

    public static final String[] LEVELS = {"New", "Known", "Regular", "Preferred", "Partner"};
    /** Trust needed: two deliveries to Known (the first direct order), twelve to Partner. */
    static final int[] NEED = {0, 20, 40, 70, 120};
    static final int[] BONUS = {0, 2, 4, 6, 8};
    /** Direct orders one seller may run at once, by the best level they have with anyone. */
    static final int[] LIMIT = {0, 2, 3, 4, 5};
    static final int DELIVERED = 10, MISSED = 25, CANCELLED = 10;
    static final int OPEN = 18;
    static final long COOL = 18_000, OFFER_TIME = 2 * ContractBoard.DAY;

    // direct order units by size class (chips, parts, computers, servers) and level 1..4
    private static final int[][][] UNITS = {
            {{48, 96}, {96, 192}, {160, 320}, {300, 600}},
            {{24, 36}, {36, 72}, {60, 120}, {100, 240}},
            {{12, 24}, {24, 36}, {36, 48}, {48, 80}},
            {{4, 8}, {8, 12}, {12, 18}, {18, 30}}};
    private static final double[] HOURS = {1, 2, 3, 5};   // of one line's work, at most
    private static final long[] WORTH = {150_000, 400_000, 900_000, 2_000_000};

    public static int level(int trust) {
        int l = 0;
        while (l + 1 < NEED.length && trust >= NEED[l + 1]) l++;
        return l;
    }
    static String k(String seller, String customer) { return seller + "|" + customer; }
    public static int trust(ClientData d, String seller, String customer) { return d.trust.getOrDefault(k(seller, customer), 0); }

    static void change(ClientData d, String seller, String customer, int by) {
        d.trust.put(k(seller, customer), Math.max(0, Math.min(1000, trust(d, seller, customer) + by)));
        d.setDirty();
    }

    /** The company the player sells as, else the player. Remembered for deliveries that arrive while they are away. */
    public static String seller(ServerPlayer p) {
        String biz = Business.payerOf(p);
        String s = biz.isEmpty() ? p.getUUID().toString() : "biz:" + biz;
        ClientData d = ClientData.get(p.server);
        if (!s.equals(d.sellers.put(p.getUUID(), s))) d.setDirty();
        return s;
    }
    static String seller(MinecraftServer s, UUID u) {
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        return p != null ? seller(p) : ClientData.get(s).sellers.getOrDefault(u, u.toString());
    }

    /** "" = this player can make it, else what is missing. p == null: can anybody. */
    public static String need(MinecraftServer s, ServerPlayer p, String item) { return OrderSlots.needFor(s, p, item); }

    // ---- making orders ----

    static long ticksFor(String item, int qty) {
        return Math.max(72_000, lineTicks(item, qty) + 36_000);
    }
    private static long lineTicks(String item, int qty) { return (long) (qty * ClientMath.bottleneck(item) * 2 * 20); }

    /** The time one more order gets: its own, plus the machine time the seller still owes on running customer orders. */
    static long deadline(MinecraftServer s, String seller, String item, int qty) {
        ContractBoard b = ContractBoard.get(s);
        long owed = 0;
        for (var e : ClientData.get(s).runs.entrySet()) {
            var c = e.getValue().seller.equals(seller) ? b.find(e.getKey()) : null;
            if (c != null && c.state == ContractBoard.S_AWARDED) owed += lineTicks(c.item, c.qty);
        }
        return ticksFor(item, qty) + owed;
    }

    /** A customer's open order that was just won: its time counts from now and fits its size. Returns the ticks given. */
    public static long won(MinecraftServer s, ContractBoard.Contract c) {
        long ticks = deadline(s, seller(s, c.winner), c.item, c.qty);
        c.deliverBy = Bank.now(s) + ticks;
        return ticks;
    }

    private static int cap(String item, int want, double unit, double hours, long worth) {
        double byTime = hours * 3600 / Math.max(0.1, ClientMath.bottleneck(item));
        int crate = 27 * ClientMath.item(item).getDefaultMaxStackSize();   // one shipping crate holds it
        return (int) Math.max(1, Math.min(Math.min(want, crate), Math.min(byTime, worth / Math.max(1, unit))));
    }

    private static int units(Random r, String item, int level, double unit) {
        int[] range = UNITS[Customers.size(item.substring(11))][level - 1];
        return cap(item, range[0] + r.nextInt(range[1] - range[0] + 1), unit, HOURS[level - 1], WORTH[level - 1]);
    }

    private static ContractBoard.Contract contract(MinecraftServer s, ContractBoard b, String customer, String item, int qty, long price, long now) {
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++;
        c.kind = ContractBoard.BID; c.item = item; c.issuer = customer; c.qty = qty;
        c.minGrade = FabMade.item(item) ? FabMade.MIN_GRADE : -1;
        c.tier = price < 15_000 ? 0 : price < 80_000 ? 1 : price < 300_000 ? 2 : 3;
        c.budget = price;
        c.closeAt = now + ContractBoard.DAY;
        c.deliverBy = c.closeAt + ticksFor(item, qty);
        b.contracts.add(c);
        b.setDirty();
        return c;
    }

    /** Keeps OPEN customer orders on the board for anyone to bid on, a third of them small ones a new fab can start on. */
    public static int fill(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        long now = Bank.now(s), day = now / ContractBoard.DAY;
        Map<String, Integer> byItem = new HashMap<>(), byCustomer = new HashMap<>();
        int open = 0, small = 0;
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && Customers.is(c.issuer)) {
            open++;
            if (c.tier == 0) small++;
            byItem.merge(c.item, 1, Integer::sum);
            byCustomer.merge(c.issuer, 1, Integer::sum);
        }
        Random r = new Random(s.overworld().getSeed() * 57 + now + b.nextId);
        int made = 0;
        int room = OPEN + (net.indcomplex.goods.Goods.on() ? 4 : 0);
        for (int guard = 0; open < room && guard < 200; guard++) {
            boolean little = small < OPEN / 3;
            List<String> ids = new ArrayList<>(Customers.ALL.keySet());
            Collections.shuffle(ids, r);
            ids.sort(Comparator.comparingInt(id -> byCustomer.getOrDefault(id, 0)));
            List<String> goods = new ArrayList<>();
            String customer = null;
            for (String id : ids) {
                goods = new ArrayList<>(Customers.goods(id));
                if (little) goods.removeIf(g -> Customers.size(g.substring(11)) > 1 || Prices.base(g) > 1200);
                goods.removeIf(g -> byItem.containsKey(g));
                if (!goods.isEmpty()) { customer = id; break; }
            }
            if (customer == null) break;
            String item = goods.get(r.nextInt(goods.size()));
            double unit = ClientMath.stdUnit(item, day, FabMade.item(item));
            int[][] u = UNITS[Customers.size(item.substring(11))];
            int qty = little ? cap(item, u[0][0] / 3 + r.nextInt(u[0][0] / 3 + 2), unit, 0.5, 14_000)
                    : cap(item, u[2][0] + r.nextInt(u[3][1] - u[2][0] + 1), unit, 3, 900_000);
            long price = Math.max(100, Math.round(unit * qty * (1.0 + 0.05 * r.nextDouble()) / 10) * 10);
            var c = contract(s, b, customer, item, qty, price, now);
            open++; made++;
            if (c.tier == 0) small++;
            byItem.merge(item, 1, Integer::sum);
            byCustomer.merge(customer, 1, Integer::sum);
        }
        return made;
    }

    /** For the check's table: offered quantities, open orders first, then direct orders from Known to Partner. */
    static String sizes(String item, long day) {
        double unit = ClientMath.stdUnit(item, day, FabMade.item(item));
        int[][] u = UNITS[Customers.size(item.substring(11))];
        StringBuilder out = new StringBuilder("open " + cap(item, u[2][0], unit, 3, 900_000) + "-" + cap(item, u[3][1], unit, 3, 900_000));
        for (int l = 0; l < 4; l++) out.append(" | ").append(cap(item, u[l][0], unit, HOURS[l], WORTH[l])).append("-").append(cap(item, u[l][1], unit, HOURS[l], WORTH[l]));
        return out.toString();
    }

    // ---- direct orders ----

    public static int running(ClientData d, String seller) {
        int n = 0;
        for (var r : d.runs.values()) if (r.direct && r.seller.equals(seller)) n++;
        return n;
    }
    static boolean runningWith(ClientData d, String seller, String customer) {
        for (var r : d.runs.values()) if (r.direct && r.seller.equals(seller) && r.customer.equals(customer)) return true;
        return false;
    }
    public static int limit(ClientData d, String seller) {
        int best = 0;
        for (String id : Customers.ALL.keySet()) best = Math.max(best, level(trust(d, seller, id)));
        return LIMIT[best];
    }

    /** The offer this customer holds for the seller, made now if one is due; null = none. Goods the player can make go first. */
    public static ClientData.Offer offer(MinecraftServer s, ServerPlayer p, String seller, String customer) {
        ClientData d = ClientData.get(s);
        String key = k(seller, customer);
        long now = Bank.now(s);
        int level = level(trust(d, seller, customer));
        ClientData.Offer o = d.offers.get(key);
        if (o != null && (level == 0 || now >= o.expires || !Prices.priced(o.item))) { d.offers.remove(key); d.setDirty(); o = null; }
        if (o != null) return o;
        if (level == 0 || now < d.cool.getOrDefault(key, 0L) || runningWith(d, seller, customer)) return null;
        List<String> goods = Customers.goods(customer);
        if (goods.isEmpty()) return null;
        int nth = d.made.merge(key, 1, Integer::sum);
        Random r = new Random(s.overworld().getSeed() ^ key.hashCode() * 31L + nth);
        List<String> can = new ArrayList<>(goods);
        can.removeIf(g -> !need(s, p, g).isEmpty());
        List<String> from = can.isEmpty() ? goods : can;
        o = new ClientData.Offer();
        o.item = from.get(r.nextInt(from.size()));
        double unit = ClientMath.stdUnit(o.item, now / ContractBoard.DAY, FabMade.item(o.item));
        o.qty = units(r, o.item, level, unit);
        if (level >= 3 && nth % 2 == 0) {   // a standing deal: the same goods again and again, half the size each time
            o.rounds = level == 4 ? 8 : 4;
            o.qty = Math.max(1, o.qty / 2);
        }
        o.price = Math.max(10, Math.round(unit * o.qty / 10) * 10);
        o.expires = now + OFFER_TIME;
        d.offers.put(key, o);
        d.setDirty();
        return o;
    }

    /** null = accepted. The contract is a normal awarded one, so shipping, robots and managers handle it. */
    public static String accept(MinecraftServer s, ServerPlayer p, String seller, UUID who, String name, String customer) {
        if (!Clients.on()) return "Customer orders are switched off.";
        if (!Customers.is(customer)) return "No such customer.";
        ClientData d = ClientData.get(s);
        ClientData.Offer o = offer(s, p, seller, customer);
        if (o == null) return "They have no order for you right now.";
        if (running(d, seller) >= limit(d, seller)) return "You already run " + limit(d, seller) + " direct orders. Finish one first.";
        String need = need(s, p, o.item);
        if (!need.isEmpty()) return need + ".";
        take(s, ContractBoard.get(s), d, seller, who, customer).winnerName = name;
        return null;
    }

    /** The offer becomes a contract; every check is the caller's. */
    static ContractBoard.Contract take(MinecraftServer s, ContractBoard b, ClientData d, String seller, UUID who, String customer) {
        ClientData.Offer o = d.offers.remove(k(seller, customer));
        d.cool.put(k(seller, customer), Bank.now(s) + COOL);
        return award(s, b, d, seller, who, "A player", customer, o.item, o.qty, o.price, 1, o.rounds);
    }

    private static ContractBoard.Contract award(MinecraftServer s, ContractBoard b, ClientData d, String seller, UUID who, String name,
                                                String customer, String item, int qty, long price, int round, int rounds) {
        long now = Bank.now(s);
        var c = contract(s, b, customer, item, qty, price, now);
        c.state = ContractBoard.S_AWARDED; c.winner = who; c.winnerName = name; c.winBid = price;
        c.closeAt = now;
        c.deliverBy = now + deadline(s, seller, item, qty);
        ClientData.Run r = new ClientData.Run();
        r.seller = seller; r.customer = customer; r.who = who; r.direct = true; r.round = round; r.rounds = rounds; r.price = price;
        d.runs.put(c.id, r);
        if (seller.startsWith("biz:")) mark(s, c.id, r, "b:" + seller.substring(4), false);   // the company is paid, whoever hands it in
        d.setDirty();
        net.indcomplex.chain.ChainNet.autoStart(s, c);
        return c;
    }

    static void mark(MinecraftServer s, int cid, ClientData.Run r, String account, boolean managed) {
        r.account = account; r.managed = managed;
        var m = net.indcomplex.manage.ManageData.get(s);
        m.contracts.put(cid, account);
        if (managed) m.own.remove(cid); else m.own.add(cid);
        m.setDirty();
        ClientData.get(s).setDirty();
    }

    /** null = dropped. Free for a standing deal before its first delivery, else it costs a little trust. */
    public static String cancel(MinecraftServer s, UUID who, int cid) {
        ClientData d = ClientData.get(s);
        ContractBoard b = ContractBoard.get(s);
        ContractBoard.Contract c = b.find(cid);
        ClientData.Run r = d.runs.get(cid);
        if (c == null || r == null || !r.direct || !who.equals(r.who) || c.state != ContractBoard.S_AWARDED) return "That is not a direct order of yours.";
        if (net.indcomplex.ship.Ship.inTransit(s, cid)) return "Its goods are already on the way.";
        c.state = ContractBoard.S_EXPIRED; c.endedAt = Bank.now(s);
        b.setDirty();
        if (!(r.rounds > 1 && r.round == 1)) change(d, r.seller, r.customer, -CANCELLED);
        d.runs.remove(cid);
        d.setDirty();
        if (!r.account.isEmpty()) { var m = net.indcomplex.manage.ManageData.get(s); m.contracts.remove(cid); m.own.remove(cid); m.setDirty(); }
        return null;
    }

    // ---- what happens to them ----

    /** Money on top of the winning price: own chips (any electronics contract), trust and a finished standing deal (customers). */
    public static long extra(MinecraftServer s, ContractBoard.Contract c) {
        if (!Clients.on() || c.kind == ContractBoard.QUICK && !Customers.is(c.issuer)) return 0;
        if (!net.indcomplex.economy.ContractSections.of(c.item).equals("electronics")) return 0;
        long more = ClientMath.ownTopUp(c.item, c.qty, c.budget, c.winBid, c.own);
        if (!Customers.is(c.issuer) || c.winner == null) return more;
        ClientData d = ClientData.get(s);
        ClientData.Run r = d.runs.get(c.id);
        // bought finished in a shop and sold on: no bonus on top, or it could pay
        if (c.own < c.qty && !FabMade.item(c.item) && net.indcomplex.economy.PriceRules.cheapest(c.item, Bank.now(s) / ContractBoard.DAY) > 0) return more;
        String seller = r != null ? r.seller : seller(s, c.winner);
        more += Math.round(c.winBid * BONUS[level(trust(d, seller, c.issuer))] / 100.0);
        if (r != null && r.rounds > 1 && r.round >= r.rounds) more += Math.round(r.price * r.rounds * (r.rounds >= 8 ? 0.10 : 0.06));
        return more;
    }

    /** Watches every won customer order until it ends; safe across restarts since both sides are saved with the world. */
    public static void settle(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        ClientData d = ClientData.get(s);
        for (var c : b.contracts) if (c.state == ContractBoard.S_AWARDED && c.winner != null && Customers.is(c.issuer) && !d.runs.containsKey(c.id)) {
            ClientData.Run r = new ClientData.Run();
            r.seller = seller(s, c.winner); r.who = c.winner; r.customer = c.issuer;
            d.runs.put(c.id, r);
            d.setDirty();
        }
        for (int id : new ArrayList<>(d.runs.keySet())) {
            ContractBoard.Contract c = b.find(id);
            if (c != null && (c.state == ContractBoard.S_AWARDED || c.state == ContractBoard.S_LOADED)) continue;
            ClientData.Run r = d.runs.remove(id);
            d.setDirty();
            if (c == null) continue;
            if (c.state == ContractBoard.S_FAILED) change(d, r.seller, r.customer, -MISSED);
            if (c.state != ContractBoard.S_DONE) continue;
            int was = level(trust(d, r.seller, r.customer));
            // small open orders only get a seller to Known: trust beyond that takes real orders
            int gain = !r.direct && c.tier == 0 ? Math.max(0, Math.min(DELIVERED, NEED[1] - trust(d, r.seller, r.customer))) : DELIVERED;
            change(d, r.seller, r.customer, gain);
            d.delivered.merge(k(r.seller, r.customer), 1, Integer::sum);
            int is = level(trust(d, r.seller, r.customer));
            String who = Customers.ALL.get(r.customer).name();
            if (is > was) Bank.tell(s, r.who, who + ": you are now " + LEVELS[is] + " (+" + BONUS[is] + "% on their orders, direct orders in the Contracts tab).", true);
            if (r.direct && r.round < r.rounds && Clients.on()) {
                var n = award(s, b, d, r.seller, r.who, c.winnerName, r.customer, c.item, c.qty, r.price, r.round + 1, r.rounds);
                if (!r.account.isEmpty()) mark(s, n.id, d.runs.get(n.id), r.account, r.managed);
                Bank.tell(s, r.who, "Standing deal with " + who + ": delivery " + (r.round + 1) + " of " + r.rounds + " is contract #" + n.id
                        + " (" + n.qty + "x " + Prices.nice(n.item) + ", " + Money.fmt(n.winBid) + ").", false);
            }
        }
    }
}
