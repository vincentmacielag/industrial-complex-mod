/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arms;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class ArmsStaff extends StaffLine {
    public ArmsStaff() { super("defense", "Defense runs"); }

    @Override protected List<StaffRole> roles() { return List.of(StaffRole.COURIER); }
    @Override public boolean runs(ServerPlayer p, String account) { return Crew.person(account) != null; }

    private static long today(ServerPlayer p) { return net.indcomplex.core.Days.of(p.serverLevel()); }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        ManageData.Account a = ManageData.get(p.server).peek(account);
        for (ManageData.Run r : a.runs)
            if (r.kind.equals("courier")) out.add(row("run" + r.hire, r.title, "pays " + Money.fmt(r.pay) + ", about " + (r.left / 1200 + 1) + " min left", "", List.of()).asGoing(true));
        ArmsData.P pd = ArmsData.get(p.server).players.get(p.getUUID());
        if (Roster.api.count(p.server, account, StaffRole.COURIER) == 0) return;
        for (Runs.Offer o : Runs.offers(p.server.overworld(), today(p))) {
            if (pd != null && pd.done.contains(o.key())) continue;
            List<Action> b = new ArrayList<>();
            CompoundTag t = new CompoundTag();
            t.putString("key", o.key());
            b.add(new Action("accept", "Send courier with my goods", t, true));
            out.add(row(o.key(), "Run for " + Runs.goodsText(o.goods()), "Pays " + Money.fmt(o.ownReward()) + ". The goods are taken from your inventory now. If caught they are lost, nothing is paid and your standing falls.", "", b));
        }
    }

    // 0362 fencerun: below
    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        if (net.indcomplex.fencerun.FenceRun.on()) out.add(row("fencesell", "Sell stolen goods", "A courier takes stolen goods and marked cash to a fence for a cut.", "",
                List.of(new Action("fencesell", "Send courier to sell", new CompoundTag(), false))));
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.equals("fencesell") && net.indcomplex.fencerun.FenceRun.on()) { net.indcomplex.fencerun.FenceRun.sync(p, ""); return Outcome.yes(""); }   // 0362 fencerun
        if (!action.equals("accept")) return super.press(p, account, action, args);
        ManageData d = ManageData.get(p.server);
        ManageData.Account a = d.of(account);
        ArmsData ad = ArmsData.get(p.server);
        ArmsData.P pd = ad.of(p.getUUID());
        Runs.Offer o = null;
        for (Runs.Offer x : Runs.offers(p.server.overworld(), today(p))) if (x.key().equals(args.getString("key"))) o = x;
        if (o == null || pd.done.contains(o.key())) return Outcome.no("That job is gone.");
        for (ManageData.Hire h : a.staff) {
            if (!h.role.equals(StaffRole.COURIER.name()) || a.runs.stream().anyMatch(r -> r.hire == h.id) || net.indcomplex.fencerun.FenceRun.busy(p.server, h.id)) continue;   // 0362 fencerun
            for (String g : o.goods()) {
                String[] w = g.split("\\|");
                if (Runs.countItem(p, w[0]) < Integer.parseInt(w[1])) return Outcome.no("You need the goods in your inventory: " + Runs.goodsText(o.goods()) + ".");
            }
            for (String g : o.goods()) {
                String[] w = g.split("\\|");
                Runs.takeItem(p, w[0], Integer.parseInt(w[1]));
            }
            pd.done.add(o.key());
            pd.addHeat(p.serverLevel().getGameTime(), 1);
            ad.setDirty();
            ManageData.Run r = new ManageData.Run();
            r.kind = "courier"; r.hire = h.id; r.key = o.key(); r.note = o.buyer(); r.pay = o.ownReward(); r.deposit = o.value();
            r.title = h.name + ": run to " + o.x() + ", " + o.z();
            // there and back at walking-van speed, at least three minutes
            r.left = Math.max(3600, Math.round(Runs.dropDistance(p.server.overworld(), o.x(), o.z()) * 2 / 7.0 * 20));
            a.runs.add(r);
            d.setDirty();
            return Outcome.yes(h.name + " is on the way with your goods.");
        }
        return Outcome.no("Your courier is busy, or you have none.");
    }

    /** A run can be caught and costs standing: it waits for the owner, as before. */
    @Override public boolean away() { return false; }

    @Override public void timers(ServerPlayer boss, String account, long ticks) {
        ManageData d = ManageData.get(boss.server);
        for (var it = d.of(account).runs.iterator(); it.hasNext(); ) {
            ManageData.Run r = it.next();
            if (!r.kind.equals("courier")) continue;
            r.left -= ticks;
            d.setDirty();
            if (r.left > 0) continue;
            it.remove();
            ArmsData ad = ArmsData.get(boss.server);
            ArmsData.P pd = ad.of(boss.getUUID());
            ArmsData.Run run = new ArmsData.Run();
            run.side = r.note; run.value = r.deposit; run.mode = "own";
            double chance = Runs.courierChance(pd, run, boss.serverLevel().getGameTime());
            if (new Random(boss.serverLevel().getGameTime() * 31 + r.key.hashCode()).nextDouble() >= chance) {
                Crew.credit(boss.server, account, r.pay, "Courier run");
                pd.runsOk++; pd.runEarned += r.pay;
                d.log(account, r.title + ": delivered, " + Money.fmt(r.pay));
                boss.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Staff] Your courier delivered: " + Money.fmt(r.pay) + "."));
            } else {
                pd.runsCaught++;
                Hooks.addStanding.add(boss, Runs.catcher(run), (int) -(12 + Math.min(18, r.deposit / 500)), "Courier caught gun running");
                pd.addHeat(boss.serverLevel().getGameTime(), 25);
                d.log(account, r.title + ": caught, nothing paid");
                boss.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Staff] Your courier was caught. Nothing is paid and your standing fell."));
            }
            ad.setDirty();
        }
    }
}
