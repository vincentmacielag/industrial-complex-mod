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
            out.add(row(x.pad, (s == null ? x.site : s.name) + ": " + x.miners.size() + " miners, " + x.robots + " robots", x.status.isEmpty() ? "working" : x.status,
                    x.status.isEmpty() ? "" : "A mine has stopped: " + x.status + ".", crewButtons(x)).asGoing(x.status.isEmpty() && (x.miners.size() > 0 || x.robots > 0)));
        }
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
