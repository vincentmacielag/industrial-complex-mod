/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.oil.site;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Days;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilField;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * "/indc check pumps": the layout and the day count, anywhere. The others are for a COPY of a world with a sold plot:
 * pumpsold fills it to 24 with the old installer's own placing and holds the move, pumpsreport tells counts and money,
 * pumpsgo tries the repair of a broken-off move and lets the move run, pumpsfill buys up to the most.
 */
final class PumpCheck {
    private PumpCheck() {}

    private static final String PLOT = "oil_verdant";

    static void run(Checks.Report r) {
        for (OilPlots.Plot p : OilPlots.all()) {
            OilPlots.Rect f = p.field();
            List<int[]> at = PumpLayout.places(f);
            Set<Long> seen = new HashSet<>();
            boolean inside = true;
            for (int[] a : at) {
                seen.add(BlockPos.asLong(a[0], 0, a[1]));
                inside &= a[0] - f.x0() >= 20 && f.x1() - a[0] >= 20 && a[1] - f.z0() >= 20 && f.z1() - a[1] >= 20;
            }
            double nearest = 1e9;
            for (int i = 0; i < 24; i++) for (int j = 0; j < i; j++) nearest = Math.min(nearest, Math.hypot(at.get(i)[0] - at.get(j)[0], at.get(i)[1] - at.get(j)[1]));
            r.check(p.id() + ": " + seen.size() + " places, 20 off every edge, first 24 at least " + (int) nearest + " apart",
                    seen.size() == OilInstall.MAX_PUMPS && inside && nearest >= 33);
        }
        ServerLevel ow = r.server.overworld();
        long was = ow.getDayTime(), day = Days.of(ow);
        ow.setDayTime(1000);
        r.check("the clock set back: the day stays", Days.of(ow) == day, Days.of(ow) + " / " + day);
        ow.setDayTime(was + 400 * 24000L);
        long then = Days.of(ow);
        r.check("400 days forward counts as one day at most", then - day <= 1, then - day);
        ow.setDayTime(1000);
        Days.of(ow);
        ow.setDayTime(was + 800 * 24000L);
        r.check("back and forward again gives no second day", Days.of(ow) == then, Days.of(ow) - then);
        ow.setDayTime(was);
        RefinerySite t = new RefinerySite("check", new java.util.UUID(0, 5), "");
        t.pumpLayout = 1;
        r.check("the site remembers that its pumpjacks were moved", RefinerySite.load(t.save()).pumpLayout == 1);
        money(r);
        r.done();
    }

