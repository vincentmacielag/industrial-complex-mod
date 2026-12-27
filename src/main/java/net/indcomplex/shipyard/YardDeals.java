/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Diplo;
import net.indcomplex.factions.Nation;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.property.Claim;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 043 yard: warships ordered by countries. An order is a normal entry of the contract board (awarded at once, launchOnly), so saving, the time limit and the
 * lists that show won orders are the ones that exist. Added here: signing, the payment in steps, giving up, and the handing over.
 * Every payment is "what is due by now minus what was paid", so no restart or repeated call pays twice.
 */
public final class YardDeals {
    private YardDeals() {}
    public static final int DAYS = 30;

    public record Offer(Warships.Ship ship, String nation, long pay) {}

    // ------------------------------------------------------------------ who, where
    /** The account a dock works for: its company, else its owner, else this person. */
    static String account(ServerLevel lv, DockDef d, ServerPlayer p) {
        String biz = DockStaff.bizOf(lv, d.id);
        if (!biz.isEmpty()) return "b:" + biz;
        Claim c = DockBuilder.claimOf(lv, d);
        return "p:" + (c != null && c.owner != null ? c.owner : p.getUUID());
    }
    static String accountOf(MinecraftServer s, ContractBoard.Contract c) { return ManageData.get(s).contracts.getOrDefault(c.id, "p:" + c.winner); }
    static boolean ours(ContractBoard.Contract c) { return c.launchOnly && c.issuer.startsWith("navy_"); }
    static String name(ContractBoard.Contract c) { ShipTypes.Type t = ShipTypes.get(type(c)); return t == null ? Prices.nice(c.item) : t.label(); }
    static String type(ContractBoard.Contract c) { return c.item.substring(c.item.indexOf(':') + 1); }

