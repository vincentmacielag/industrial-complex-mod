/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.datacenter.DcBlock;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.economy.EconData;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;

import java.util.Set;
import java.util.UUID;

/** "/indc check offline": no player is online, so every made-up owner is away. The shift clock is set by hand. */
final class AwayCheck {
    private AwayCheck() {}
    private static final UUID BOSS = UUID.fromString("00000000-0000-0000-0000-0000000a3a71"), DCO = UUID.fromString("00000000-0000-0000-0000-0000000a3a72");
    private static final String BIZ = "away_check", ACC = "b:" + BIZ, DC = "p:" + DCO;
    private static final int X = 4000, Z = 4000, Y = 200;

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        if (!r.check("offline: switched on", Away.on())) { r.done(); return; }
        clean(s);
        try {
            company(r, s);
            center(r, s);
            try {
                lanes("offrate");
                limit(r, s);
                rateOff(r, s);
            } finally { net.indcomplex.core.Lanes.forget(); }
            rate(r, s);
            standIn(r, s);
            names(r, s);
            clock(r, s);
        } catch (RuntimeException e) {
            clean(s);
            throw e;
        }
        chunks(r, s);
    }

    private static void hire(MinecraftServer s, String acc, StaffRole role) {
        ManageData d = ManageData.get(s);
        ManageData.Hire h = new ManageData.Hire();
        h.id = d.nextId++; h.role = role.name(); h.name = "Check"; h.lastDay = net.indcomplex.core.Days.of(s.overworld());
        d.of(acc).staff.add(h);
    }

    private static ManageData.Run haul(MinecraftServer s, long left, long pay) {
        ManageData.Run run = new ManageData.Run();
        run.kind = "haul"; run.title = "check load"; run.key = BOSS.toString(); run.hire = 1; run.left = left; run.pay = pay;
        ManageData.get(s).of(ACC).runs.add(run);
        return run;
    }

    /** Away rounds (200 ticks each, shifts of six rounds) until the run is gone, or {@code max}. */
    private static int rounds(MinecraftServer s, int max) {
        int n = 0;
        while (n < max && !ManageData.get(s).of(ACC).runs.isEmpty()) {
            Away.forceShift = n / 6 % 2 == 0;
            ManageModule.away(s, ACC, ManageData.get(s).of(ACC));
            n++;
        }
        return n;
    }

    private static void company(Checks.Report r, MinecraftServer s) {
        BizData bd = BizData.get(s);
        BizData.Biz b = new BizData.Biz();
        b.id = BIZ; b.name = "Away check";
        b.members.put(BOSS, BizData.OWNER);
        b.balance = 10_000;
        bd.biz.put(BIZ, b);
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.of(ACC);
        a.auto = false;
        hire(s, ACC, StaffRole.DRIVER);
        ManageData.Run run = haul(s, 16_000, 5_000);
        rounds(s, 200);
        r.check("company, no manager: nothing moves, nothing is paid", run.left == 16_000 && b.balance == 10_000 && !Away.working(s, ACC));
        a.awayTotal = 0; a.why.clear();

        hire(s, ACC, StaffRole.MANAGER);
        // half way, then the server "restarts": the books are saved and read back
        for (int i = 0; i < 80; i++) { Away.forceShift = i / 6 % 2 == 0; ManageModule.away(s, ACC, a); }
        long left = run.left;
        ManageData back = ManageData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        ManageData.Account a2 = back.peek(ACC);
        r.check("company: restart half way keeps the run, the wages run up and the counters", a2.runs.size() == 1 && a2.runs.get(0).left == left
                && a2.accrued == a.accrued && a2.awayTicks == a.awayTicks && a2.awayTotal == a.awayTotal && a2.awayWages == a.awayWages);
        d.accounts.put(ACC, a2);
        int n = 80 + rounds(s, 400);
        a = d.of(ACC);
        Away.settle(s, ACC, a);
        long wages = 10_000 + 5_000 - b.balance;
        // online the same run takes left / 200 rounds and costs 1200 a day
        long onRounds = 16_000 / 200, onWages = 1200L * 16_000 / Away.DAY, onHour = (5_000 - onWages) * 360 / onRounds, awayHour = (5_000 - wages) * 360 / n;
        r.check("company with manager: half speed", n >= 2 * onRounds - 6 && n <= 2 * onRounds + 6, n + " rounds away, " + onRounds + " online");
        r.check("company with manager: double wages per work done", wages >= 2 * onWages - 60 && wages <= 2 * onWages + 60, "wages " + wages + " away, " + onWages + " online");
        r.check("company: money per real hour, online against away", awayHour < onHour && awayHour > 0, "online $" + onHour + ", away with manager $" + awayHour + ", away without $0");

        net.indcomplex.IndComplex.LOG.info("offline MONEY company per real hour: online {}, away with manager {}, away without 0 (rounds {} / {}, wages {} / {})",
                onHour, awayHour, onRounds, n, onWages, wages);
        b.balance = 5;
        haul(s, 4_000, 5_000);
        a.accrued = 0; a.awayTicks = 0;
        rounds(s, 40);
        r.check("not enough money: the staff wait, nothing below zero", a.waiting && b.balance == 5 && d.of(ACC).runs.get(0).left == 4_000 && !Away.working(s, ACC));
        b.balance = 10_000;
        for (int i = 0; i < 6; i++) { Away.forceShift = true; ManageModule.away(s, ACC, a); }
        r.check("money again: they work again", !a.waiting && d.of(ACC).runs.get(0).left == 4_000 - 1_200);
        // the owner comes back in the middle of the run
        long before = b.balance, due = a.accrued / Away.DAY;
        String text = Away.summary(s, BOSS);
        r.check("login: one summary, the wages run up are taken once", text.startsWith("[Staff] While you were away") && due > 0 && b.balance == before - due
                && a.awayTotal == 0 && Away.summary(s, BOSS).isEmpty(), text);
        Crew.wages(s, ACC);
        r.check("login: no day wage on top for the day already paid", b.balance == before - due);
        r.check("login: the run goes on from where it was", d.of(ACC).runs.get(0).left == 4_000 - 1_200);

        for (ManageData.Hire h : a.staff) h.lastDay--;
        a.accrued = 0; a.awayTicks = 0; b.balance = 10_000;
        b.log.clear();
        Away.forceShift = false;
        ManageModule.away(s, ACC, a);
        long day = a.newDayWage, t = s.overworld().getDayTime() % Away.DAY;
        Away.back(s, ACC, a);
        r.check("day change while away: the rest of the day is paid on return, once", day > 0 && b.balance == 10_000 - day * (Away.DAY - t) / Away.DAY
                && a.newDayWage == 0, day + " a day, balance " + b.balance);
        b.log.clear();
        Away.quietly(s, ACC, () -> { Crew.credit(s, ACC, 70, "check sale"); Crew.debit(s, ACC, 20, "check cost"); });
        boolean none = b.log.isEmpty();
        a.awayTotal = 1;
        Away.summary(s, BOSS);
        r.check("history: away work writes one line at login, not one per payment", none && b.log.stream().filter(x -> x.contains("Staff business")).count() == 1
                && b.log.stream().noneMatch(x -> x.contains("check")), String.join(" | ", b.log));
    }

    private static final UUID CAP = UUID.fromString("00000000-0000-0000-0000-0000000a3a73");
    private static final String CACC = "p:" + CAP, ONE = "away_one", TWO = "away_two";

    private static void company(BizData bd, String id, UUID owner) {
        BizData.Biz b = new BizData.Biz();
        b.id = id; b.name = id;
        b.members.put(owner, BizData.OWNER);
        bd.biz.put(id, b);
    }

    private static void limit(Checks.Report r, MinecraftServer s) {
        AwayCap.forceLimit = 1000L;
        AwayCap.forceHour = 1000L;
        company(BizData.get(s), ONE, CAP);
        company(BizData.get(s), TWO, CAP);
        AwayCap.count(s, CACC, 600);
        r.check("limit: partly used", AwayCap.room(s, CACC) == 400 && AwayCap.open(s, CACC) && AwayCap.fits(s, CACC, 400));
        r.check("limit: a sale that does not fit waits whole, and work waits with it", !AwayCap.fits(s, CACC, 401) && !AwayCap.open(s, CACC));
        AwayCap.clear();
        AwayCap.count(s, "b:" + ONE, 300);
        AwayCap.count(s, "b:" + TWO, 100);
        r.check("limit: two companies and himself are one limit", AwayCap.room(s, CACC) == 0 && AwayCap.room(s, "b:" + TWO) == 0 && !AwayCap.open(s, "b:" + TWO), AwayCap.room(s, CACC));
        String told = AwayCap.told(s, CAP);
        r.check("limit: exactly reached, told once", told.startsWith("Offline earning reached") && AwayCap.told(s, CAP).isEmpty(), told);
        BizData.get(s).biz.get(ONE).members.clear();
        BizData.get(s).biz.get(ONE).members.put(BOSS, BizData.OWNER);
        r.check("limit: handing a company on starts nothing again", AwayCap.room(s, "b:" + ONE) <= 700, AwayCap.room(s, "b:" + ONE));
        OfflineData d = OfflineData.get(s), back = OfflineData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("limit: kept over a restart", back.earned.equals(d.earned) && back.temps.keySet().equals(d.temps.keySet()) && back.clockAt == d.clockAt && back.paused.equals(d.paused));
        AwayCap.forceHour = 1023L;
        r.check("limit: still counted 23 hours later", AwayCap.room(s, CACC) == 0);
        AwayCap.forceHour = 1025L;
        r.check("limit: room again after 24 hours", AwayCap.room(s, CACC) == 1000 && AwayCap.open(s, CACC));
        AwayCap.forceLimit = 0L;
        r.check("limit: 0 = no limit", AwayCap.fits(s, CACC, Long.MAX_VALUE / 2));
        AwayCap.forceLimit = null;
        AwayCap.forceHour = null;
    }

    private static void lanes(String... off) {
        try {
            var m = net.indcomplex.core.Lanes.class.getDeclaredMethod("remote", java.util.List.class);
            m.setAccessible(true);
            m.invoke(null, java.util.List.of(off));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void rateOff(Checks.Report r, MinecraftServer s) {
        AwayCap.forceLimit = 1000L;
        AwayCap.forceHour = 5000L;
        AwayCap.forget(s, CACC, CAP);
        AwayCap.count(s, CACC, 5000);
        r.check("offrate off: hard stop as before, speed one half", !AwayCap.open(s, CACC) && !AwayCap.fits(s, CACC, 1)
                && AwayCap.room(s, CACC) < 0 && AwayCap.rate(s, CACC) == 0.5);
        AwayCap.forget(s, CACC, CAP);
        AwayCap.forceLimit = null;
        AwayCap.forceHour = null;
    }

    private static void rate(Checks.Report r, MinecraftServer s) {
        int half = 0, fifth = 0;
        for (long n = 1_000_000; n < 1_000_100; n++) {
            if (Away.turn(n, 0.5)) half++;
            if (Away.turn(n, 0.2)) fifth++;
        }
        r.check("offrate: 50 and 20 of 100 shifts work", half == 50 && fifth == 20, half + " and " + fifth);
        AwayCap.forceLimit = 1000L;
        AwayCap.forceHour = 1000L;
        AwayCap.forget(s, CACC, CAP);
        ManageData md = ManageData.get(s);
        md.accounts.remove(CACC);
        EconData e = EconData.get(s);
        Long had = e.bal.put(CAP, 1_000_000L);
        hire(s, CACC, StaffRole.MANAGER);
        ManageData.Account a = md.of(CACC);
        AwayCap.count(s, CACC, 999);
        boolean under = AwayCap.rate(s, CACC) == AwayCap.base() && !AwayCap.past(s, CACC) && AwayCap.told(s, CAP).isEmpty();
        long w0 = a.accrued;
        Away.book(s, CACC, a, 200);
        long full = a.accrued - w0;
        r.check("offrate: under the limit, full away rate", under && AwayCap.base() == 0.5, AwayCap.rate(s, CACC));
        boolean fit = AwayCap.fits(s, CACC, 5_000_000);
        AwayCap.count(s, CACC, 5_000_000);
        r.check("offrate: one step across the limit is paid whole, then the low rate, nothing stops",
                fit && AwayCap.rate(s, CACC) == 0.2 && AwayCap.open(s, CACC) && AwayCap.room(s, CACC) == Long.MAX_VALUE, AwayCap.rate(s, CACC));
        long w1 = a.accrued;
        boolean works = Away.book(s, CACC, a, 200);
        r.check("offrate: day wages shrink with the speed", works && full > 0 && Math.abs((a.accrued - w1) * 5 - full * 2) <= 5, full + " then " + (a.accrued - w1));
        AwayCap.count(s, CACC, 100_000_000);
        r.check("offrate: far past it still 20%", AwayCap.rate(s, CACC) == 0.2 && AwayCap.open(s, CACC) && AwayCap.fits(s, CACC, 100_000_000));
        String told = AwayCap.told(s, CAP);
        r.check("offrate: the login line says both speeds, once", told.contains("20%") && told.contains("50%") && AwayCap.told(s, CAP).isEmpty(), told);
        OfflineData d = OfflineData.get(s), back = OfflineData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        AwayCap.clear();
        r.check("offrate: the window is kept over a restart", back.earned.equals(d.earned) && AwayCap.rate(s, CACC) == 0.2);
        AwayCap.forceHour = 1025L;
        r.check("offrate: 50% again after 24 hours", AwayCap.rate(s, CACC) == 0.5);
        md.accounts.remove(CACC);
        if (had == null) e.bal.remove(CAP); else e.bal.put(CAP, had);
        AwayCap.forget(s, CACC, CAP);
        AwayCap.forceLimit = null;
        AwayCap.forceHour = null;
    }

    /** A stand-in takes the stored name and never writes over it. */
    private static void names(Checks.Report r, MinecraftServer s) {
        var econ = net.indcomplex.economy.EconData.get(s);
        java.util.UUID id = java.util.UUID.fromString("00000000-0000-0000-0000-0000000039d1");
        try {
            econ.names.put(id, "Stored Name");
            var p = Away.standIn(s, id);
            r.check("stand-in: uses the stored name", p.getGameProfile().getName().equals("Stored Name"), p.getGameProfile().getName());
            econ.name(net.neoforged.neoforge.common.util.FakePlayerFactory.get(s.overworld(), new com.mojang.authlib.GameProfile(id, "Manager")));
            r.check("stand-in: never writes over a stored name", "Stored Name".equals(econ.names.get(id)), econ.names.get(id));
        } finally {
            econ.names.remove(id);
        }
    }

    private static void standIn(Checks.Report r, MinecraftServer s) {
        OfflineData d = OfflineData.get(s);
        boolean granted = d.granted;
        var kept = new java.util.LinkedHashMap<>(d.temps);
        BizData.Biz b = BizData.get(s).biz.get(BIZ);
        ManageData md = ManageData.get(s);
        md.accounts.remove(ACC);
        b.balance = 10_000;
        hire(s, ACC, StaffRole.DRIVER);
        d.temps.clear();
        d.granted = false;
        TempManager.grant(s);
        r.check("stand-in: a business with staff and no manager gets one", TempManager.active(s, ACC) && Away.hasManager(s, ACC));
        ManageData.Run run = haul(s, 4_000, 500);
        ManageData.Account a = md.of(ACC);
        rounds(s, 80);
        r.check("stand-in: half speed work, and never below what the account had", md.of(ACC).runs.isEmpty() && b.balance >= 10_000, "balance " + b.balance);
        b.balance = 10_000;
        d.temps.get(ACC).floor = 10_000;
        r.check("stand-in: spends only what was earned", !Crew.debit(s, ACC, 1, "check") && b.balance == 10_000);
        String text = Away.summary(s, BOSS);
        r.check("stand-in: leaves at the login, and it is said", !TempManager.active(s, ACC) && !Away.hasManager(s, ACC) && text.contains("stand-in"), text);
        TempManager.grant(s);
        r.check("stand-in: once ever", !TempManager.active(s, ACC) && d.temps.isEmpty());
        d.temps.clear();
        d.temps.putAll(kept);
        d.granted = granted;
        d.setDirty();
        md.accounts.remove(ACC);
    }

    private static net.indcomplex.economy.ContractBoard.Contract won(net.indcomplex.economy.ContractBoard board, long by) {
        var c = new net.indcomplex.economy.ContractBoard.Contract();
        c.id = board.nextId++; c.kind = net.indcomplex.economy.ContractBoard.BID; c.item = "indcomplex:shaft"; c.issuer = "meridian_motors"; c.qty = 4; c.winBid = 1000;
        c.state = net.indcomplex.economy.ContractBoard.S_AWARDED; c.winner = CAP; c.winnerName = "Check"; c.deliverBy = by;
        board.contracts.add(c);
        return c;
    }

    /** One of each kind, past its old deadline, first with the owner away and then online. */
    private static void clock(Checks.Report r, MinecraftServer s) {
        OfflineData d = OfflineData.get(s);
        var board = net.indcomplex.economy.ContractBoard.get(s);
        var econ = EconData.get(s);
        long now = s.overworld().getGameTime(), day = net.indcomplex.core.Days.of(s.overworld());
        AwayClock.step(s, now, day);
        d.clockAt = now - 1000;
        econ.rep.put(CAP, 50);
        var c = won(board, now - 500);
        var arms = net.indcomplex.arms.ArmsData.get(s);
        var p = new net.indcomplex.arms.ArmsData.P();
        var gun = new net.indcomplex.arms.ArmsData.Run();
        gun.key = "check"; gun.deadline = now - 500;
        p.active.add(gun);
        arms.players.put(CAP, p);
        var cargo = net.indcomplex.cargo.CargoData.get(s);
        var job = new net.indcomplex.cargo.CargoData.Job();
        job.id = -77; job.account = CAP.toString(); job.due = now - 500;
        cargo.jobs.put(job.id, job);
        var bag = net.indcomplex.space.SpaceData.get(s);
        CompoundTag offer = net.indcomplex.space.contracts.Payouts.checkJob(bag, CACC, CAP, day - 100);
        d.known.add(CAP);
        long paused = AwayClock.paused(s, CAP);
        AwayClock.step(s, now, day);
        net.indcomplex.economy.Contracts.tick(s);
        r.check("away clock: a won contract past its old deadline is not lost, no reputation gone", c.state == net.indcomplex.economy.ContractBoard.S_AWARDED && c.deliverBy == now + 500 && econ.rep(CAP) == 50, c.deliverBy - now);
        r.check("away clock: arms run, freight job and delivery crate waited", gun.deadline == now + 500 && job.due == now + 500 && AwayClock.paused(s, CAP) == paused + 1000);
        r.check("away clock: satellite job waited", offer.getLong("awayTicks") == 1000, offer.getLong("awayTicks"));
        String said = AwayClock.login(s, CAP, now, 0);
        r.check("away clock: ten minutes on each job after login", c.deliverBy == now + 12_000 && gun.deadline == now + 12_000 && job.due == now + 12_000, said);
        r.check("away clock: says how many waited, once", said.startsWith("4 jobs waited") && AwayClock.login(s, CAP, now, 0).isEmpty(), said);
        c.deliverBy = now + 100;
        d.clockAt = now - 1000;
        AwayClock.step(s, now, day);
        AwayClock.login(s, CAP, now, 0);
        r.check("away clock: the ten minutes come once per job, relogging gives nothing", c.deliverBy == now + 1100, c.deliverBy - now);
        AwayClock.forceOnline.add(CAP);
        c.deliverBy = now - 500;
        d.clockAt = now - 1000;
        AwayClock.step(s, now, day);
        net.indcomplex.economy.Contracts.tick(s);
        r.check("away clock: owner online, lateness costs as before", c.state == net.indcomplex.economy.ContractBoard.S_FAILED && econ.rep(CAP) == 47, econ.rep(CAP));
        AwayClock.forceOnline.remove(CAP);
        board.contracts.remove(c);
        board.setDirty();
        arms.players.remove(CAP);
        cargo.jobs.remove(job.id);
        net.indcomplex.space.contracts.Payouts.checkDrop(bag, CACC);
        econ.rep.remove(CAP);
        d.waited.remove(CAP);
        d.known.remove(CAP);
        d.paused.remove(CAP);
        d.clockAt = now;
    }

    private static Claim claim;

    private static void center(Checks.Report r, MinecraftServer s) {
        PropertyData pd = PropertyData.get(s.overworld());
        claim = new Claim(Claim.Kind.DEED, -81);
        claim.x0 = X; claim.x1 = X + 63; claim.z0 = Z; claim.z1 = Z + 63; claim.y0 = Y - 5; claim.y1 = Y + 20;
        claim.owner = DCO; claim.ownerName = "check";
        pd.deeds.add(0, claim);
        DcData dc = DcData.get(s);
        BlockPos console = new BlockPos(X + 1, Y, Z + 1);
        dc.nodes.put(console.asLong(), new DcData.Node(DcBlock.Kind.CONSOLE, 0, 0, 0, 0, 0, true, true));
        dc.nodes.put(console.east().asLong(), new DcData.Node(DcBlock.Kind.RACK, 4, 0, 0, 0, 0, true, false));
        dc.nodes.put(console.east(2).asLong(), new DcData.Node(DcBlock.Kind.COOLER, 0, 0, 0, 0, 0, true, false));
        dc.nodes.put(console.east(3).asLong(), new DcData.Node(DcBlock.Kind.UPS, 0, 0, 0, 0, 0, true, false));
        dc.charge.put(console.asLong(), 24_000);
        long hour = (long) Hosting.work(4, 0, 0, 1, 0, true, 24, 8).net();   // the flat test world counts as town power
        hour(s);
        r.check("data center, no manager: earns nothing", dc.due.getOrDefault(DCO, 0.0) == 0);
        ManageData.get(s).of(DC).auto = false;
        hire(s, DC, StaffRole.MANAGER);
        EconData.get(s).add(DCO, 100_000, "check", 0);
        hour(s);
        double away = dc.due.getOrDefault(DCO, 0.0);
        net.indcomplex.IndComplex.LOG.info("offline MONEY data center per real hour: online {} (formula), away with manager {}, away without 0", hour, Math.round(away));
        r.check("data center: money per real hour, online against away", hour > 0 && Math.abs(away - hour / 2.0) < 2,
                "online $" + hour + " (formula), away with manager $" + Math.round(away) + " (stepped), away without $0");
    }

    private static void hour(MinecraftServer s) {
        for (int i = 0; i < 720; i++) { Away.forceShift = i / 12 % 2 == 0; Hosting.run(s, false); }
    }

    /** Tickets: the limits, that the chunks really load, and that they go again. Also the tick time. */
    private static void chunks(Checks.Report r, MinecraftServer s) {
        Away.forceShift = true;
        Set<ChunkPos> nine = AwayChunks.plan(s, 9, 36), two = AwayChunks.plan(s, 2, 36);
        r.check("chunks: inside the claim and inside the limits", nine.size() == 9 && two.size() == 2 && AwayChunks.plan(s, 9, 0).isEmpty()
                && nine.stream().allMatch(c -> c.x >= X >> 4 && c.x <= (X + 63) >> 4 && c.z >= Z >> 4 && c.z <= (Z + 63) >> 4), nine.size() + " / " + two.size());
        long t0 = System.nanoTime();
        for (int i = 0; i < 100; i++) AwayChunks.plan(s, 9, 36);
        long planMicros = (System.nanoTime() - t0) / 100_000;
        r.after(120, () -> {
            long base = s.getAverageTickTimeNanos();
            Away.forceShift = true;
            r.after(200, () -> {
                long with = s.getAverageTickTimeNanos();
                net.indcomplex.IndComplex.LOG.info("offline TICK {} us without, {} us with 9 chunks held, plan {} us", base / 1000, with / 1000, planMicros);
                r.check("chunks: loaded while the manager works", AwayChunks.held() == 9
                        && s.overworld().getChunkSource().getChunkNow(X >> 4, Z >> 4) != null, "held " + AwayChunks.held());
                r.check("chunks: tick cost", with - base < 5_000_000, "tick " + base / 1000 + " us without, " + with / 1000 + " us with 9 flat chunks; the choice itself " + planMicros + " us");
                Away.forceShift = false;
                r.after(600, () -> {
                    r.check("chunks: nothing stays loaded", AwayChunks.held() == 0 && s.overworld().getChunkSource().getChunkNow(X >> 4, Z >> 4) == null);
                    clean(s);
                    r.done();
                });
            });
        });
    }

    private static void clean(MinecraftServer s) {
        Away.forceShift = null;
        AwayCap.forceLimit = null;
        AwayCap.forceHour = null;
        AwayClock.forceOnline.clear();
        AwayCap.clear();
        OfflineData o = OfflineData.get(s);
        for (String k : java.util.List.of("a:" + ACC, "u:" + BOSS, "a:" + DC, "u:" + DCO, "a:" + CACC, "u:" + CAP, "a:b:" + ONE, "a:b:" + TWO)) o.earned.remove(k);
        o.hit.remove(BOSS);
        o.hit.remove(CAP);
        o.hit.remove(DCO);
        o.setDirty();
        BizData.get(s).biz.remove(ONE);
        BizData.get(s).biz.remove(TWO);
        ManageData d = ManageData.get(s);
        d.accounts.remove(ACC);
        d.accounts.remove(DC);
        EconData.get(s).bal.remove(DCO);
        d.setDirty();
        BizData.get(s).biz.remove(BIZ);
        BizData.get(s).setDirty();
        DcData dc = DcData.get(s);
        dc.nodes.keySet().removeIf(k -> BlockPos.of(k).getX() >= X && BlockPos.of(k).getX() < X + 64 && BlockPos.of(k).getY() == Y);
        dc.charge.remove(new BlockPos(X + 1, Y, Z + 1).asLong());
        dc.due.remove(DCO);
        dc.worked.keySet().removeIf(k -> BlockPos.of(k).getX() >= X && BlockPos.of(k).getX() < X + 64 && BlockPos.of(k).getY() == Y);
        dc.setDirty();
        if (claim != null) PropertyData.get(s.overworld()).deeds.remove(claim);
        claim = null;
    }
}
