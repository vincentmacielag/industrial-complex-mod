/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mining;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.PriceRules;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.Saturation;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class MineStaff extends StaffLine {
    public MineStaff() { super("mines", "Mines and quarries"); }

    @Override public boolean on() { return super.on() && OreApi.on(); }

    private static List<OreData.Plot> plots(ServerPlayer p, String account) {
        String id = Crew.cargoId(account);
        return OreData.get(p.server).plots.values().stream().filter(x -> x.account.equals(id)).toList();
    }

    @Override public boolean runs(ServerPlayer p, String account) { return !plots(p, account).isEmpty(); }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        for (OreData.Plot x : plots(p, account)) {
            MineSites.Site s = MineSites.byId(x.site);
            boolean still = x.still();   // 040 parity2
            out.add(row(x.pad, (s == null ? x.site : s.name) + ": " + x.miners.size() + " miners, " + x.robots + " robots", still ? "paused" : x.status.isEmpty() ? "working" : x.status,
                    x.status.isEmpty() || still ? "" : "A mine has stopped: " + x.status + ".", crewButtons(x)).asGoing(!still && x.status.isEmpty() && (x.miners.size() > 0 || x.robots > 0)));
            if (net.indcomplex.core.Lanes.on("parity2")) out.add(pauseRow(p, x));
        }
    }

    // 040 parity2: below
    static net.indcomplex.economy.ContractBoard.Contract contract(net.minecraft.server.MinecraftServer s, OreData.Plot x) {
        MineSites.Site site = MineSites.byId(x.site);
        if (site == null) return null;
        java.util.Set<String> digs = new java.util.HashSet<>();
        for (int i = 0; i < 4; i++) for (ItemStack o : OreWork.haul(site, 64, i)) digs.add(Prices.idOf(o.getItem()));
        String account = x.account.startsWith("biz:") ? "b:" + x.account.substring(4) : "p:" + x.account;
        return net.indcomplex.economy.ContractBoard.get(s).contracts.stream().filter(c -> c.state == net.indcomplex.economy.ContractBoard.S_AWARDED && c.winner != null && digs.contains(c.item)
                && Crew.role(s, account, c.winner) >= net.indcomplex.business.BizData.EMPLOYEE).min(java.util.Comparator.comparingLong(c -> c.deliverBy)).orElse(null);
    }

    private static Action pause(OreData.Plot x, int to, String label, String ask) {
        net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
        a.putString("pad", x.pad);
        a.putInt("to", to);
        if (!ask.isEmpty()) a.putString("ask", ask);
        return new Action("pause", label, a, !ask.isEmpty());
    }

    private Row pauseRow(ServerPlayer p, OreData.Plot x) {
        var c = contract(p.server, x);
        String need = c == null ? "" : "the won contract for " + c.qty + " " + Prices.nice(c.item) + ", " + Math.max(0, (c.deliverBy - Bank.now(p.server)) / 1200) + " min left";
        String rent = x.rented ? " The rent runs on." : "";
        if (x.pause == 1) return row(x.pad + ":pause", "Paused", "Nobody digs and nobody is paid." + rent, c == null ? "" : "Paused while a contract needs this ore: " + need + ".",
                List.of(pause(x, 0, "Start again", "")));
        if (x.pause == 2) return row(x.pad + ":pause", "Pauses by itself later", "It digs on for " + (need.isEmpty() ? "the last contract" : need) + ", then stops.", "",
                List.of(pause(x, 0, "Do not pause", ""), pause(x, 1, "Pause now", "This stops the ore for " + (need.isEmpty() ? "your contract" : need) + ". Pause now?")));
        return row(x.pad + ":pause", "Running", c == null ? "Pause it to stop digging and wages." + rent : "Its ore is wanted for " + need + ".", "", c == null ? List.of(pause(x, 1, "Pause this mine", ""))
                : List.of(pause(x, 2, "Pause after the contract", ""), pause(x, 1, "Pause now", "This stops the ore for " + need + ". Pause now?")));
    }

    private static List<Action> crewButtons(OreData.Plot x) {
        List<Action> a = new ArrayList<>();
        if (net.indcomplex.minemgmt.MineMgmt.on()) a.add(button("client:mine", "Open mine page", "pad", x.pad));
        if (x.miners.size() < OreWork.MAX_MINERS) a.add(button("miner", "Hire miner", "pad", x.pad));
        if (!x.miners.isEmpty()) a.add(sure("fire", "Fire miner", "pad", x.pad));
        return a;
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        for (OreData.Plot x : plots(p, account)) {
            MineSites.Site s = MineSites.byId(x.site);
            out.add(row("crew" + x.pad, "Miners at " + (s == null ? x.site : s.name) + ": " + x.miners.size(), "Paid per game day of work.", "", crewButtons(x)));
        }
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.equals("pause")) {   // 040 parity2
            for (OreData.Plot x : plots(p, account)) if (x.pad.equals(args.getString("pad"))) {
                int to = args.getInt("to");
                if (to < 0 || to > 2) break;
                if (to == 1 && x.pause != 1 && !args.contains("ask") && contract(p.server, x) != null) return Outcome.no("A won contract needs this ore. Look at the page again and choose.");
                x.pause = to;
                OreData.get(p.server).setDirty();
                return Outcome.yes(to == 0 ? "Digging again." : to == 1 ? "Paused. Nobody digs and nobody is paid." : "It pauses when the contract is done.");
            }
            return Outcome.no("No such mine plot of yours.");
        }
        if (!action.equals("miner") && !action.equals("fire")) return super.press(p, account, action, args);
        for (OreData.Plot x : plots(p, account)) {
            if (!x.pad.equals(args.getString("pad"))) continue;
            var claim = OreWork.claim(p.server, x.pad);
            if (claim == null) break;
            return Outcome.yes(action.equals("miner") ? OreWork.hire(p, claim) : OreWork.dismiss(p, claim));
        }
        return Outcome.no("No such mine plot of yours.");
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (!on() || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        for (OreData.Plot x : plots(boss, account)) {
            if (!OreWork.FULL.equals(x.status)) continue;
            long day = Bank.day(boss.server), total = 0;
            List<ItemStack> store = CargoData.get(boss.server).store(Crew.cargoId(account), OreApi.key(x.site));
            // at most 8 stacks a round, at what a sale into the same market pays, less the seller's tenth
            int sold = 0;
            for (var it = store.iterator(); it.hasNext() && sold < 8; ) {
                ItemStack st = it.next();
                String id = Prices.idOf(st.getItem());
                long base = Prices.base(id);
                if (st.isEmpty() || base <= 0) continue;
                long v = Math.round(PriceRules.value(st) * Saturation.batchMult(id, day, base, st.getCount()) * st.getCount() * 0.9);
                if (Roster.api.boss(boss.server, account) == null && total + v > net.indcomplex.manage.AwayCap.room(boss.server, account)) {
                    if (total == 0) net.indcomplex.manage.AwayCap.fits(boss.server, account, v);
                    break;   // the offline limit: the ore stays
                }
                total += v;
                Saturation.record(id, day, st.getCount());
                it.remove();
                sold++;
            }
            if (sold == 0) continue;
            CargoData.get(boss.server).setDirty();
            Crew.credit(boss.server, account, total, "Ore sold by your manager");
            net.indcomplex.hq.my.PlaceBook.take(boss.server, "mine:" + x.pad, total);
            ManageData.get(boss.server).log(account, "Manager sold " + sold + " stacks of ore for " + Money.fmt(total));
            return true;
        }
        return false;
    }
}