    /** Signed and not finished, for this account. */
    static List<ContractBoard.Contract> open(MinecraftServer s, String account) {
        List<ContractBoard.Contract> l = new ArrayList<>();
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts) if (ours(c) && c.state == ContractBoard.S_AWARDED && accountOf(s, c).equals(account)) l.add(c);
        return l;
    }
    /** The order the ship on this slip is built for, or null. */
    static ContractBoard.Contract deal(MinecraftServer s, DockData.State st) {
        if (st.deal == 0) return null;
        ContractBoard.Contract c = ContractBoard.get(s).find(st.deal);
        return c != null && c.state == ContractBoard.S_AWARDED && ours(c) && type(c).equals(st.ship) ? c : null;
    }
    static boolean taken(ServerLevel lv, int cid) { return DockData.get(lv).docks.values().stream().anyMatch(x -> x.deal == cid && !x.ship.isEmpty()); }

    // ------------------------------------------------------------------ offers
    static String refusal(ServerPlayer p, String nation) {
        String n = Nation.shortName(nation);
        if (Diplo.sanctionedBy(p, nation) != null) return n + " has sanctions on you and signs nothing.";
        int v = Hooks.standing.get(p, nation);
        return v < 0 ? n + " does not deal with you: your standing there is " + v + " and must be 0 or better." : null;
    }

    /** What countries order today: the first country of each ship always, two of the others in turn (they change every second game day). */
    static List<Offer> offers(MinecraftServer s, String account) {
        List<Offer> out = new ArrayList<>();
        if (!Warships.on()) return out;
        long now = Bank.now(s), turn = now / ContractBoard.DAY / 2;
        for (Warships.Ship w : Warships.ALL.values()) {
            List<String> who = new ArrayList<>(w.buyers().keySet()), today = new ArrayList<>(List.of(who.remove(0)));
            for (int i = 0; i < 2 && i < who.size(); i++) today.add(who.get((int) ((turn + i) % who.size())));
            for (String n : today) {
                if (Nation.get(n) == null) continue;
                boolean busy = ContractBoard.get(s).contracts.stream().anyMatch(c -> ours(c) && type(c).equals(w.id()) && c.issuer.equals(Warships.navy(n)) && accountOf(s, c).equals(account)
                        && (c.state == ContractBoard.S_AWARDED || now - c.endedAt < ContractBoard.DAY));
                if (!busy) out.add(new Offer(w, n, w.pay(n)));
            }
        }
        return out;
    }

    /** Id of the contract created by the last successful {@link #sign}, so the caller can open its supply chain directly. */
    static int lastSignedId;

    /** Signs for this account. null = signed, else why not. docks = the account's shipyards. */
    static String sign(ServerPlayer p, String account, List<String> docks, String ship, String nation) {
        MinecraftServer s = p.server;
        lastSignedId = 0;
        if (!Warships.on()) return ShipTypes.OFF;
        Offer o = offers(s, account).stream().filter(x -> x.ship().id().equals(ship) && x.nation().equals(nation)).findFirst().orElse(null);
        if (o == null) return "That order is gone.";
        String no = refusal(p, nation);
        if (no != null) return no;
        long owed = owed(s, p.getUUID());
        if (owed > 0) return "You still owe " + Money.fmt(owed) + " from a ship order that was given up. Pay it off above first.";
        ShipTypes.Type t = ShipTypes.get(ship);
        List<String> fitting = docks.stream().filter(x -> ShipTypes.fits(t, DockDef.get(x))).toList();
        if (fitting.isEmpty()) return "She needs a " + t.minSize() + " shipyard or larger. You have none.";
        if (Warships.isSub(ship)) {
            int reqBloc = Warships.subBloc(ship);
            ServerLevel ow = s.overworld();
            DockData dd = DockData.get(ow);
            net.indcomplex.turnkey.yard.CoastalYardData cyd = net.indcomplex.turnkey.yard.CoastalYardData.get(ow);
            boolean anyCompat = false;
            for (String id : fitting) {
                int bloc = dd.st(id).subBloc;
                if (bloc == 0) {
                    var ce = cyd.yards.get(id);
                    if (ce != null) bloc = ce.subBloc;
                }
                if (bloc == 0 || bloc == reqBloc) { anyCompat = true; break; }
            }
            if (!anyCompat) {
                return "Your large shipyards are locked to " + (reqBloc > 0 ? "Eastern" : "Western") + " submarines only. You cannot sign an opposing-bloc submarine order.";
            }
        }
        if (open(s, account).size() >= docks.size()) return "Every shipyard you have is already taken by a ship order.";
        ContractBoard b = ContractBoard.get(s);
        long now = Bank.now(s);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.tier = 3; c.qty = 1; c.issuer = Warships.navy(nation); c.item = Prices.ind(ship);
        c.budget = c.winBid = o.pay(); c.state = ContractBoard.S_AWARDED; c.launchOnly = true;
        c.winner = p.getUUID(); c.winnerName = p.getGameProfile().getName(); c.closeAt = now; c.deliverBy = now + DAYS * ContractBoard.DAY;
        b.contracts.add(c); b.setDirty();
        ManageData m = ManageData.get(s);
        m.contracts.put(c.id, account); m.own.add(c.id); m.setDirty();
        lastSignedId = c.id;
        ServerLevel lv = s.overworld();
        for (String id : docks) {
            DockData.State st = DockData.get(lv).st(id);
            if (st.ship.equals(ship) && deal(s, st) == null && st.phase == DockData.DRY) { st.deal = c.id; DockData.get(lv).setDirty(); pay(s, c, Warships.STEPS[Math.min(st.stage, ShipTypes.STAGES)], "dock:" + id); return null; }
        }
        pay(s, c, Warships.STEPS[0], "");
        return null;
    }

    // ------------------------------------------------------------------ money
    static long due(ContractBoard.Contract c, double share) { return Math.max(0, Math.round(c.winBid * share) - c.advanced); }

    /** Brings what was paid on this order up to this share of the price. */
    static long pay(MinecraftServer s, ContractBoard.Contract c, double share, String place) {
        long n = due(c, share);
        if (n <= 0) return 0;
        String to = accountOf(s, c), biz = Crew.bizId(to);
        c.advanced += n; ContractBoard.get(s).setDirty();
        if (!biz.isEmpty() && BizData.get(s).biz.get(biz) == null) to = "p:" + c.winner;   // the company was closed: whoever signed is paid
        Crew.credit(s, to, n, "Ship order #" + c.id + ": " + name(c) + ", " + Math.round(share * 100) + "% paid");
        if (!place.isEmpty()) net.indcomplex.hq.my.PlaceBook.take(s, place, n);
        tell(s, c.winner, Nation.shortName(Warships.nation(c.issuer)) + " paid " + Money.fmt(n) + " for the " + name(c) + " (" + Math.round(share * 100) + "% of " + Money.fmt(c.winBid) + ").");
        return n;
    }

    static void stageDone(ServerLevel lv, DockDef d, DockData.State st) {
        ContractBoard.Contract c = deal(lv.getServer(), st);
        if (c != null) pay(lv.getServer(), c, Warships.STEPS[Math.min(st.stage, ShipTypes.STAGES)], "dock:" + d.id);
    }

    static boolean handOver(ServerLevel lv, DockDef d, DockData.State st) {
        MinecraftServer s = lv.getServer();
        ContractBoard.Contract c = deal(s, st);
        if (c == null) return false;
        pay(s, c, 1.0, "dock:" + d.id);
        c.state = ContractBoard.S_DONE; c.endedAt = Bank.now(s);
        st.deal = 0;
        ContractBoard.get(s).setDirty();
        ManageData m = ManageData.get(s);
        m.own.remove(c.id); m.setDirty();      // the account stays on record until the order leaves the board: the country waits a day before its next one
        EconData e = EconData.get(s);
        e.rep.merge(c.winner, Contracts.repGain(c), Integer::sum); e.setDirty();
        ServerPlayer p = s.getPlayerList().getPlayer(c.winner);
        String nation = Warships.nation(c.issuer);
        if (p != null) Hooks.addStanding.add(p, nation, 8, "Warship delivered");
        net.indcomplex.progress.Feed.done(s, c, c.winBid);
        tell(s, c.winner, "The " + name(c) + " was handed over to " + Nation.shortName(nation) + ". " + Money.fmt(c.winBid) + " paid in full.");
        net.indcomplex.IndComplex.LOG.info("yard: order {} {} handed over at {}, paid {}", c.id, c.item, d.id, c.advanced);
        return true;
    }

    static String giveUp(ServerPlayer p, String account, int cid) {
        MinecraftServer s = p.server;
        ContractBoard.Contract c = open(s, account).stream().filter(x -> x.id == cid).findFirst().orElse(null);
        if (c == null) return "That order is gone.";
        for (DockData.State st : DockData.get(s.overworld()).docks.values()) if (st.deal == cid && !st.pending.isEmpty()) return "She is leaving the dock for her new owner right now.";
        c.state = ContractBoard.S_FAILED; c.endedAt = Bank.now(s);
        ContractBoard.get(s).setDirty();
        EconData e = EconData.get(s);
        e.rep.put(c.winner, Math.max(0, e.rep(c.winner) - 3 - c.tier)); e.setDirty();
        failed(s, c);
        return null;
    }

    /** Given up or too late: the country takes back what it paid. What is not there stays a debt of whoever signed. The hull and its parts stay in the dock. */
    public static void failed(MinecraftServer s, ContractBoard.Contract c) {
        if (!ours(c) || c.winner == null) return;
        ManageData m = ManageData.get(s);
        long left = c.advanced;
        if (left <= 0 && !m.own.contains(c.id)) return;   // already settled
        for (DockData.State st : DockData.get(s.overworld()).docks.values()) if (st.deal == c.id) st.deal = 0;
        c.advanced = 0;
        String why = "Ship order #" + c.id + " not fulfilled: paid back";
        String first = accountOf(s, c), signer = "p:" + c.winner;
        for (String a : first.equals(signer) ? new String[]{first} : new String[]{first, signer}) {
            long n = Math.min(left, Math.max(0, Crew.balance(s, a)));
            if (n > 0 && Crew.debit(s, a, n, why)) left -= n;
        }
        DockData d = DockData.get(s.overworld());
        if (left > 0) d.debts.merge(c.winner.toString(), left, Long::sum);
        d.setDirty(); ContractBoard.get(s).setDirty();
        m.own.remove(c.id); m.setDirty();
        ServerPlayer p = s.getPlayerList().getPlayer(c.winner);
        if (p != null) Hooks.addStanding.add(p, Warships.nation(c.issuer), -8, "Warship order not fulfilled");
        tell(s, c.winner, "Ship order #" + c.id + " is off. The money paid so far went back" + (left > 0 ? ", " + Money.fmt(left) + " is still owed and is taken as money comes in." : ".") + " The hull and its parts stay in the dock.");
    }

    public static long owed(MinecraftServer s, UUID who) { return DockData.get(s.overworld()).debts.getOrDefault(who.toString(), 0L); }

    /** Pays a debt down from the personal account. */
    static long payDebt(MinecraftServer s, UUID who, long most) {
        long n = Math.min(Math.min(owed(s, who), most), Math.max(0, Crew.balance(s, "p:" + who)));
        if (n <= 0 || !Crew.debit(s, "p:" + who, n, "Ship order debt")) return 0;
        DockData d = DockData.get(s.overworld());
        if (d.debts.merge(who.toString(), -n, Long::sum) <= 0) d.debts.remove(who.toString());
        d.setDirty();
        return n;
    }
    /** once a minute: the clock of orders, and half of what an online debtor has goes to the debt */
    static void minute(MinecraftServer s) {
        // an order's time runs only while whoever signed it is in the game
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts)
            if (ours(c) && c.state == ContractBoard.S_AWARDED && (!Warships.on() || s.getPlayerList().getPlayer(c.winner) == null)) { c.deliverBy += 1200; ContractBoard.get(s).setDirty(); }
        DockData d = DockData.get(s.overworld());
        if (d.debts.isEmpty()) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (owed(s, p.getUUID()) > 0) payDebt(s, p.getUUID(), Math.max(10_000, Crew.balance(s, "p:" + p.getUUID()) / 2));
    }

    // ------------------------------------------------------------------ parts, gear, people
    private static final Map<String, Long> SPOT = new HashMap<>();
    private static long spotDay = Long.MIN_VALUE;
    /** What the dock pays for one part bought in. Warship parts can come back out when a project is scrapped, so they cost more than any buyer pays. */
    public static synchronized long partPrice(MinecraftServer s, String ship, String full) {
        if (!Warships.is(ship)) return Prices.base(full);
        long day = Bank.now(s) / ContractBoard.DAY;
        if (day != spotDay) { SPOT.clear(); spotDay = day; }
        Long v = SPOT.get(full);
        if (v == null) SPOT.put(full, v = Prices.spotPrice(full, day));
        return v;
    }

    /** Yard machines standing on this dock's land (including the Nuclear Submarine Construction Complex). */
    static Set<MachineType> gear(ServerLevel lv, DockDef d) {
        Set<MachineType> out = java.util.EnumSet.noneOf(MachineType.class);
        int[] b = d.bounds();
        Claim c = DockBuilder.claimOf(lv, d);
        for (ShopRegistry.Rec r : ShopRegistry.get(lv.getServer()).recs.values()) {
            if (!"minecraft:overworld".equals(r.dim)) continue;
            int x = r.pos.getX(), z = r.pos.getZ();
            boolean inClaim = c != null && x >= c.x0 && x <= c.x1 && z >= c.z0 && z <= c.z1;
            if (!inClaim && (x < b[0] - 90 || x > b[2] + 90 || z < b[1] - 90 || z > b[3] + 90)) continue;
            String id = r.snap.getString("typeId");
            for (MachineType t : Warships.ALL_GEAR) if (t.id.equals(id)) {
                boolean in = inClaim || (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]);
                if (in || c != null && r.owner != null && c.isMember(r.owner)) out.add(t);
            }
        }
        return out;
    }
    static String missingGear(ServerLevel lv, DockDef d, int stage) {
        return missingGear(lv, d, "", stage);
    }
    static String missingGear(ServerLevel lv, DockDef d, String shipId, int stage) {
        Set<MachineType> have = gear(lv, d);
        boolean sub = Warships.isSub(shipId);
        for (MachineType t : Warships.gearFor(shipId, stage)) {
            if (!have.contains(t)) {
                return "No " + t.display + " stands at this shipyard. " + (sub ? "Nuclear submarines" : "Warships") + " need one.";
            }
        }
        return null;
    }
    static String missingSubStartGear(ServerLevel lv, DockDef d) {
        Set<MachineType> have = gear(lv, d);
        for (MachineType t : Warships.SUB_GEAR) {
            if (!have.contains(t)) {
                return "No " + t.display + " stands at this shipyard. Nuclear submarines require Marine Reactor Assembly Bay, Anechoic Pressure Hull Bay, Pump-Jet Propulsor Mill, and Heavy Gantry Crane.";
            }
        }
        return null;
    }
    /** Why the warship on this slip does not move on, or null. */
    static String stall(ServerLevel lv, DockDef d, DockData.State st) {
        if (!Warships.is(st.ship) || st.stage >= ShipTypes.STAGES) return null;
        if (!Warships.on()) return ShipTypes.OFF;
        String no = missingGear(lv, d, st.ship, st.stage);
        if (no != null) return no;
        Warships.Trade t = Warships.tradeFor(st.ship, st.stage);
        return st.crew.getOrDefault(t.id, 0) > 0 ? null : "This stage needs at least one " + t.title + ". Hire one on the Staff page.";
    }

    static String hire(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p, Warships.Trade t) {
        if (!Warships.on()) return ShipTypes.OFF;
        if (st.crew.getOrDefault(t.id, 0) >= Warships.TRADE_MAX) return "This yard holds at most " + Warships.TRADE_MAX + " of that trade.";
        if (!Hooks.charge.charge(p, Warships.TRADE_HIRE, t.title + " hiring fee")) return "You need " + Money.fmt(Warships.TRADE_HIRE) + " for the hiring fee.";
        st.crew.merge(t.id, 1, Integer::sum); st.owner = p.getUUID().toString(); DockData.get(lv).setDirty();
        return null;
    }
    static void fire(ServerLevel lv, DockData.State st, Warships.Trade t) {
        if (st.crew.getOrDefault(t.id, 0) <= 0) return;
        if (st.crew.merge(t.id, -1, Integer::sum) <= 0) st.crew.remove(t.id);
        DockData.get(lv).setDirty();
    }

    /** The open order of this dock's account that nobody builds for yet. */
    static ContractBoard.Contract waiting(ServerLevel lv, DockDef d, ServerPlayer p, String ship) {
        return open(lv.getServer(), account(lv, d, p)).stream().filter(c -> type(c).equals(ship) && !taken(lv, c.id)).min(java.util.Comparator.comparingLong(c -> c.deliverBy)).orElse(null);
    }

    // ------------------------------------------------------------------ the country's own yard
    /** Ships the yard of this country sells whole; empty until the ship classes are there. */
    static List<Warships.Ship> sold(String nation) {
        return !Warships.on() ? List.of() : Warships.ALL.values().stream().filter(w -> w.maker().equals(nation) && YardHook.can(w.id())).toList();
    }
    static String buy(ServerLevel lv, DockDef d, ServerPlayer p, String ship) {
        Warships.Ship w = sold(d.nation).stream().filter(x -> x.id().equals(ship)).findFirst().orElse(null);
        if (w == null) return "This yard does not sell that ship.";
        String no = refusal(p, d.nation);
        if (no != null) return no;
        ShipTypes.Type t = ShipTypes.get(ship);
        BlockPos at = d.at(14 + t.len() / 2, 0, net.indcomplex.core.ChunkGate.sea(lv));
        if (!net.indcomplex.core.ChunkGate.has(lv, at) && !net.indcomplex.core.ChunkGate.loadBriefly(lv, at)) return "The water in front of the dock is not loaded. Go closer.";
        if (!Hooks.charge.charge(p, w.price(), t.label() + " from the " + Nation.get(d.nation).adjective() + " yard")) return "You need " + Money.fmt(w.price()) + " (you have " + Money.fmt(Crew.balance(lv.getServer(), "p:" + p.getUUID())) + ").";
        boolean ok = false;
        try { ok = YardHook.fleet.deliver(lv, at, yaw(d), ship, p.getUUID()); } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("yard: ship not delivered", e); }
        if (!ok) { Hooks.deposit.deposit(p, w.price(), "Ship not delivered: refund"); return "There is no room in the water for her. You were not charged."; }
        return null;
    }
    static float yaw(DockDef d) { return switch (d.dir) { case SOUTH -> 0f; case WEST -> 90f; case NORTH -> 180f; default -> 270f; }; }

    private static void tell(MinecraftServer s, UUID who, String text) {
        ServerPlayer p = s.getPlayerList().getPlayer(who);
        if (p != null) p.sendSystemMessage(Component.literal(text));
    }
}
