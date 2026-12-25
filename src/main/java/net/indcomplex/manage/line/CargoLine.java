/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage.line;

import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.Result;
import net.indcomplex.economy.Money;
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

public final class CargoLine extends StaffLine {
    public CargoLine() { super("cargo", "Cargo fleet"); }

    @Override public boolean on() { return super.on() && net.indcomplex.core.Lanes.on("cargo"); }

    private static List<CargoData.Vehicle> fleet(ServerPlayer p, String account) {
        String id = Crew.cargoId(account);
        return CargoData.get(p.server).vehicles.values().stream().filter(v -> v.account.equals(id)).toList();
    }

    @Override public boolean runs(ServerPlayer p, String account) { return !fleet(p, account).isEmpty(); }

    private static boolean idle(CargoEngine g, ServerPlayer p, CargoData.Vehicle v) {
        return g.jobOf(v.id) == null && v.route.isEmpty() && !Crew.reserved(p.server, v.id);
    }

    private static final java.util.Map<String, java.util.Optional<CargoEngine.Load>> BEST = new java.util.HashMap<>();
    private static int bestTick = -1;

    private static CargoEngine.Load cached(ServerPlayer p, CargoEngine g, CargoData.Vehicle v) {
        if (p.server.getTickCount() != bestTick) { bestTick = p.server.getTickCount(); BEST.clear(); }
        return BEST.computeIfAbsent(v.account + "|" + v.type + "|" + v.place + "|" + v.condition, k -> java.util.Optional.ofNullable(best(g, v, Long.MAX_VALUE))).orElse(null);
    }

    /** The load that leaves the most money for this vehicle, or null. */
    private static CargoEngine.Load best(CargoEngine g, CargoData.Vehicle v, long room) {
        CargoEngine.Load best = null;
        long gain = 0;
        for (CargoEngine.Load o : g.board(v.type.mode, v.account)) {
            CargoEngine.Plan plan = g.plan(v, o.from(), o.to(), true, false);
            if (plan.cost() <= room && plan.pay() - plan.cost() > gain) { gain = plan.pay() - plan.cost(); best = o; }
        }
        return best;
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        CargoEngine g = Cargo.engine(p.server);
        for (CargoData.Vehicle v : fleet(p, account)) {
            CargoData.Job j = g.jobOf(v.id);
            if (j != null) { out.add(row("v" + v.id, v.type.label + " #" + v.id, g.sentence(j), "", List.of()).asGoing(true)); continue; }
            if (Crew.reserved(p.server, v.id)) { out.add(row("v" + v.id, v.type.label + " #" + v.id, "Out with a hired driver", "", List.of()).asGoing(true)); continue; }
            CargoEngine.Load o = cached(p, g, v);
            if (o == null) { out.add(row("v" + v.id, v.type.label + " #" + v.id, "No load for it today", "", List.of())); continue; }
            CargoEngine.Plan plan = g.plan(v, o.from(), o.to(), true, false);
            var a = button("accept", "Accept", "offer", o.id());
            a.args().putInt("vehicle", v.id);
            out.add(row("v" + v.id, v.type.label + " #" + v.id + ": " + o.cargo(), "pays " + Money.fmt(plan.pay()) + ", costs " + Money.fmt(plan.cost()), v.status, List.of(a)));
        }
    }

    private static boolean hasCrew(ServerPlayer p, String account, String role) {
        CargoData d = CargoData.get(p.server);
        String id = Crew.cargoId(account);
        return d.crew.values().stream().anyMatch(c -> c.account.equals(id) && c.role.equals(role));
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        List<String> asked = new ArrayList<>();
        for (CargoData.Vehicle v : fleet(p, account)) {
            String role = v.type.mode.crewRole();
            if (hasCrew(p, account, role) || asked.contains(role)) continue;
            asked.add(role);
            out.add(row("crew:" + role, "Needs a " + role, "Paid per trip, nothing while waiting", "A vehicle has no " + role + ".", List.of(button("crew", "Hire " + role, "crew", role))));
        }
    }

    @Override protected void staff(ServerPlayer p, String account, List<Row> out) {
        String id = Crew.cargoId(account);
        for (CargoData.Crew c : CargoData.get(p.server).crew.values())
            if (c.account.equals(id)) out.add(row("man" + c.id, c.name + ", " + c.role, "Cargo crew, paid per trip", "", List.of(sure("dismiss", "Fire " + c.role, "man", c.id))));
    }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        CargoEngine g = Cargo.engine(p.server);
        Result r = switch (action) {
            case "accept" -> g.book(Crew.cargoId(account), p.getUUID(), args.getInt("vehicle"), args.getString("offer"), false);
            case "crew" -> g.hire(Crew.cargoId(account), p.getUUID(), args.getString("crew"));
            case "dismiss" -> g.fire(Crew.cargoId(account), p.getUUID(), args.getInt("man"));
            default -> Result.no("That button does nothing here.");
        };
        return r.ok() ? Outcome.yes(r.message()) : Outcome.no(r.message());
    }

    /** Trips whose record is gone without an end (old saves): forgotten, nothing taken. The share is taken in Crew.tripOver. */
    @Override public void timers(ServerPlayer boss, String account, long ticks) {
        ManageData d = ManageData.get(boss.server);
        CargoData c = CargoData.get(boss.server);
        if (d.trips.entrySet().removeIf(e -> e.getValue().startsWith(account + "|") && !c.jobs.containsKey(e.getKey()))) d.setDirty();
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (!on() || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        CargoEngine g = Cargo.engine(boss.server);
        for (CargoData.Vehicle v : fleet(boss, account)) {
            if (!idle(g, boss, v) || v.condition <= 0) continue;
            String role = v.type.mode.crewRole();
            if (!hasCrew(boss, account, role)) return g.hire(v.account, boss.getUUID(), role).ok();
            CargoEngine.Load o = best(g, v, Crew.room(boss.server, account));
            if (o == null) continue;
            CargoEngine.Plan plan = g.plan(v, o.from(), o.to(), true, false);
            long more = g.env.away(v.account) ? g.tripWages(v.type, plan.ticks()) : 0;   // away: double wages, inside the limit too
            if (plan.cost() + more > Crew.room(boss.server, account)) continue;
            if (!g.book(v.account, boss.getUUID(), v.id, o.id(), false).ok()) continue;
            Crew.used(boss.server, account, plan.cost() + more, "trip costs, " + o.cargo());
            CargoData.Job j = g.jobOf(v.id);
            ManageData d = ManageData.get(boss.server);
            if (j != null) d.trips.put(j.id, account + "|" + Math.max(0, plan.pay() - plan.cost()) / 10);
            d.setDirty();
            return true;
        }
        return false;
    }
}
