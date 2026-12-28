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

    /** 043 yard: what one part costs bought into this dock, and the buying itself. Parts of a warship stay on record, so a scrapped one gives them back. */
    private static long price(ServerPlayer p, DockData.State st, String part) { return YardDeals.partPrice(p.server, st.ship, full(part)); }
    private static void bought(ServerPlayer p, String account, DockData.State st, String part, int n) {
        st.delivered.merge(part, n, Integer::sum);
        if (!Warships.is(st.ship)) return;
        var biz = BizData.get(p.server).biz.get(Crew.bizId(account));
        java.util.UUID who = p.getUUID();   // bought by a company: they belong to its owner, not to whoever pressed the button
        if (biz != null) for (var m : biz.members.entrySet()) if (m.getValue() == BizData.OWNER) { who = m.getKey(); break; }
        DockData.add(st.paid, who.toString(), part, n);
    }

    private static long allParts(ServerPlayer p, DockData.State st) {
        long sum = 0;
        for (var e : missing(st).entrySet()) sum += Math.max(0, price(p, st, e.getKey())) * e.getValue();
        return sum;
    }

    private static String full(String id) { return id.indexOf(':') < 0 ? "indcomplex:" + id : id; }

    private static String type(ContractBoard.Contract c) { return c.item.substring(c.item.indexOf(':') + 1); }

    /** Ship orders this person (or their company) won that belong to this account. */
    private static List<ContractBoard.Contract> won(ServerPlayer p, String account) {
        ManageData d = ManageData.get(p.server);
        boolean isBiz = !Crew.bizId(account).isEmpty();
        return ContractBoard.get(p.server).contracts.stream()
                .filter(c -> c.launchOnly && c.state == ContractBoard.S_AWARDED && c.winner != null
                        && (p.getUUID().equals(c.winner) || isBiz && net.indcomplex.business.Business.canUse(p.getUUID(), c.winner))
                        && d.contracts.getOrDefault(c.id, "p:" + c.winner).equals(account)).toList();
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
        if (ShipTypes.get(type(c)) == null) return List.of();
        if (Warships.is(type(c)) ? YardDeals.taken(p.server.overworld(), c.id) : docks.stream().anyMatch(x -> type(c).equals(state(p, x).ship))) return List.of();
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
        if (Warships.is(st.ship)) return YardDeals.deal(p.server, st);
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
            if (t != null && Warships.is(t.id())) {
                warshipRow(p, account, d, st, t, out);
                if (net.indcomplex.core.Lanes.on("parity2")) out.add(pauseRow(p, account, id, st));
                continue;
            }
            out.add(row(id, d.name + ": " + what, st.welders + " welders" + (t == null ? ". Take a ship order below, or start a ship at the dock's project board." : ""), "", crewButtons(d, st))
                    .asGoing(t != null && st.welders > 0 && st.stage < ShipTypes.STAGES && !st.still()));
            if (net.indcomplex.core.Lanes.on("parity2")) out.add(pauseRow(p, account, id, st));
        }
        warshipOrders(p, account, out);
        for (ContractBoard.Contract c : won(p, account))
            if (!YardDeals.ours(c)) out.add(row("won" + c.id, "Ship order won: " + Prices.nice(c.item), "Pays " + Money.fmt(c.winBid) + ". Deliver by launching her within "
                    + Math.max(0, (c.deliverBy - Bank.now(p.server)) / 1200) + " min.", "", startButton(p, account, c)));
        ManageData d = ManageData.get(p.server);
        boolean isBiz = !Crew.bizId(account).isEmpty();
        for (ContractBoard.Contract c : ContractBoard.get(p.server).contracts) {
            if (!c.launchOnly || c.state != ContractBoard.S_BIDDING) continue;
            Long bid = c.bids.get(p.getUUID());
            java.util.UUID bidder = p.getUUID();
            if (bid == null && isBiz && account.equals(d.contracts.get(c.id))) {
                for (var e : c.bids.entrySet()) {
                    if (net.indcomplex.business.Business.canUse(p.getUUID(), e.getKey())) { bid = e.getValue(); bidder = e.getKey(); break; }
                }
            }
            if (bid != null && d.contracts.getOrDefault(c.id, "p:" + bidder).equals(account))
                out.add(row("bid" + c.id, "Ship order: " + Prices.nice(c.item), "Bid " + Money.fmt(bid) + " placed, closes in "
                        + Math.max(0, (c.closeAt - Bank.now(p.server)) / 1200) + " min.", "", List.of()));
        }
        for (ContractBoard.Contract c : offers(p, account))
            out.add(row("offer" + c.id, "Ship order: " + Prices.nice(c.item), "Up to " + Money.fmt(c.budget) + ". The lowest bid wins.", "",
                    List.of(button("accept", "Bid " + Money.fmt(c.budget * 9 / 10), "cid", c.id))));
    }

    // ------------------------------------------------------------------ 043 yard
    private static CompoundTag tag(String dock) { CompoundTag a = new CompoundTag(); a.putString("dock", dock); return a; }

    private void warshipRow(ServerPlayer p, String account, DockDef d, DockData.State st, ShipTypes.Type t, List<Row> out) {
        ServerLevel lv = p.server.overworld();
        ContractBoard.Contract c = YardDeals.deal(p.server, st);
        List<Action> b = new ArrayList<>(crewButtons(d, st));
        String detail, alert = "";
        if (st.stage >= ShipTypes.STAGES) {
            detail = "Finished." + (c == null ? "" : " " + Money.fmt(YardDeals.due(c, 1)) + " are paid when she is handed over.");
            if (c == null) alert = "No order stands behind her. Sign one below.";
            else if (st.phase != DockData.DRY) detail = "The dock floods and she sails out while you stand at the middle of the dock. Then " + Money.fmt(YardDeals.due(c, 1)) + " are paid.";
            else if (st.phase == DockData.DRY) b.add(0, new Action("launch", "Launch and hand over", tag(d.id), true));
        } else {
            ShipTypes.Stage g = t.stages().get(st.stage);
            Warships.Trade tr = Warships.tradeFor(st.ship, st.stage);
            int pct = g.work() == 0 ? 100 : (int) (100 * st.work / g.work());
            detail = "Stage " + (st.stage + 1) + " of " + ShipTypes.STAGES + ", " + g.name() + ": " + pct + "% done, " + DockOps.deliveredPct(g, st) + "% of the parts here. "
                    + st.welders + " welders, " + st.crew.getOrDefault(tr.id, 0) + " x " + tr.title + ".";
            String stall = YardDeals.stall(lv, d, st);
            if (Warships.on() && YardDeals.missingGear(lv, d, st.ship, st.stage) == null && st.crew.getOrDefault(tr.id, 0) == 0) {
                CompoundTag h = tag(d.id); h.putString("trade", tr.id);
                b.add(0, new Action("tradehire", "Hire " + tr.title, h, false));
            }
            alert = stall != null ? stall : c == null ? "No order stands behind her. Sign one below." : "";
        }
        if (c != null) b.addAll(0, net.indcomplex.chain.ChainNet.button(p, c));
        out.add(row(d.id, d.name + ": " + t.label(), detail, alert, b).asGoing(alert.isEmpty() && st.stage < ShipTypes.STAGES && !st.still() && DockOps.deliveredPct(t.stages().get(Math.min(4, st.stage)), st) > 0));
    }

    private void warshipOrders(ServerPlayer p, String account, List<Row> out) {
        long owed = YardDeals.owed(p.server, p.getUUID());
        if (owed > 0) {
            out.add(row("navydebt", "Ship order debt: " + Money.fmt(owed), "From a warship order that was given up. Paid down from your personal account automatically, or pay it now before signing another.",
                    "Blocks new warship contracts until paid.", List.of(new Action("paydebt", "Pay now", new CompoundTag(), true))));
        }
        for (ContractBoard.Contract c : YardDeals.open(p.server, account)) {
            List<Action> b = new ArrayList<>(startButton(p, account, c));
            CompoundTag a = new CompoundTag(); a.putInt("cid", c.id);
            b.addAll(net.indcomplex.chain.ChainNet.button(p, c));   // 043 chain
            b.add(new Action("giveup", "Give up: pay back " + Money.fmt(c.advanced), a, true));
            boolean taken = YardDeals.taken(p.server.overworld(), c.id);
            out.add(row("navy" + c.id, YardDeals.name(c) + " for " + net.indcomplex.factions.Nation.shortName(Warships.nation(c.issuer)), "Pays " + Money.fmt(c.winBid) + ", " + Money.fmt(c.advanced)
                    + " paid so far. " + left(p, c) + ". The time runs only while you are online.", taken ? "" : "Not started yet.", b));
        }
        if (docks(p, account).stream().noneMatch(x -> Warships.ALL.keySet().stream().anyMatch(w -> ShipTypes.fits(ShipTypes.get(w), DockDef.get(x))))) return;
        boolean owner = Crew.role(p.server, account, p.getUUID()) == BizData.OWNER;
        for (YardDeals.Offer o : YardDeals.offers(p.server, account)) {
            ShipTypes.Type t = ShipTypes.get(o.ship().id());
            if (docks(p, account).stream().noneMatch(x -> ShipTypes.fits(t, DockDef.get(x)))) continue;
            String no = YardDeals.refusal(p, o.nation());
            CompoundTag a = new CompoundTag(); a.putString("ship", t.id()); a.putString("nation", o.nation());
            out.add(row("navyoffer" + t.id() + o.nation(), net.indcomplex.factions.Nation.shortName(o.nation()) + " orders: " + t.label(), "Pays " + Money.fmt(o.pay())
                    + ": " + (no != null ? "but " + no : !owner ? "ask the company owner to sign." : "10% when you sign, more after every stage, the rest when you hand her over."), "",
                    no == null && owner ? List.of(new Action("sign", "Sign for " + Money.fmt(o.pay()), a, true)) : List.of()));
        }
    }

    private void tradeRows(ServerPlayer p, String id, DockData.State st, List<Row> out) {
        if (!Warships.on() || Warships.ALL.keySet().stream().noneMatch(w -> ShipTypes.fits(ShipTypes.get(w), DockDef.get(id)))) return;
        for (Warships.Trade t : Warships.Trade.values()) {
            int n = st.crew.getOrDefault(t.id, 0);
            CompoundTag a = tag(id); a.putString("trade", t.id);
            List<Action> b = new ArrayList<>();
            if (n < Warships.TRADE_MAX) b.add(new Action("tradehire", "Hire", a, false));
            if (n > 0) b.add(new Action("tradefire", "Let one go", a, true));
            StringBuilder surf = new StringBuilder(), sub = new StringBuilder();
            for (int i = 0; i < ShipTypes.STAGES; i++) {
                if (Warships.trade(i) == t) surf.append(surf.length() == 0 ? "" : " and ").append(i + 1);
                if (Warships.tradeFor("sub_virginia", i) == t) sub.append(sub.length() == 0 ? "" : " and ").append(i + 1);
            }
            String stageNote = surf.length() == 0
                    ? "Nuclear submarines only: stage " + sub + " needs at least one."
                    : sub.toString().equals(surf.toString())
                        ? "Warships and submarines: stage " + surf + " needs at least one."
                        : "Warships: stage " + surf + " (submarines: stage " + sub + ") needs at least one.";
            out.add(row("trade" + id + t.id, t.title + " at " + DockDef.get(id).name + ": " + n, Money.fmt(Warships.TRADE_HIRE) + " to hire, then " + Money.fmt(Warships.TRADE_WAGE)
                    + " a game day each. " + stageNote, "", b));
        }
    }

    private void gearRows(ServerPlayer p, String account, String id, DockData.State st, String payer, List<Row> out) {
        DockDef d = DockDef.get(id);
        boolean fitsWarship = d != null && Warships.ALL.keySet().stream().anyMatch(w -> ShipTypes.fits(ShipTypes.get(w), d));
        boolean fitsSub = d != null && Warships.ALL.keySet().stream().anyMatch(w -> Warships.isSub(w) && ShipTypes.fits(ShipTypes.get(w), d));
        boolean selfBuild = Warships.ALL.keySet().stream().anyMatch(YardHook::can);
        if (!Warships.on() || !fitsWarship || st.stage >= ShipTypes.STAGES || !Warships.is(st.ship) && (!st.ship.isEmpty() || !selfBuild && YardDeals.open(p.server, account).stream().allMatch(c -> YardDeals.taken(p.server.overworld(), c.id)))) return;
        var have = YardDeals.gear(p.server.overworld(), d);
        List<net.indcomplex.machine.MachineType> wantGear;
        if (Warships.isSub(st.ship)) {
            wantGear = new ArrayList<>(Warships.SUB_GEAR);
            if (!wantGear.contains(net.indcomplex.machine.MachineType.FITTING_BAY)) wantGear.add(net.indcomplex.machine.MachineType.FITTING_BAY);
        } else if (Warships.is(st.ship)) {
            wantGear = Warships.GEAR;
        } else {
            wantGear = fitsSub ? Warships.ALL_GEAR : Warships.GEAR;
        }
        for (var m : wantGear) if (!have.contains(m)) {
            boolean subOnly = !Warships.GEAR.contains(m);
            CompoundTag a = tag(id); a.putString("gear", m.id);
            out.add(row(id + m.id, m.display + " for " + d.name, Money.fmt(m.price) + ". Set it down at the dock (" + m.sizeText() + " blocks). Hartmann Machine Tools sells it too.",
                    "No " + m.display + " here. " + (subOnly ? "Nuclear submarines" : "Warships") + " cannot be built without it.", List.of(new Action("gear", "Buy for " + Money.fmt(m.price) + " (paid by " + payer + ")", a, true))));
        }
    }

    private Outcome warshipPress(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.equals("paydebt")) {
            long owed = YardDeals.owed(p.server, p.getUUID());
            if (owed <= 0) return Outcome.yes("You owe nothing.");
            long paid = YardDeals.payDebt(p.server, p.getUUID(), Long.MAX_VALUE);
            if (paid <= 0) return Outcome.no("Your personal account has nothing to pay toward the " + Money.fmt(owed) + " debt.");
            long left = YardDeals.owed(p.server, p.getUUID());
            return Outcome.yes("Paid " + Money.fmt(paid) + (left > 0 ? ". " + Money.fmt(left) + " still owed." : ". Your ship order debt is clear."));
        }
        if (action.equals("sign")) {
            if (Crew.role(p.server, account, p.getUUID()) != BizData.OWNER) return Outcome.no("Only an owner of the company can sign a warship contract.");
            String why = YardDeals.sign(p, account, docks(p, account), args.getString("ship"), args.getString("nation"));
            if (why == null && YardDeals.lastSignedId > 0) net.indcomplex.chain.ChainNet.open(p, YardDeals.lastSignedId);   // 043 chain
            return why == null ? Outcome.yes("Signed. The first 10% is on the account.") : Outcome.no(why);
        }
        ContractBoard.Contract c = YardDeals.open(p.server, account).stream().filter(x -> x.id == args.getInt("cid")).findFirst().orElse(null);
        if (c == null) return Outcome.no("That order is gone.");
        if (!p.getUUID().equals(c.winner) && Crew.role(p.server, account, p.getUUID()) != BizData.OWNER) return Outcome.no("Only the owner or " + c.winnerName + ", who signed it, can give it up.");
        String why = YardDeals.giveUp(p, account, c.id);
        return why == null ? Outcome.yes("The order is given up. The hull and her parts stay in the dock.") : Outcome.no(why);
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        for (String id : docks(p, account)) {
            DockData.State st = state(p, id);
            DockDef d = DockDef.get(id);
            out.add(row("crew" + id, "Welders at " + d.name + ": " + st.welders, Money.fmt(DockOps.HIRE) + " to hire, then " + Money.fmt(DockOps.WAGE) + " a game day each.", "", crewButtons(d, st)));
            tradeRows(p, id, st, out);
        }
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        String payer = Crew.bizId(account).isEmpty() ? "you" : "the company";
        for (String id : docks(p, account)) {
            DockData.State st = state(p, id);
            gearRows(p, account, id, st, payer, out);
            long all = allParts(p, st);   // 040 parity: every part of this stage in one press
            if (all > 0 && missing(st).size() > 1) {
                CompoundTag t = new CompoundTag();
                t.putString("dock", id);
                t.putLong("shown", all);
                out.add(row(id + "allparts", "All parts for this stage", Money.fmt(all) + ". Parts that cannot be bought are not in this price.", "A ship is waiting for parts.",
                        List.of(new Action("buyall", "Buy all for " + Money.fmt(all) + " (paid by " + payer + ")", t, true))));
            }
            missing(st).forEach((part, n) -> {
                long price = price(p, st, part) * n;
                CompoundTag a = new CompoundTag();
                a.putString("dock", id);
                a.putString("part", part);
                a.putLong("shown", price);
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
        if (action.equals("chain")) return net.indcomplex.chain.ChainNet.open(p, args.getInt("cid"));   // 043 chain
        if (action.equals("sign") || action.equals("giveup") || action.equals("paydebt")) return warshipPress(p, account, action, args);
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
            int cid = args.getInt("cid");
            ContractBoard.Contract c = won(p, account).stream().filter(x -> x.id == cid).findFirst()
                    .orElseGet(() -> YardDeals.open(p.server, account).stream().filter(x -> x.id == cid).findFirst().orElse(null));
            if (c == null) return Outcome.no("That ship order is gone.");
            if (Warships.is(type(c)) ? YardDeals.taken(lv, c.id) : docks(p, account).stream().anyMatch(x -> type(c).equals(state(p, x).ship))) return Outcome.no("She is being built already.");
            String why = DockOps.start(lv, DockDef.get(id), st, type(c), p);
            return why == null ? Outcome.yes("The keel is laid. Next: hire welders and buy the parts.") : Outcome.no(why);
        }
        if (action.equals("launch")) {
            String why = DockOps.launch(lv, DockDef.get(id), st, "sell");
            return why == null ? Outcome.yes(Warships.is(st.ship) ? "The dock is flooding. Stand at the middle of the dock until she has left, then you are paid." : "The dock is flooding. She is sold when she leaves.") : Outcome.no(why);
        }
        if (action.equals("welder")) {
            String why = Crew.as(p, account, () -> Welders.hire(lv, DockDef.get(id), st, p));
            return why == null ? Outcome.yes("Welder hired.") : Outcome.no(why);
        }
        if (action.equals("tradehire") || action.equals("tradefire")) {
            Warships.Trade t = Warships.Trade.of(args.getString("trade"));
            if (t == null) return Outcome.no("That button does nothing here.");
            if (action.equals("tradefire")) { YardDeals.fire(lv, st, t); return Outcome.yes(t.title + " let go."); }
            String why = Crew.as(p, account, () -> YardDeals.hire(lv, DockDef.get(id), st, p, t));
            return why == null ? Outcome.yes(t.title + " hired.") : Outcome.no(why);
        }
        if (action.equals("gear")) {
            var m = Warships.ALL_GEAR.stream().filter(x -> x.id.equals(args.getString("gear"))).findFirst().orElse(null);
            if (m == null || !Warships.on()) return Outcome.no("That button does nothing here.");
            if (!Crew.debit(p.server, account, m.price, m.display)) return Outcome.no((Crew.bizId(account).isEmpty() ? "You need " : "The company needs ") + Money.fmt(m.price) + ".");
            var stack = net.indcomplex.machine.ListPaid.stamp(new net.minecraft.world.item.ItemStack(ShipParts.item("indcomplex:" + m.id)), m.price);
            if (!p.getInventory().add(stack) && !stack.isEmpty()) { var drop = p.drop(stack, false); if (drop != null) drop.setUnlimitedLifetime(); }
            return Outcome.yes("Bought. Set it down at the dock.");
        }
        if (action.equals("fire")) { Welders.fire(lv, st); return Outcome.yes("Welder let go."); }
        if (action.equals("buyall")) {
            long all = allParts(p, st);
            if (all <= 0) return Outcome.no("Nothing to buy.");
            if (all > args.getLong("shown")) return Outcome.no("The price is now " + Money.fmt(all) + ". Press again.");
            if (!Crew.debit(p.server, account, all, "Ship parts for one stage")) return Outcome.no("You need " + Money.fmt(all) + ".");
            missing(st).forEach((part, n) -> { if (price(p, st, part) > 0) bought(p, account, st, part, n); });
            DockData.get(lv).setDirty();
            return Outcome.yes("Bought into the dock for " + Money.fmt(all) + ".");
        }
        if (action.equals("buy")) {
            String part = args.getString("part");
            int n = missing(st).getOrDefault(part, 0);
            long price = price(p, st, part) * n;
            if (price <= 0) return Outcome.no("Nothing to buy.");
            if (args.contains("shown") && price > args.getLong("shown")) return Outcome.no("The price is now " + Money.fmt(price) + ". Press again.");
            if (!Crew.debit(p.server, account, price, "Ship parts: " + n + "x " + Prices.nice(full(part)))) return Outcome.no("You need " + Money.fmt(price) + ".");
            bought(p, account, st, part, n);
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
                    if (Warships.is(type(c)) ? YardDeals.taken(lv, c.id) : docks(boss, account).stream().anyMatch(x -> type(c).equals(state(boss, x).ship))) continue;
                    if (DockOps.start(lv, def, st, type(c), boss) != null) continue;
                    ManageData.get(boss.server).contracts.put(c.id, account);
                    ManageData.get(boss.server).log(account, "Manager started a ship for order #" + c.id);
                    return true;
                }
                ManageData d = ManageData.get(boss.server);
                boolean waiting = !orders.isEmpty() || ContractBoard.get(boss.server).contracts.stream()
                        .anyMatch(c -> c.launchOnly && c.state == ContractBoard.S_BIDDING && account.equals(d.contracts.get(c.id))
                                && (c.bids.containsKey(boss.getUUID()) || !Crew.bizId(account).isEmpty() && c.bids.keySet().stream().anyMatch(u -> net.indcomplex.business.Business.canUse(boss.getUUID(), u))));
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
            if (Warships.is(st.ship) ? YardDeals.deal(boss.server, st) == null : orders.stream().noneMatch(c -> type(c).equals(st.ship))) continue;
            if (st.stage >= ShipTypes.STAGES) {
                if (DockOps.launch(lv, def, st, "sell") == null) return true;
                continue;
            }
            if (st.welders == 0 && Crew.room(boss.server, account) >= DockOps.HIRE && Crew.as(boss, account, () -> Welders.hire(lv, def, st, boss)) == null) {
                Crew.used(boss.server, account, DockOps.HIRE, "welder hiring fee");
                return true;
            }
            if (Warships.is(st.ship)) {   // 043 yard: the trade this stage needs
                Warships.Trade t = Warships.tradeFor(st.ship, st.stage);
                if (st.crew.getOrDefault(t.id, 0) == 0 && Crew.room(boss.server, account) >= Warships.TRADE_HIRE && Crew.as(boss, account, () -> YardDeals.hire(lv, def, st, boss, t)) == null) {
                    Crew.used(boss.server, account, Warships.TRADE_HIRE, t.title + " hiring fee");
                    return true;
                }
            }
            for (var e : missing(st).entrySet()) {
                long each = price(boss, st, e.getKey());
                int n = each <= 0 ? 0 : (int) Math.min(e.getValue(), Crew.room(boss.server, account) / each);
                if (n <= 0 || !Roster.api.spend(boss.server, account, each * n, n + "x " + Prices.nice(full(e.getKey())))) continue;
                bought(boss, account, st, e.getKey(), n);
                DockData.get(lv).setDirty();
                ManageData.get(boss.server).log(account, "Manager bought ship parts into the dock");
                return true;
            }
        }
        return false;
    }
}