    private static void money(Checks.Report r) {
        MinecraftServer server = r.server;
        OilPlots.Plot plot = OilPlots.all().stream().filter(x -> !OilSites.get(server).sites.containsKey(x.id())).findFirst().orElse(null);
        if (!r.check("a free plot for the money runs", plot != null)) return;
        java.util.UUID who = new java.util.UUID(0, 7105);
        Long limit = net.indcomplex.manage.AwayCap.forceLimit;
        try {
            net.indcomplex.manage.AwayCap.forceLimit = 0L;
            long[][] on = new long[3][], away = new long[3][];
            int[] counts = {8, 24, 48};
            double fuel = OilStaff.event(server);
            for (int i = 0; i < 3; i++) {
                on[i] = hour(server, plot, who, counts[i], true);
                away[i] = hour(server, plot, who, counts[i], false);
                r.check(counts[i] + " pumpjacks: online $" + on[i][0] + " (pipeline " + on[i][1] + " barrels), away $" + away[i][0] + " (pipeline " + away[i][1] + ") an hour",
                        on[i][0] > 0 && away[i][0] > 0);
                // the limit is for a day with the normal fuel price: the refined products follow it, the crude in the pipeline does not
                long pipe = on[i][1] * OilStaff.PIPE_PRICE, normal = Math.round((on[i][0] - pipe) / fuel) + pipe;
                r.check(counts[i] + " pumpjacks: $" + normal + " an hour at the normal fuel price (today x" + String.format(java.util.Locale.US, "%.2f", fuel) + "), at most 920000", normal <= 920_000);
            }
            r.check("8 pumpjacks: nothing by pipeline", on[0][1] == 0 && away[0][1] == 0);
            long extra = on[2][1] * OilStaff.PIPE_PRICE;
            double hours = extra == 0 ? 0 : 40.0 * OilInstall.each(OilInstall.PUMP) / extra;
            r.check("pumpjacks 9 to 48 pay themselves back in " + String.format("%.2f", hours) + " h online", hours > 2.4 && hours < 3.6);
            lanes(java.util.List.of("pumps"));
            long[] off = hour(server, plot, who, 48, true);
            net.indcomplex.core.Lanes.forget();
            r.check("lane off, 48 pumpjacks: nothing by pipeline, $" + off[0] + " as with 8 $" + on[0][0], off[1] == 0);
            r.check("the pipeline money is paid once: 48 lane on - lane off = " + (on[2][0] - off[0]) + ", barrels x price = " + extra, Math.abs(on[2][0] - off[0] - extra) <= extra / 50);
            net.indcomplex.manage.AwayCap.forceLimit = 20_000L;
            long[] low = hour(server, plot, who, 48, false);
            r.check("past the offline limit 20000 the refinery and pipeline go on, slower: $" + low[0], low[0] > 20_000 && low[0] < away[2][0] * 6 / 10);
            net.indcomplex.manage.AwayCap.forceLimit = 1L;
            long[] after = hour(server, plot, who, 48, false);
            r.check("48 pumpjacks away past the limit: $" + after[0] + " an hour, about a fifth of online $" + on[2][0],
                    after[0] > on[2][0] * 15 / 100 && after[0] < on[2][0] * 25 / 100);
            net.indcomplex.manage.AwayCap.forceLimit = 20_000L;
            lanes(java.util.List.of("offrate"));
            net.indcomplex.manage.AwayCap.forget(server, who.toString(), who);
            long[] hard = hour(server, plot, who, 48, false);
            net.indcomplex.core.Lanes.forget();
            r.check("lane offrate off: the offline limit 20000 is hard again: $" + hard[0], hard[0] <= 20_000);
            RefinerySite t = new RefinerySite("check", who, "");
            t.pipeMb = 700; t.awayPiped = 3; t.awayPipeMoney = 30;
            RefinerySite back = RefinerySite.load(t.save());
            var bare = t.save();
            bare.remove("pipeMb"); bare.remove("awayPiped"); bare.remove("awayPipeMoney");
            r.check("pipeline counts are saved; an old save loads with none", back.pipeMb == 700 && back.awayPiped == 3 && back.awayPipeMoney == 30 && RefinerySite.load(bare).pipeMb == 0);
        } finally {
            net.indcomplex.core.Lanes.forget();
            net.indcomplex.manage.AwayCap.forceLimit = limit;
            OilSiteCheck.drop(server, plot.id(), who);
        }
    }

