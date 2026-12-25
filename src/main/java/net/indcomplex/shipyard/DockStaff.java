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
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Money;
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
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DockStaff extends StaffLine {
    public DockStaff() { super("shipyard", "Shipyard"); }

    /** The company that bought this dock, or "". */
    static String bizOf(ServerLevel lv, String dock) {
        for (Claim c : PropertyData.get(lv.getServer().overworld()).exts)
            if ("drydock".equals(c.lotKind) && dock.equals(c.key)) return c.biz == null ? "" : c.biz;
        return "";
    }

    private static List<String> docks(ServerPlayer p, String account) {
        ServerLevel lv = p.server.overworld();
        var u = Crew.person(account);
        String biz = Crew.bizId(account);
        Set<String> found = new LinkedHashSet<>();
        if (u != null) DockData.get(lv).docks.forEach((id, st) -> { if (st.owner.equals(u.toString()) && bizOf(lv, id).isEmpty()) found.add(id); });
        for (Claim c : PropertyData.get(lv).exts) {
            if (!"drydock".equals(c.lotKind) || c.owner == null) continue;
            String cb = c.biz == null ? "" : c.biz;
            if (u != null ? cb.isEmpty() && c.owner.equals(u) : cb.equals(biz)) found.add(c.key);
        }
        found.removeIf(id -> DockDef.get(id) == null);
        return new ArrayList<>(found);
    }

    private static DockData.State state(ServerPlayer p, String dock) { return DockData.get(p.server.overworld()).st(dock); }

    @Override public boolean runs(ServerPlayer p, String account) { return !docks(p, account).isEmpty(); }

    /** Part id -> how many are still missing for the stage being built. */
    private static Map<String, Integer> missing(DockData.State st) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        ShipTypes.Type t = st.ship.isEmpty() ? null : ShipTypes.get(st.ship);
        if (t == null || st.stage >= ShipTypes.STAGES) return out;
        t.stages().get(st.stage).need().forEach((id, n) -> { int left = n - st.delivered.getOrDefault(id, 0); if (left > 0) out.put(id, left); });
        return out;
    }

    private static long allParts(DockData.State st) {
        long sum = 0;
        for (var e : missing(st).entrySet()) sum += Math.max(0, Prices.base(full(e.getKey()))) * e.getValue();
        return sum;
    }

    private static String full(String id) { return id.indexOf(':') < 0 ? "indcomplex:" + id : id; }

    private static String type(ContractBoard.Contract c) { return c.item.substring(c.item.indexOf(':') + 1); }

    /** Ship orders this person won that belong to this account. */
    private static List<ContractBoard.Contract> won(ServerPlayer p, String account) {
        ManageData d = ManageData.get(p.server);
        return ContractBoard.get(p.server).contracts.stream()
                .filter(c -> c.launchOnly && c.state == ContractBoard.S_AWARDED && p.getUUID().equals(c.winner)
                        && d.contracts.getOrDefault(c.id, "p:" + p.getUUID()).equals(account)).toList();
    }

    /** Ship orders open for bids that fit a dock of this account and that this person may bid on. */
    private static List<ContractBoard.Contract> offers(ServerPlayer p, String account) {
        List<ContractBoard.Contract> out = new ArrayList<>();
        long now = Bank.now(p.server);
        for (ContractBoard.Contract c : ContractBoard.get(p.server).contracts) {
            if (!c.launchOnly || c.state != ContractBoard.S_BIDDING || c.kind != ContractBoard.BID || now >= c.closeAt || c.bids.containsKey(p.getUUID())) continue;
            ShipTypes.Type t = ShipTypes.get(type(c));
            if (t == null || EconData.get(p.server).tier(p.getUUID()) < c.tier || !OrderSlots.need(p.server, p, c).isEmpty()) continue;
            if (docks(p, account).stream().anyMatch(id -> ShipTypes.fits(t, DockDef.get(id)) && state(p, id).ship.isEmpty())) out.add(c);
        }
        return out;
    }

    /** 040 parity2: a won order nobody builds for yet, and an empty dry dock it fits: the button that starts it. */
    private static List<Action> startButton(ServerPlayer p, String account, ContractBoard.Contract c) {
        List<String> docks = docks(p, account);
        if (ShipTypes.get(type(c)) == null || docks.stream().anyMatch(x -> type(c).equals(state(p, x).ship))) return List.of();
        for (String x : docks) if (state(p, x).ship.isEmpty() && state(p, x).phase == DockData.DRY && ShipTypes.fits(ShipTypes.get(type(c)), DockDef.get(x))) {
            CompoundTag a = new CompoundTag();
            a.putString("dock", x);
            a.putInt("cid", c.id);
            return List.of(new Action("build", "Start building her", a, false));
        }
        return List.of();
    }

    private static List<Action> crewButtons(DockDef d, DockData.State st) {
        CompoundTag a = new CompoundTag();
        a.putString("dock", d.id);
        List<Action> b = new ArrayList<>();
        if (st.welders < d.maxWelders) b.add(new Action("welder", "Hire welder", a, false));
        if (st.welders > 0) b.add(new Action("fire", "Fire welders", a, true));
        return b;
    }

    /** 040 parity2: the won ship order this dock is building for, null = none. */
    private static ContractBoard.Contract order(ServerPlayer p, String account, DockData.State st) {
        if (st.ship.isEmpty()) return null;
        return won(p, account).stream().filter(c -> type(c).equals(st.ship)).min(java.util.Comparator.comparingLong(c -> c.deliverBy)).orElse(null);
    }

    private static String left(ServerPlayer p, ContractBoard.Contract c) { return Math.max(0, (c.deliverBy - Bank.now(p.server)) / 1200) + " min left"; }

    private static Action pause(String dock, int to, String label, String ask) {
        CompoundTag a = new CompoundTag();
        a.putString("dock", dock);
        a.putInt("to", to);
        if (!ask.isEmpty()) a.putString("ask", ask);
        return new Action("pause", label, a, !ask.isEmpty());
    }

    private Row pauseRow(ServerPlayer p, String account, String id, DockData.State st) {
        ContractBoard.Contract c = order(p, account, st);
        String wages = st.welders > 0 ? " Welders' wages go on: let them go to save them." : "";
        if (st.pause == 1) return row(id + ":pause", "Paused", "Nothing is built here." + wages, c == null ? "" : "Paused: the ship order for " + Prices.nice(c.item) + " stands still, " + left(p, c) + ".",
                c == null ? List.of(pause(id, 0, "Start again", "")) : List.of(pause(id, 2, "Let the ship order go on", ""), pause(id, 0, "Start again", "")));
        if (st.pause == 2) return row(id + ":pause", "Paused, ship orders go on", "The Manager takes no new orders for this dock." + wages, "", List.of(pause(id, 0, "Start again", ""), pause(id, 1, "Pause everything", c == null ? "" : ask(p, c))));
        return row(id + ":pause", "Running", c == null ? "Pause it to stop building and taking orders." : "This ship is for a won order, " + left(p, c) + ".", "", c == null ? List.of(pause(id, 1, "Pause this dock", ""))
                : List.of(pause(id, 2, "Pause, finish the ship order", ""), pause(id, 1, "Pause everything", ask(p, c))));
    }

    private static String ask(ServerPlayer p, ContractBoard.Contract c) {
        return "This also stops the ship order you won: " + Prices.nice(c.item) + ", " + left(p, c) + ". A late ship costs you the order. Pause everything?";
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        for (String id : docks(p, account)) {
            DockData.State st = state(p, id);
            ShipTypes.Type t = st.ship.isEmpty() ? null : ShipTypes.get(st.ship);
            String what = t == null ? "Empty slip" : t.label() + (st.stage >= ShipTypes.STAGES ? ", finished: launch her at the dock" : ", stage " + (st.stage + 1) + " of " + ShipTypes.STAGES);
            DockDef d = DockDef.get(id);
            out.add(row(id, d.name + ": " + what, st.welders + " welders" + (t == null ? ". Take a ship order below, or start a ship at the dock's project board." : ""), "", crewButtons(d, st))
                    .asGoing(t != null && st.welders > 0 && st.stage < ShipTypes.STAGES && !st.still()));
            if (net.indcomplex.core.Lanes.on("parity2")) out.add(pauseRow(p, account, id, st));
        }
        for (ContractBoard.Contract c : won(p, account))
            out.add(row("won" + c.id, "Ship order won: " + Prices.nice(c.item), "Pays " + Money.fmt(c.winBid) + ". Deliver by launching her within "
                    + Math.max(0, (c.deliverBy - Bank.now(p.server)) / 1200) + " min.", "", startButton(p, account, c)));
        ManageData d = ManageData.get(p.server);
        for (ContractBoard.Contract c : ContractBoard.get(p.server).contracts) {
            Long bid = c.bids.get(p.getUUID());
            if (c.launchOnly && c.state == ContractBoard.S_BIDDING && bid != null && d.contracts.getOrDefault(c.id, "p:" + p.getUUID()).equals(account))
                out.add(row("bid" + c.id, "Ship order: " + Prices.nice(c.item), "Bid " + Money.fmt(bid) + " placed, closes in "
                        + Math.max(0, (c.closeAt - Bank.now(p.server)) / 1200) + " min.", "", List.of()));
        }
        for (ContractBoard.Contract c : offers(p, account))
            out.add(row("offer" + c.id, "Ship order: " + Prices.nice(c.item), "Up to " + Money.fmt(c.budget) + ". The lowest bid wins.", "",
                    List.of(button("accept", "Bid " + Money.fmt(c.budget * 9 / 10), "cid", c.id))));
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        for (String id : docks(p, account)) {
            DockData.State st = state(p, id);
            DockDef d = DockDef.get(id);
            out.add(row("crew" + id, "Welders at " + d.name + ": " + st.welders, Money.fmt(DockOps.HIRE) + " to hire, then " + Money.fmt(DockOps.WAGE) + " a game day each.", "", crewButtons(d, st)));
        }
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        String payer = Crew.bizId(account).isEmpty() ? "you" : "the company";
        for (String id : docks(p, account)) {
            DockData.State st = state(p, id);
            long all = allParts(st);   // 040 parity: every part of this stage in one press
            if (all > 0 && missing(st).size() > 1) {
                CompoundTag t = new CompoundTag();
                t.putString("dock", id);
                t.putLong("shown", all);
                out.add(row(id + "allparts", "All parts for this stage", Money.fmt(all) + ". Parts that cannot be bought are not in this price.", "A ship is waiting for parts.",
                        List.of(new Action("buyall", "Buy all for " + Money.fmt(all) + " (paid by " + payer + ")", t, true))));
            }
            missing(st).forEach((part, n) -> {
                long price = Prices.base(full(part)) * n;
                CompoundTag a = new CompoundTag();
                a.putString("dock", id);
                a.putString("part", part);
                out.add(row(id + part, n + "x " + Prices.nice(full(part)), price > 0 ? Money.fmt(price) : "Cannot be bought: make it and take it to the dock",
                        "A ship is waiting for parts.", price > 0 ? List.of(new Action("buy", "Buy for " + Money.fmt(price) + " (paid by " + payer + ")", a, true)) : List.of()));
            });
        }
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.equals("accept")) {
            ContractBoard.Contract c = offers(p, account).stream().filter(x -> x.id == args.getInt("cid")).findFirst().orElse(null);
            if (c == null) return Outcome.no("That order is gone, or no dock here is free for it.");
            String why = EconNet.staffBid(p, c.id, c.budget * 9 / 10);
            if (why != null) return Outcome.no(why);
            ManageData d = ManageData.get(p.server);
            if (d.contracts.putIfAbsent(c.id, account) == null) d.own.add(c.id);
            d.setDirty();
            return Outcome.yes("Bid placed. The result is in the account's log.");
        }
        String id = args.getString("dock");
        if (!docks(p, account).contains(id)) return Outcome.no("That is not your dock.");
        ServerLevel lv = p.server.overworld();
        DockData.State st = state(p, id);
        // 040 parity2: below
        if (action.equals("pause")) {
            int to = args.getInt("to");
            if (to < 0 || to > 2) return Outcome.no("That button does nothing here.");
            ContractBoard.Contract c = order(p, account, st);
            if (to == 1 && st.pause != 1 && c != null && !args.contains("ask")) return Outcome.no("The ship is for an order you won. Look at the page again and choose.");
            st.pause = to;
            DockData.get(lv).setDirty();
            return Outcome.yes(to == 0 ? "Running again." : to == 1 ? "Paused. Nothing is built until you start again." : "Paused. Only ships for won orders are built.");
        }
        if (action.equals("build")) {
            ContractBoard.Contract c = won(p, account).stream().filter(x -> x.id == args.getInt("cid")).findFirst().orElse(null);
            if (c == null) return Outcome.no("That ship order is gone.");
            if (docks(p, account).stream().anyMatch(x -> type(c).equals(state(p, x).ship))) return Outcome.no("She is being built already.");
            String why = DockOps.start(lv, DockDef.get(id), st, type(c), p);
            return why == null ? Outcome.yes("The keel is laid. Next: hire welders and buy the parts.") : Outcome.no(why);
        }
        if (action.equals("launch")) {
            String why = DockOps.launch(lv, DockDef.get(id), st, "sell");
            return why == null ? Outcome.yes("The dock is flooding. She is sold when she leaves.") : Outcome.no(why);
        }
        if (action.equals("welder")) {
            String why = Crew.as(p, account, () -> Welders.hire(lv, DockDef.get(id), st, p));
            return why == null ? Outcome.yes("Welder hired.") : Outcome.no(why);
        }
        if (action.equals("fire")) { Welders.fire(lv, st); return Outcome.yes("Welder let go."); }
        if (action.equals("buyall")) {
            long all = allParts(st);
            if (all <= 0) return Outcome.no("Nothing to buy.");
            if (all > args.getLong("shown")) return Outcome.no("The price is now " + Money.fmt(all) + ". Press again.");
            if (!Crew.debit(p.server, account, all, "Ship parts for one stage")) return Outcome.no("You need " + Money.fmt(all) + ".");
            missing(st).forEach((part, n) -> { if (Prices.base(full(part)) > 0) st.delivered.merge(part, n, Integer::sum); });
            DockData.get(lv).setDirty();
            return Outcome.yes("Bought into the dock for " + Money.fmt(all) + ".");
        }
        if (action.equals("buy")) {
            String part = args.getString("part");
            int n = missing(st).getOrDefault(part, 0);
            long price = Prices.base(full(part)) * n;
            if (price <= 0) return Outcome.no("Nothing to buy.");
            if (!Crew.debit(p.server, account, price, "Ship parts: " + n + "x " + Prices.nice(full(part)))) return Outcome.no("You need " + Money.fmt(price) + ".");
            st.delivered.merge(part, n, Integer::sum);
            DockData.get(lv).setDirty();
            return Outcome.yes("Bought into the dock for " + Money.fmt(price) + ".");
        }
        return super.press(p, account, action, args);
    }

    /** A dock only builds while somebody is there, so nothing is started or bought for it while the owner is away. */
    @Override public boolean away() { return false; }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        ServerLevel lv = boss.server.overworld();
        boolean owner = Crew.role(boss.server, account, boss.getUUID()) == BizData.OWNER;   // a bid risks the bidder's reputation
        for (String id : docks(boss, account)) {
            DockData.State st = state(boss, id);
            DockDef def = DockDef.get(id);
            var orders = won(boss, account);
            if (st.still()) continue;   // 040 parity2
            if (st.ship.isEmpty()) {
                if (st.phase != DockData.DRY) continue;
                for (var c : orders) {   // an empty slip: start the ship an order waits for
                    if (docks(boss, account).stream().anyMatch(x -> type(c).equals(state(boss, x).ship))) continue;
                    if (DockOps.start(lv, def, st, type(c), boss) != null) continue;
                    ManageData.get(boss.server).contracts.put(c.id, account);
                    ManageData.get(boss.server).log(account, "Manager started a ship for order #" + c.id);
                    return true;
                }
                ManageData d = ManageData.get(boss.server);
                boolean waiting = !orders.isEmpty() || ContractBoard.get(boss.server).contracts.stream()
                        .anyMatch(c -> c.launchOnly && c.state == ContractBoard.S_BIDDING && c.bids.containsKey(boss.getUUID()) && account.equals(d.contracts.get(c.id)));
                if (!owner || waiting || st.pause != 0 && net.indcomplex.core.Lanes.on("parity2")) continue;   // one ship order at a time
                for (var c : offers(boss, account)) {
                    if (!ShipTypes.fits(ShipTypes.get(type(c)), def) || EconNet.staffBid(boss, c.id, c.budget * 9 / 10) != null) continue;
                    d.contracts.put(c.id, account);
                    d.log(account, "Manager bid on " + Prices.nice(c.item) + " (" + Money.fmt(c.budget) + " budget)");
                    return true;
                }
                continue;
            }
            // welders, parts and the launch only for a ship an order waits for: otherwise it is the player's choice
            if (orders.stream().noneMatch(c -> type(c).equals(st.ship))) continue;
            if (st.stage >= ShipTypes.STAGES) {
                if (DockOps.launch(lv, def, st, "sell") == null) return true;
                continue;
            }
            if (st.welders == 0 && Crew.room(boss.server, account) >= DockOps.HIRE && Crew.as(boss, account, () -> Welders.hire(lv, def, st, boss)) == null) {
                Crew.used(boss.server, account, DockOps.HIRE, "welder hiring fee");
                return true;
            }
            for (var e : missing(st).entrySet()) {
                long each = Prices.base(full(e.getKey()));
                int n = each <= 0 ? 0 : (int) Math.min(e.getValue(), Crew.room(boss.server, account) / each);
                if (n <= 0 || !Roster.api.spend(boss.server, account, each * n, n + "x " + Prices.nice(full(e.getKey())))) continue;
                st.delivered.merge(e.getKey(), n, Integer::sum);
                DockData.get(lv).setDirty();
                ManageData.get(boss.server).log(account, "Manager bought ship parts into the dock");
                return true;
            }
        }
        return false;
    }
}
