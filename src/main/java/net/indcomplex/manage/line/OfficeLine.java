/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage.line;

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

public final class OfficeLine extends StaffLine {
    public OfficeLine() { super("office", "Office"); }

    @Override public boolean runs(ServerPlayer p, String account) { return Crew.role(p.server, account, p.getUUID()) >= 0; }
    @Override protected List<StaffRole> roles() { return List.of(StaffRole.MANAGER); }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        ManageData.Account a = ManageData.get(p.server).peek(account);
        boolean manager = Roster.api.count(p.server, account, StaffRole.MANAGER) > 0;
        String what = !a.auto ? "Off: no hired person takes or starts new work (orders, drivers, cargo, launch jobs). Work already running finishes."
                : manager ? "Your staff take and run jobs by themselves." : "Hire a manager (Staff page) to have jobs accepted for you.";
        out.add(row("auto", "Automatic: " + (a.auto ? "on" : "off"), what, "", List.of(Action.of("auto", a.auto ? "Turn off" : "Turn on"))));
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) { net.indcomplex.managerbuy.Supplies.rows(p, account, out); }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        net.indcomplex.managerbuy.Supplies.waiting(p, account, out);
        ManageData.Account a = ManageData.get(p.server).peek(account);
        if (!a.staff.isEmpty() && Crew.room(p.server, account) <= 0)
            out.add(row("limit", "Staff cannot buy anything more today", "Limit " + Money.fmt(a.limit) + " a game day", "Your staff reached today's spending limit.", limitButtons()));
    }

    @Override protected void money(ServerPlayer p, String account, List<Row> out) {
        ManageData.Account a = ManageData.get(p.server).peek(account);
        long wages = 0;
        for (ManageData.Hire h : a.staff) for (StaffRole r : StaffRole.values()) if (r.name().equals(h.role)) wages += r.wage;
        out.add(row("balance", "Balance " + Money.fmt(Crew.balance(p.server, account)), "Wages " + Money.fmt(wages) + " per game day. A manager also takes 10% of the pay of jobs accepted for you (launch jobs your Launch Director takes included).", "", List.of()));
        out.add(row("limit", "Staff may spend " + Money.fmt(a.limit) + " a game day", Money.fmt(a.limit - Crew.room(p.server, account)) + " spent today", "", limitButtons()));
        for (int i = 0; i < a.log.size(); i++) out.add(row("log" + i, a.log.get(i), "Staff", "", List.of()));
        // every payment in and out of this account, so orders, trips, deals, ore and launches can all be followed
        List<String> all;
        var person = Crew.person(account);
        if (person != null) all = net.indcomplex.economy.EconData.get(p.server).hist.getOrDefault(person, List.of());
        else {
            var b = net.indcomplex.business.BizData.get(p.server).biz.get(Crew.bizId(account));
            all = b == null ? List.of() : b.log;
        }
        for (int i = 0; i < Math.min(15, all.size()); i++) out.add(row("book" + i, all.get(i), "Account", "", List.of()));
    }

    private static List<Action> limitButtons() {
        List<Action> l = new ArrayList<>();
        l.add(button("limit", "Lower limit", "step", -1));
        l.add(button("limit", "Raise limit", "step", 1));
        return l;
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        if (action.startsWith("sup_")) return net.indcomplex.managerbuy.Supplies.press(p, account, action, args);
        ManageData d = ManageData.get(p.server);
        ManageData.Account a = d.of(account);
        if (action.equals("auto")) {
            a.auto = !a.auto;
            d.setDirty();
            return Outcome.yes("Automatic is " + (a.auto ? "on." : "off."));
        }
        if (action.equals("limit")) {
            long[] steps = {0, 5_000, 10_000, 25_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 2_500_000};
            int i = 0;
            while (i < steps.length - 1 && steps[i] < a.limit) i++;
            a.limit = steps[Math.max(0, Math.min(steps.length - 1, i + args.getInt("step")))];
            d.setDirty();
            return Outcome.yes("Staff may spend " + Money.fmt(a.limit) + " a game day.");
        }
        return super.press(p, account, action, args);
    }
}