    private static void lanes(List<String> off) {
        try {
            var m = net.indcomplex.core.Lanes.class.getDeclaredMethod("remote", List.class);
            m.setAccessible(true);
            m.invoke(null, off);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** {money made, barrels by pipeline} in one hour; the tanks are filled first, the day's limits start again twice. */
    private static long[] hour(MinecraftServer server, OilPlots.Plot plot, java.util.UUID who, int pumps, boolean here) {
        OilSiteCheck.drop(server, plot.id(), who);
        net.indcomplex.manage.AwayCap.forget(server, who.toString(), who);
        EconData e = EconData.get(server);
        OilSites d = OilSites.get(server);
        e.bal.put(who, 1_000_000L);
        RefinerySite s = OilSiteCheck.working(server, plot, who, "", pumps);
        long now = server.overworld().getGameTime();
        for (int i = 0; i < 100; i++) OilSiteModule.step(server, s, now, true, OilSiteModule.AWAY_PCT);
        d.forget(who);
        java.util.Arrays.fill(StaffData.get(server).crew(s.plot).left, 0);
        e.bal.put(who, 1_000_000L);
        net.indcomplex.manage.AwayCap.forget(server, OilSiteModule.account(s), who);
        long piped = 0;
        for (int i = 0; i < 200; i++) {
            if (i == 67 || i == 134) d.forget(who);
            s.pipeLast = 0;
            OilSiteModule.step(server, s, now + (long) i * OilSiteModule.EVERY, here, OilSiteModule.AWAY_PCT);
            piped += s.pipeLast;
        }
        long[] out = {e.balance(who) - 1_000_000L, piped};
        net.indcomplex.manage.AwayCap.forget(server, OilSiteModule.account(s), who);
        return out;
    }

    private static RefinerySite site(Checks.Report r) {
        RefinerySite s = OilSites.get(r.server).sites.get(PLOT);
        if (!r.check("this world has the sold plot " + PLOT, s != null)) r.done();
        return s;
    }

    /** Runs then once the whole field is loaded. */
    private static void loaded(Checks.Report r, Runnable then) {
        OilPlots.Rect f = OilPlots.plot(PLOT).field();
        if (ChunkGate.ready(r.server.overworld(), f.x0() - 16, f.z0() - 16, f.x1() + 16, f.z1() + 16)) then.run();
        else r.after(20, () -> loaded(r, then));
    }

    static void old(Checks.Report r) {
        RefinerySite s = site(r);
        if (s == null) return;
        PumpMove.hold = true;
        loaded(r, () -> {
            if (OilFlat.busy(r.server, PLOT)) { PumpMove.wholePlot(r.server.overworld(), OilPlots.plot(PLOT)); r.after(40, () -> waitCrews(r, s, 0)); return; }
            place24(r, s);
        });
    }

    private static void waitCrews(Checks.Report r, RefinerySite s, int tries) {
        if (OilFlat.busy(r.server, PLOT) && tries < 200) {
            PumpMove.wholePlot(r.server.overworld(), OilPlots.plot(PLOT));
            r.after(40, () -> waitCrews(r, s, tries + 1));
            return;
        }
        r.check("the ground crews are done (" + tries * 2 + " s)", !OilFlat.busy(r.server, PLOT));
        place24(r, s);
    }

    private static void place24(Checks.Report r, RefinerySite s) {
            ServerLevel lv = r.server.overworld();
            int had = s.pumpjacks.size();
            for (BlockPos q : OilInstall.slots(lv, OilPlots.plot(PLOT), OilInstall.OLD_MAX - had))
                OilInstall.place(lv, s, q, OilInstall.each(OilInstall.PUMP));
            int i = 0;
            for (long k : s.pumpjacks)
                if (lv.getBlockEntity(BlockPos.of(k)) instanceof PumpjackBlockEntity pj) { pj.buf = i++ % 5; pj.setChanged(); }
            s.pumpLayout = 0;
            OilSites.get(r.server).setDirty();
            r.check(had + " pumpjacks before, " + s.pumpjacks.size() + " now, the new ones set up by the old code", s.pumpjacks.size() == OilInstall.OLD_MAX);
            r.done();
    }

    /** count, standing, crude in the pumpjacks, paid prices, shop records, site crude and the owner's money */
    static void report(Checks.Report r) {
        RefinerySite s = site(r);
        if (s == null) return;
        loaded(r, () -> {
            ServerLevel lv = r.server.overworld();
            OilPlots.Rect f = OilPlots.plot(PLOT).field();
            int standing = 0, buf = 0, recs = 0, grid = 0, onField = 0, slowest = 0;
            long paid = 0;
            for (long k : s.pumpjacks) {
                BlockPos p = BlockPos.of(k);
                if (!(lv.getBlockEntity(p) instanceof PumpjackBlockEntity pj)) continue;
                standing++;
                buf += pj.buf;
                paid += pj.listPaid();
                var rec = ShopRegistry.get(r.server).recs.get(lv.dimension().location() + "|" + k);
                if (rec != null && rec.owner.equals(s.owner)) recs++;
                if (PumpLayout.oldGrid(f, p.getX(), p.getZ())) grid++;
                slowest = Math.max(slowest, PumpjackBlockEntity.ticksPerBarrel(OilField.richnessAt(lv, p.getX(), p.getZ())));
            }
            for (int cx = f.x0() >> 4; cx <= f.x1() >> 4; cx++)
                for (int cz = f.z0() >> 4; cz <= f.z1() >> 4; cz++)
                    for (var be : lv.getChunk(cx, cz).getBlockEntities().values())
                        if (be instanceof PumpjackBlockEntity && f.has(be.getBlockPos().getX(), be.getBlockPos().getZ())) onField++;
            r.check("listed " + s.pumpjacks.size() + ", standing " + standing + ", on the field " + onField + ", crude in them " + buf + ", list paid " + paid
                    + ", records " + recs + ", on the old grid " + grid + ", slowest " + slowest + " ticks a barrel, site crude " + s.amount(Product.CRUDE) / 1000
                    + ", paid and waiting " + s.due.size() + ", owner money " + EconData.get(r.server).balance(s.owner) + ", day " + Days.of(lv),
                    standing == s.pumpjacks.size() && onField == standing);
            r.done();
        });
    }

    /** The three ways a stopped server can leave a move, then the real move. */
    static void go(Checks.Report r) {
        RefinerySite s = site(r);
        if (s == null) return;
        loaded(r, () -> {
            MinecraftServer server = r.server;
            ServerLevel lv = server.overworld();
            OilPlots.Plot plot = OilPlots.plot(PLOT);
            BlockPos from = BlockPos.of(s.pumpjacks.iterator().next());
            BlockPos to = PumpLayout.spot(lv, plot, PumpLayout.places(plot.field()).get(OilInstall.MAX_PUMPS - 1), Set.of(), 9999);
            if (!r.check("a free place to try on", to != null)) { PumpMove.hold = false; r.done(); return; }
            int count = s.pumpjacks.size();
            for (String how : new String[]{"not started", "old one left", "neither saved"}) {
                PumpjackBlockEntity pj = (PumpjackBlockEntity) lv.getBlockEntity(from);
                pj.buf = 9;
                PumpMove.Move m = new PumpMove.Move();
                m.from = from.asLong(); m.to = to.asLong(); m.owner = s.owner.toString();
                m.tag = pj.saveWithFullMetadata(lv.registryAccess());
                PumpMove.Moves moves = PumpMove.Moves.get(server);
                moves.list.add(m);
                if (how.equals("old one left")) {
                    OilInstall.place(lv, s, to, OilInstall.each(OilInstall.PUMP));
                } else if (how.equals("neither saved")) {
                    lv.removeBlockEntity(from);
                    for (BlockPos q : PumpLayout.cells(from)) { lv.removeBlockEntity(q); lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18); }
                }
                PumpMove.repair(server, lv, moves, m);
                moves.list.remove(m);
                boolean one = lv.getBlockState(to).is(Oil.PUMPJACK.get()) && !lv.getBlockState(from).is(Oil.PUMPJACK.get());
                r.check("repair, " + how + ": one pumpjack, at the new place, list " + s.pumpjacks.size(), one && s.pumpjacks.size() == count
                        && s.pumpjacks.contains(to.asLong()) && lv.getBlockEntity(to) instanceof PumpjackBlockEntity now
                        && (how.equals("old one left") || now.buf == 9));
                // back again for the next case and the real move
                OilFlat.move(lv, to, lv.getBlockState(to), from);
                s.pumpjacks.remove(to.asLong());
                s.pumpjacks.add(from.asLong());
            }
            PumpMove.hold = false;
            waiting(r, s, 0);
        });
    }

    private static void waiting(Checks.Report r, RefinerySite s, int secs) {
        if (s.pumpLayout == 1 || secs > 120) {
            r.check("moved into the layout in " + secs + " s", s.pumpLayout == 1);
            r.done();
        } else r.after(20, () -> waiting(r, s, secs + 1));
    }

    static void fill(Checks.Report r) {
        RefinerySite s = site(r);
        if (s == null) return;
        int[] want = new int[OilInstall.KINDS];
        want[OilInstall.PUMP] = 99;
        int n = OilInstall.free(s, OilInstall.PUMP);
        for (int i = 0; i < n; i++) s.due.put("pump#" + i, OilInstall.each(OilInstall.PUMP));
        filling(r, s, 0);
    }

    private static void filling(Checks.Report r, RefinerySite s, int tries) {
        long t = System.nanoTime();
        OilInstall.install(r.server, s);
        long ms = (System.nanoTime() - t) / 1_000_000;
        if (ms > 25) net.indcomplex.IndComplex.LOG.info("pumps: install step took {} ms", ms);
        if (s.due.isEmpty() || tries > 100) {
            r.check("filled to " + s.pumpjacks.size() + " of " + OilInstall.maxPumps() + ", " + s.due.size() + " waiting", s.pumpjacks.size() == OilInstall.maxPumps());
            r.done();
        } else r.after(10, () -> filling(r, s, tries + 1));
    }
}
