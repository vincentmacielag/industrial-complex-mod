/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.haul;

import net.indcomplex.business.Business;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.Mode;
import net.indcomplex.core.CompanyKind;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class HaulStaff extends StaffLine {
    /** Fuel of one load, as a part of its pay: not given back. */
    private static final int FUEL_PERCENT = 15;

    public HaulStaff() { super("haul", "Hauling"); }

    @Override public boolean on() { return super.on() && Haul.on(); }
    @Override protected List<StaffRole> roles() { return List.of(StaffRole.DRIVER); }

    private static CargoData.Vehicle freeTruck(ServerPlayer p, String account) {
        CargoEngine g = Cargo.engine(p.server);
        String id = Crew.cargoId(account);
        for (CargoData.Vehicle v : CargoData.get(p.server).vehicles.values())
            if (v.account.equals(id) && v.type.mode == Mode.TRUCK && v.condition > 0 && v.route.isEmpty() && g.jobOf(v.id) == null && !Crew.reserved(p.server, v.id)) return v;
        return null;
    }

    @Override public boolean runs(ServerPlayer p, String account) {
        if (Roster.api.count(p.server, account, StaffRole.DRIVER) > 0) return true;
        String id = Crew.cargoId(account);
        return CargoData.get(p.server).vehicles.values().stream().anyMatch(v -> v.account.equals(id) && v.type.mode == Mode.TRUCK);
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        for (ManageData.Run r : ManageData.get(p.server).peek(account).runs)
            if (r.kind.equals("haul")) out.add(row("run" + r.hire, r.title, "pays " + Money.fmt(r.pay) + ", about " + (r.left / 1200 + 1) + " min of driving left", "", List.of()).asGoing(true));
        if (out.isEmpty()) {
            String words = Roster.api.count(p.server, account, StaffRole.DRIVER) == 0 ? "No driver is hired (Staff page). You can haul a load yourself from the Tablet app Hauling."
                    : !ManageData.get(p.server).peek(account).auto ? "Automatic is off, so your drivers take nothing. Turn it on, or haul yourself from the Tablet app Hauling."
                    : "A hired driver takes the next good offer by himself.";
            net.minecraft.nbt.CompoundTag to = new net.minecraft.nbt.CompoundTag();   // 040 parity2: the button that goes with the words
            boolean none = Roster.api.count(p.server, account, StaffRole.DRIVER) == 0;
            if (none) to.putString("page", "STAFF"); else to.putString("app", "hauling");
            out.add(row("none", "No load on the road", words, "", List.of(new net.indcomplex.hq.Action(none ? "client:page" : "client:app", none ? "Open Staff" : "Open Hauling", to, false))));
        }
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        if (Roster.api.count(p.server, account, StaffRole.DRIVER) == 0) return;
        String id = Crew.cargoId(account);
        if (CargoData.get(p.server).vehicles.values().stream().noneMatch(v -> v.account.equals(id) && v.type.mode == Mode.TRUCK))
            {
            net.minecraft.nbt.CompoundTag to = new net.minecraft.nbt.CompoundTag();
            to.putString("app", "cargo");
            out.add(row("truck", "The driver needs a truck", "Buy one, or register your own, in the Shipping co. app.", "The driver has no truck.", List.of(new net.indcomplex.hq.Action("client:app", "Open Shipping co.", to, false))));
        }
    }

    /** A driver without a run takes the best paying offer. */
    @Override public boolean work(ServerPlayer boss, String account) {
        if (!on()) return false;
        ManageData d = ManageData.get(boss.server);
        ManageData.Account a = d.of(account);
        for (ManageData.Hire h : a.staff) {
            if (!h.role.equals(StaffRole.DRIVER.name()) || a.runs.stream().anyMatch(r -> r.hire == h.id)) continue;
            CargoData.Vehicle truck = freeTruck(boss, account);
            if (truck == null) return false;
            // a worn truck is repaired before it goes out again, out of the same account
            if (truck.condition <= 50 && !Cargo.engine(boss.server).repair(truck.account, boss.getUUID(), truck.id).ok()) return false;
            HaulData.Job best = null;
            for (HaulData.Job j : Haul.board(boss)) if (best == null || j.pay > best.pay) best = j;
            if (best == null) return false;
            boolean shipping = CompanyKind.is(Crew.bizId(account), "shipping");
            long pay = shipping ? HaulPay.shipping(best.pay) : best.pay, deposit = HaulPay.deposit(pay);
            long fuel = pay * FUEL_PERCENT / 100;
            if (deposit + fuel > Crew.room(boss.server, account) || Crew.balance(boss.server, account) < deposit + fuel) return false;
            if (!Crew.debit(boss.server, account, deposit, "Haul deposit, load #" + best.id)) return false;
            Crew.debit(boss.server, account, fuel, "Haul fuel, load #" + best.id);
            Crew.used(boss.server, account, deposit + fuel, "haul deposit (comes back) and fuel");
            truck.condition = Math.max(1, truck.condition - 2);
            CargoData.get(boss.server).setDirty();
            HaulData hd = HaulData.get(boss.server);
            for (var board : hd.boards.values()) board.remove(best);
            hd.setDirty();
            ManageData.Run r = new ManageData.Run();
            r.kind = "haul"; r.key = boss.getUUID().toString(); r.hire = h.id; r.vehicle = truck.id; r.pay = pay; r.deposit = deposit;
            r.title = h.name + ": " + best.tonnes + " t " + best.goods + " to the " + best.toName;
            r.left = Math.round(best.distance() * HaulPay.ROAD / HaulPay.SPEED * 20) + 2L * HaulPay.LOAD_TICKS;
            a.runs.add(r);
            net.indcomplex.manage.AwayCap.count(boss.server, account, deposit);   // a deposit is not a cost: it neither makes room nor takes it
            d.setDirty();
            d.log(account, "Driver " + h.name + " took a load, pays " + Money.fmt(pay));
            return true;
        }
        return false;
    }

    @Override public void timers(ServerPlayer boss, String account, long ticks) {
        ManageData d = ManageData.get(boss.server);
        for (var it = d.of(account).runs.iterator(); it.hasNext(); ) {
            ManageData.Run r = it.next();
            if (!r.kind.equals("haul")) continue;
            r.left -= ticks;
            d.setDirty();
            if (r.left > 0 || !net.indcomplex.manage.AwayCap.fits(boss.server, account, r.pay)) continue;
            it.remove();   // closed before the money moves: it can only be paid once
            Crew.credit(boss.server, account, r.deposit + r.pay, "Haul pay and deposit");
            net.indcomplex.manage.Away.booked(boss.server, account, -r.deposit);   // the deposit coming back is not earnings,
            net.indcomplex.manage.AwayCap.count(boss.server, account, -r.deposit);   // also inside quietly, which counted it with the pay
            d.log(account, r.title + ": paid " + Money.fmt(r.pay));
        }
    }
}
