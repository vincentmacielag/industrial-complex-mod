/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Checks;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class OilSiteCheck {
    private OilSiteCheck() {}

    static void run(Checks.Report r) {
        record(r);
        plots(r);
        land(r);
        StaffCheck.run(r);
        OilUnitCheck.run(r);
        Facility.check(r);
        equipment(r);
        OilClear.check(r);
        net.indcomplex.manage.AwayCap.forceLimit = 0L;   // these measure wages and speed, not the offline money limit (offline, oilaway)
        try { away(r); } finally { net.indcomplex.manage.AwayCap.forceLimit = null; }
        OilFlat.check(r);
        desk(r);
        r.done();
    }

    private static void desk(Checks.Report r) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        OilSites d = OilSites.get(server);
        OilPlots.Plot p = OilPlots.all().stream().filter(x -> !d.sites.containsKey(x.id())).findFirst().orElse(null);
        if (p == null) { r.check("desk: an unsold plot to try", false); return; }
        var e = net.indcomplex.economy.EconData.get(server);
        var bd = net.indcomplex.business.BizData.get(server);
        UUID owner = new UUID(0, 7039), other = new UUID(0, 7040);
        var me = net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(), new com.mojang.authlib.GameProfile(owner, "DeskCheck"));
        var them = net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(), new com.mojang.authlib.GameProfile(other, "DeskOther"));
        long day = net.indcomplex.economy.Bank.day(server);
        int gas = Product.GASOLINE.ordinal(), jet = Product.JET.ordinal(), crude = Product.CRUDE.ordinal(), diesel = Product.DIESEL.ordinal();
        net.indcomplex.business.BizData.Biz b = new net.indcomplex.business.BizData.Biz();
        b.id = "deskcheck"; b.name = "Check"; b.balance = 1000;
        try {
            e.bal.put(owner, 0L);
            RefinerySite s = working(server, p, owner, "", 14);
            s.depot[crude] = 10; s.depot[gas] = 20; s.depot[jet] = 5;
            var two = new net.minecraft.nbt.CompoundTag();
            two.putInt("mask", 1 << gas | 1 << jet);
            long due = 20 * OilStaff.price(server, Product.GASOLINE) + 5 * OilStaff.price(server, Product.JET);
            String say = DeskServer.apply(me, s, "sell", two);
            r.check("desk: two ticked products sold in one press, the third stays", e.balance(owner) == due && s.depot[gas] == 0 && s.depot[jet] == 0 && s.depot[crude] == 10, say);
            s.depot[gas] = 20;
            DeskServer.apply(me, s, "sell", two);
            r.check("desk: a double click sells one load", s.depot[gas] == 20 && e.balance(owner) == due);
            DeskServer.SOLD_AT.clear();
            s.depot[gas] = 0;
            say = DeskServer.apply(me, s, "sell", two);
            r.check("desk: nothing of it in the depot: nothing sold, nothing paid", e.balance(owner) == due && say.startsWith("Nothing to sell"), say);
            d.sold(owner, Product.JET, day, d.left(owner, Product.JET, day) - 3);
            s.depot[jet] = 10;
            long before = e.balance(owner);
            var one = new net.minecraft.nbt.CompoundTag();
            one.putInt("mask", 1 << jet);
            DeskServer.apply(me, s, "sell", one);
            r.check("desk: the daily limit holds", s.depot[jet] == 7 && e.balance(owner) == before + 3 * OilStaff.price(server, Product.JET));
            DeskServer.SOLD_AT.clear();
            say = DeskServer.apply(me, s, "sell", one);
            r.check("desk: at the limit it says so", s.depot[jet] == 7 && say.startsWith("Today's sales limit"), say);
            s.depot[gas] = 500; s.depot[diesel] = 50;
            say = DeskServer.apply(me, s, "sell", new net.minecraft.nbt.CompoundTag());
            r.check("desk: sell everything moves 200 barrels, best price first", s.depot[diesel] == 0 && s.depot[gas] == 350 && s.depot[crude] == 10, say);
            DeskServer.SOLD_AT.clear();

            var to = new net.minecraft.nbt.CompoundTag();
            for (RefinerySite.Shipping v : new RefinerySite.Shipping[]{RefinerySite.Shipping.KEEP, RefinerySite.Shipping.OWN_COMPANY, RefinerySite.Shipping.STAFF_SELLS, RefinerySite.Shipping.KEEP}) {
                to.putInt("to", v.ordinal());
                DeskServer.apply(me, s, "ship", to);
                r.check("desk: choose " + v, s.shipping == v);
            }
            to.putInt("to", 9);
            DeskServer.apply(me, s, "ship", to);
            r.check("desk: an unknown choice changes nothing", s.shipping == RefinerySite.Shipping.KEEP);

            var saved = d.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
            OilSites back = OilSites.load(saved, server.registryAccess());
            RefinerySite t = back.sites.get(p.id());
            r.check("desk: after a restart the choice, the depot and the day's sales are the same", t != null && t.shipping == s.shipping
                    && java.util.Arrays.equals(t.depot, s.depot) && back.left(owner, Product.JET, day) == 0);

            b.members.put(owner, net.indcomplex.business.BizData.OWNER);
            b.members.put(other, net.indcomplex.business.BizData.EMPLOYEE);
            bd.biz.put(b.id, b);
            RefinerySite c = working(server, p, owner, b.id, 14);
            c.depot[gas] = 20;
            to.putInt("to", RefinerySite.Shipping.KEEP.ordinal());
            String no = DeskServer.apply(them, c, "sell", two), no2 = DeskServer.apply(them, c, "ship", to);
            r.check("desk: an employee may not sell or change shipping", c.depot[gas] == 20 && b.balance == 1000
                    && c.shipping == RefinerySite.Shipping.STAFF_SELLS && no.startsWith("Only the owner") && no2.startsWith("Only the owner"), no);
            bd.biz.remove(b.id);

            // the top line
            s = working(server, p, owner, "", 14);
            s.tanks.clear();
            s.tanks.put(0, Product.CRUDE);
            s.add(Product.CRUDE, s.capacity(Product.CRUDE));
            OilStatus.Line line = OilStatus.of(server, s);
            r.check("desk: a full working site says it earns", line.state() == OilStatus.GOOD, line.text());
            s.staff.remove(Role.REFINERY_OPERATOR);
            StaffData.get(server).crew(s.plot).hired &= ~(1 << Role.REFINERY_OPERATOR.ordinal());
            line = OilStatus.of(server, s);
            r.check("desk: no operator is named, with the People page", line.fix() == OilStatus.PEOPLE && line.text().contains("Refinery Operator: Not hired"), line.text());
            // the pictured site: crude nearly full, no product in any tank, barrels in the depot, own trucks but no truck
            s = working(server, p, owner, "", 14);
            s.shipping = RefinerySite.Shipping.OWN_COMPANY;
            s.add(Product.CRUDE, s.capacity(Product.CRUDE));
            long full = s.amount(Product.CRUDE);
            OilUnits.step(s, new OilPlantData.Plant(), server.overworld().getGameTime(), OilSiteModule.EVERY);
            long inTanks = s.amount(Product.GASOLINE) + s.amount(Product.DIESEL) + s.amount(Product.JET);
            OilStaff.load(s);
            long barrels = java.util.Arrays.stream(s.depot).sum();
            r.check("desk: one step takes crude and leaves the product tanks near empty, in barrels", s.amount(Product.CRUDE) < full && barrels > 0,
                    "crude " + (full - s.amount(Product.CRUDE)) / RefinerySite.MB + ", barrels " + barrels + ", product tanks mb " + inTanks);
            line = OilStatus.of(server, s);
            r.check("desk: no truck is the thing in the way, with the Shipping page", line.fix() == OilStatus.SHIPPING && line.text().contains("you have no truck"), line.text());
            // crude 0 between two steps is normal and is not the reason
            s.take(Product.CRUDE, s.amount(Product.CRUDE));
            s.pumpedLast = 0;
            line = OilStatus.of(server, s);
            r.check("desk: crude 0 with own trucks and no truck still names the truck", line.fix() == OilStatus.SHIPPING && line.text().contains("you have no truck"), line.text());
            s.shipping = RefinerySite.Shipping.STAFF_SELLS;
            line = OilStatus.of(server, s);
            r.check("desk: crude 0 with a driver and barrels in the depot is earning", line.state() != OilStatus.STOPPED && !line.text().contains("waiting for crude"), line.text());
            java.util.Arrays.fill(s.depot, 0);
            line = OilStatus.of(server, s);
            r.check("desk: nothing coming up and nothing to sell says so", line.text().contains("crude oil"), line.text());
        } finally {
            bd.biz.remove(b.id);
            bd.setDirty();
            DeskServer.SOLD_AT.clear();
            drop(server, p.id(), owner);
        }
    }

    /** A working site for a check: every unit and hired person, tanks, pumps pumpjacks. Call drop() after. */
    static RefinerySite working(net.minecraft.server.MinecraftServer server, OilPlots.Plot p, UUID owner, String biz, int pumps) {
        RefinerySite s = new RefinerySite(p.id(), owner, biz);
        s.facility = true;
        for (OilPlots.Spot sp : OilPlots.spots()) if (sp.kind() != UnitKind.TANK) s.units.put(sp.id(), sp.kind());
        Product[] held = {Product.CRUDE, Product.REFINED, Product.GASOLINE, Product.DIESEL, Product.JET};
        for (int i = 0; i < held.length; i++) s.tanks.put(i, held[i]);
        s.pumpLayout = 1;   // stand-in pumpjacks: not for the mover
        for (int i = 0; i < pumps; i++) s.pumpjacks.add(new net.minecraft.core.BlockPos(p.field().x0() + 4 + i % 5 * 8, 70, p.field().z0() + 4 + i / 5 * 8).asLong());
        StaffData.Crew c = StaffData.get(server).crew(p.id());
        c.hired = c.waiting = 0;
        java.util.Arrays.fill(c.left, 0);
        java.util.Arrays.fill(c.periods, 0);
        for (Role role : Role.values()) { c.hired |= 1 << role.ordinal(); s.staff.add(role); }
        OilSites.get(server).sites.put(p.id(), s);
        return s;
    }

    static void drop(net.minecraft.server.MinecraftServer server, String plot, UUID owner) {
        OilSites d = OilSites.get(server);
        d.sites.remove(plot);
        d.forget(owner);
        d.setDirty();
        StaffData.get(server).forget(plot);
        // the depot drums stand on a plot nobody owns: empty them off it before its floor is forgotten
        var pl = OilPlots.plot(plot);
        int floor = OilPlantData.get(server).plant(plot).floor;
        if (pl != null && floor != OilPlantData.NONE) OilPlant.drums(server.overworld(), pl, floor, new int[net.indcomplex.oil.site.Product.values().length]);
        OilPlantData.get(server).forget(plot);
        var e = net.indcomplex.economy.EconData.get(server);
        e.bal.remove(owner);
        e.hist.remove(owner);
        e.setDirty();
    }

    /** steps of the site tick with a clock of their own, from a fresh game day */
    static void steps(net.minecraft.server.MinecraftServer server, RefinerySite s, int from, int n, boolean here, int pct) {
        long day0 = (server.overworld().getGameTime() / 24000 + 1) * 24000;
        for (int i = from; i < from + n; i++) OilSiteModule.step(server, s, day0 + (long) i * OilSiteModule.EVERY, here, pct);
    }

    static long periods(net.minecraft.server.MinecraftServer server, String plot) {
        return java.util.Arrays.stream(StaffData.get(server).crew(plot).periods).sum();
    }

    static long onHand(RefinerySite s) {
        long n = 0;
        for (Product q : Product.values()) n += s.amount(q) / RefinerySite.MB + s.atFiller[q.ordinal()] + s.depot[q.ordinal()];
        return n;
    }

    /** Running with the owner side away: the share of speed, money, history, the one line, no money, a company. */
    private static void away(Checks.Report r) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        OilSites d = OilSites.get(server);
        OilPlots.Plot p = OilPlots.all().stream().filter(x -> !d.sites.containsKey(x.id())).findFirst().orElse(null);
        if (p == null) { r.check("away: an unsold plot to try", false); return; }
        int pct = OilSiteModule.AWAY_PCT;
        r.check("the daily limits are 200, 800, 800, 600, 600", Product.CRUDE.perDay == 200 && Product.REFINED.perDay == 800
                && Product.GASOLINE.perDay == 800 && Product.DIESEL.perDay == 600 && Product.JET.perDay == 600);
        var e = net.indcomplex.economy.EconData.get(server);
        UUID owner = new UUID(0, 7001);
        try {
            e.bal.put(owner, 100_000L);
            RefinerySite s = working(server, p, owner, "", 3);
            steps(server, s, 0, 40, false, 0);
            r.check("away at 0 percent nothing runs", onHand(s) == 0 && e.balance(owner) == 100_000L);
            steps(server, s, 0, 40, false, 50);
            long half = onHand(s) + s.awaySold, wagesHalf = s.awayWages, periodsHalf = periods(server, p.id());
            r.check("away: money and tally agree, no history lines", e.balance(owner) == 100_000L + s.awayMoney - s.awayWages
                    && e.hist.getOrDefault(owner, java.util.List.of()).isEmpty(), e.balance(owner));
            RefinerySite back = RefinerySite.load(s.save());
            r.check("away: the tally is saved", back.awaySold == s.awaySold && back.awayMoney == s.awayMoney && back.awayWages == s.awayWages && back.slow == s.slow);
            String line = OilStaff.awayLine(server, s);
            r.check("away: one line to tell", line != null && line.startsWith("While you were away: sold "), line);
            OilStaff.settle(server, s);
            r.check("away: told once, one history line", OilStaff.awayLine(server, s) == null && e.hist.get(owner).size() == 1, e.hist.get(owner));
            drop(server, p.id(), owner);
            e.bal.put(owner, 100_000L);
            RefinerySite full = working(server, p, owner, "", 3);
            steps(server, full, 0, 20, true, 50);
            long sold = OilSites.get(server).soldOn(owner);
            r.check("40 steps away at 50 percent do the work of 20 steps online", Math.abs(onHand(full) + sold - half) <= 5, (onHand(full) + sold) + " and " + half);
            r.check("and pay the wages of 20 steps online", wagesHalf > 0 && periods(server, p.id()) == periodsHalf, periods(server, p.id()) + " and " + periodsHalf);
            drop(server, p.id(), owner);
            // a full depot: away the driver stops at the offline share of each limit
            e.bal.put(owner, 100_000L);
            s = working(server, p, owner, "", 0);
            s.depot[Product.JET.ordinal()] = RefinerySite.DEPOT_CAP;
            steps(server, s, 0, 30, false, 100);
            r.check("away sales stop at the offline share of the limit", s.awaySold == Product.JET.perDay * pct / 100, s.awaySold);
            drop(server, p.id(), owner);
            // no money
            s = working(server, p, owner, "", 3);
            s.depot[Product.JET.ordinal()] = 100;
            steps(server, s, 0, 10, false, 50);
            line = OilStaff.awayLine(server, s);
            r.check("away with no money: nobody works, nothing below zero", s.staff.isEmpty() && e.balance(owner) == 0 && s.awaySold == 0 && line != null && line.contains("Waiting for pay"), line);
            drop(server, p.id(), owner);
            trucks(r, server, p, owner);
            hour(r, server, p, owner);
            // a company pays and is paid
            var bd = net.indcomplex.business.BizData.get(server);
            var b = new net.indcomplex.business.BizData.Biz();
            b.id = "oilcheck";
            b.name = "Check";
            b.balance = 100_000;
            b.members.put(owner, net.indcomplex.business.BizData.OWNER);
            b.note("older line");
            bd.biz.put(b.id, b);
            try {
                s = working(server, p, owner, b.id, 14);
                steps(server, s, 0, 40, false, 50);
                r.check("away, company: it pays and is paid, history untouched", s.awaySold > 0 && s.awayWages > 0
                        && b.balance == 100_000 + s.awayMoney - s.awayWages && b.log.size() == 1, b.log.size());
                OilStaff.settle(server, s);
                r.check("away, company: one history line at the end", b.log.size() == 2, b.log.size());
            } finally { bd.biz.remove(b.id); bd.setDirty(); }
        } finally { drop(server, p.id(), owner); }
    }

    /** One real hour of site time: online, away with a Site Manager, away without. */
    private static void hour(Checks.Report r, net.minecraft.server.MinecraftServer server, OilPlots.Plot p, UUID owner) {
        var e = net.indcomplex.economy.EconData.get(server);
        long[] net = new long[3], paid = new long[3];
        for (int k = 0; k < 3; k++) {
            e.bal.put(owner, 1_000_000L);
            RefinerySite s = working(server, p, owner, "", 14);
            if (k == 2) s.staff.remove(Role.MANAGER);
            steps(server, s, 0, 3600, k == 0, 50);
            net[k] = e.balance(owner) - 1_000_000L;
            paid[k] = periods(server, p.id());
            drop(server, p.id(), owner);
        }
        com.mojang.logging.LogUtils.getLogger().info("offline MONEY oil site per real hour: online {}, away with manager {}, away without {}", net[0], net[1], net[2]);
        r.check("one hour: away with a manager earns less than online, without one nothing", net[1] > 0 && net[1] < net[0] && net[2] == 0 && paid[2] == 0,
                "online $" + net[0] + ", away with manager $" + net[1] + ", away without $" + net[2]);
        r.check("one hour: away pays half as many periods at double pay", Math.abs(paid[1] * 2 - paid[0]) <= 10, paid[0] + " online, " + paid[1] + " away");
    }

    /** Away with shipping by the own company: the trip is paid and counted, and leaves the history alone. */
    private static void trucks(Checks.Report r, net.minecraft.server.MinecraftServer server, OilPlots.Plot p, UUID owner) {
        var e = net.indcomplex.economy.EconData.get(server);
        var g = net.indcomplex.cargo.Cargo.engine(server);
        String account = owner.toString();
        var gate = p.at(103, 205, 64);
        e.bal.put(owner, 10_000_000L);
        try {
            RefinerySite s = working(server, p, owner, "", 0);
            s.shipping = RefinerySite.Shipping.OWN_COMPANY;
            var bought = g.buy(account, owner, "semi", gate.getX(), gate.getZ());
            var hired = g.hire(account, owner, "driver");
            s.depot[Product.JET.ordinal()] = 128;
            e.hist.put(owner, new java.util.ArrayList<>(java.util.List.of("older line")));
            long before = e.balance(owner);
            OilPickup.run(server, s, true);
            // slowed once (1 / the away speed), not once by the pick-up and again by the payment
            var j = g.data.jobs.values().stream().filter(x -> x.account.equals(account)).findFirst().orElse(null);
            long load = j == null ? 0 : g.plan(g.data.vehicles.get(j.vehicle), j.from, j.to, false, false).ticks()[net.indcomplex.cargo.Step.LOAD.ordinal()];
            double slow = 1 / g.env.awayRate(account);
            r.check("away, own trucks: the trip is slowed once", j != null && j.ticks[net.indcomplex.cargo.Step.LOAD.ordinal()] == Math.round(load * slow),
                    j == null ? "no trip" : j.ticks[net.indcomplex.cargo.Step.LOAD.ordinal()] + " ticks to load, online " + load + ", slowed by " + slow);
            r.check("away, own trucks: the trip is paid and counted, no history line", s.awayShipped == 128 && s.awayTrips > 0
                    && e.balance(owner) == before - s.awayTrips && e.hist.get(owner).equals(java.util.List.of("older line")),
                    bought.message() + " " + hired.message() + " " + OilPickup.note(server, s));
            String line = OilStaff.awayLine(server, s);
            r.check("away, own trucks: the line tells barrels and trip costs", line != null && line.contains("trucks took 128 barrels") && !line.contains("sold"), line);
        } finally {
            g.data.jobs.values().removeIf(j -> j.account.equals(account));
            g.data.vehicles.values().removeIf(v -> v.account.equals(account));
            g.data.crew.values().removeIf(c -> c.account.equals(account));
            g.data.setDirty();
            drop(server, p.id(), owner);
        }
    }

    /** Ready-installed equipment on a record of its own: what is offered, what paid entries count as, and that they are saved. */
    private static void equipment(Checks.Report r) {
        RefinerySite s = new RefinerySite("check", new UUID(0, 3), "");
        int[] all = {9, 9, 9, 9, 9, 9, 99};
        long full = OilInstall.total(s, all), want = 0;
        for (int k = 0; k < OilInstall.KINDS; k++) want += OilInstall.free(s, k) * OilInstall.each(k);
        r.check("equipment: the total is every free place once", full == want && OilInstall.free(s, OilInstall.PUMP) == OilInstall.MAX_PUMPS, full);
        r.check("equipment: price is list plus 10 percent", OilInstall.each(0) == UnitKind.CRUDE_UNIT.price + (UnitKind.CRUDE_UNIT.price + 9) / 10);
        s.units.put("cdu1", UnitKind.CRUDE_UNIT);
        s.due.put("cdu2", 5L);
        s.due.put("tank#0", 7L);
        r.check("equipment: filled and paid places are not sold again", OilInstall.free(s, 0) == 0 && OilInstall.free(s, OilInstall.TANK) == RefinerySite.TANKS - 1);
        r.check("equipment: paid entries are saved", RefinerySite.load(s.save()).due.equals(s.due));
        r.check("a tank order skips a paid tank", OilInstall.freeTank(s) == 1, OilInstall.freeTank(s));
        var b = new net.indcomplex.business.BizData.Biz();
        UUID partner = new UUID(0, 4);
        b.members.put(partner, net.indcomplex.business.BizData.PARTNER);
        b.limit.put(partner, 100L);
        r.check("a partner's limit refuses either charge before anything is taken", OilInstall.overLimit(b, partner, 90, 101) != null
                && OilInstall.overLimit(b, partner, 101, 90) != null && OilInstall.overLimit(b, partner, 90, 100) == null);
    }

    /** LAND: offers, the sure deposit, pumpjack feed, selling, products. Changes one unsold plot for a moment and puts it back. */
    private static void land(Checks.Report r) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var ow = server.overworld();
        OilSites d = OilSites.get(server);
        for (OilPlots.Plot p : OilPlots.all()) {
            if (d.sites.containsKey(p.id())) continue;
            String no = OilLand.refusal(ow, p, null);
            r.check("plot " + p.id() + " can be bought", no == null, no);
        }
        OilPlots.Plot p = OilPlots.all().stream().filter(x -> !d.sites.containsKey(x.id())).findFirst().orElse(null);
        r.check("an unsold plot to try", p != null);
        if (p == null) return;
        int x = (p.field().x0() + p.field().x1()) / 2, z = (p.field().z0() + p.field().z1()) / 2;
        double natural = net.indcomplex.oil.OilField.richnessAt(ow, x, z);
        r.check("an unsold plot adds no oil", OilLand.richness(ow, x, z) == 0, natural);
        r.check("outside the plots nothing is added", OilLand.richness(ow, p.box().x0() - 500, p.box().z0() - 500) == 0 || OilPlots.at(p.box().x0() - 500, p.box().z0() - 500) != null);
        RefinerySite s = new RefinerySite(p.id(), new UUID(0, 2), "");
        net.minecraft.core.BlockPos pj = new net.minecraft.core.BlockPos(x, 70, z);
        d.sites.put(p.id(), s);
        try {
            r.check("a sold plot is sure oil in its field", net.indcomplex.oil.OilField.richnessAt(ow, x, z) >= OilLand.RICHNESS);
            r.check("a pumpjack there feeds the site", OilLand.feeds(ow, pj) && s.pumpjacks.contains(pj.asLong()));
            if (ow.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
                OilLand.pump(s, OilSiteModule.EVERY);
                long want = OilLand.SITE_PUMP * OilSiteModule.EVERY * RefinerySite.MB / net.indcomplex.oil.PumpjackBlockEntity.ticksPerBarrel(Math.max(natural, OilLand.RICHNESS));
                r.check("the pumpjack's crude reaches the tank", s.amount(Product.CRUDE) == want, s.amount(Product.CRUDE) + " of " + want);
            }
            s.take(Product.CRUDE, s.amount(Product.CRUDE));   // the selling points below want an empty site
            OilLand.removed(ow, pj);
            r.check("a removed pumpjack leaves the list", s.pumpjacks.isEmpty());
        } finally { d.sites.remove(p.id()); d.setDirty(); }
        r.check("the plot is unsold again and gives no oil", OilLand.richness(ow, x, z) == 0);
        s.take(Product.CRUDE, s.amount(Product.CRUDE));   // the pumped crude of the point above
        r.check("an empty site can be sold", OilLand.held(s, -1, 0) == null);
        s.add(Product.CRUDE, 5 * RefinerySite.MB);
        r.check("liquid in the tanks: warned once, then sold", OilLand.held(s, -1, 10) != null && OilLand.held(s, -1, 20) == null);
        s.fill(Product.CRUDE, 5);
        r.check("barrels on the site hold the sale", OilLand.held(s, -1, 30) != null);
        RefinerySite m = OilLand.moved(s, new UUID(0, 3), "co");
        r.check("a moved plot keeps its stock", m.owner.equals(new UUID(0, 3)) && m.biz.equals("co") && m.atFiller[Product.CRUDE.ordinal()] == 5);
        r.check("the old pumpjack timing is unchanged", net.indcomplex.oil.PumpjackBlockEntity.ticksPerBarrel(1.0) == 350);
        for (Product q : Product.values()) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", q.item);
            r.check("item " + q.item + " exists", net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id));
            r.check("list price of " + q.item, net.indcomplex.economy.Prices.base(id.toString()) == q.list, net.indcomplex.economy.Prices.base(id.toString()));
            var buyer = net.indcomplex.core.Shops.BUYERS.get("pioneer_petroleum");
            r.check("Pioneer buys " + q.item, buyer != null && buyer.of(id.toString(), 1) > 0);
        }
    }

    private static void record(Checks.Report r) {
        RefinerySite s = new RefinerySite("check", new UUID(0, 1), "");
        s.add(Product.CRUDE, 700 * RefinerySite.MB);
        s.process(UnitKind.CRUDE_UNIT, 600 * RefinerySite.MB);
        r.check("a unit moves liquid without loss", s.amount(Product.CRUDE) + s.amount(Product.REFINED) == 700 * RefinerySite.MB
                && s.amount(Product.REFINED) == 500 * RefinerySite.MB, s.amount(Product.REFINED));
        s.fill(Product.REFINED, 100);
        s.toDepot(Product.REFINED, 100);
        int out = s.takeDepot(Product.REFINED, 100);
        r.check("barrels move without loss", out == 64 && s.amount(Product.REFINED) == 436 * RefinerySite.MB, out);
        RefinerySite back = RefinerySite.load(s.save());
        r.check("the record saves and loads", back.amount(Product.REFINED) == s.amount(Product.REFINED) && back.owner.equals(s.owner));
    }

    private static void plots(Checks.Report r) {
        Set<String> countries = new HashSet<>();
        for (OilPlots.Plot p : OilPlots.all()) {
            countries.add(p.country());
            int w = p.field().x1() - p.field().x0() + 1, d = p.field().z1() - p.field().z0() + 1;
            r.check("plot " + p.id() + " has a big field", Math.min(w, d) >= 128, w + " x " + d);
        }
        r.check("every country has a plot", countries.size() == 10, countries.size());
        r.check("the plan has its spots", OilPlots.spots().size() == 18, OilPlots.spots().size());
    }
}
