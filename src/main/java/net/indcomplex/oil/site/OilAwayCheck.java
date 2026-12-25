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
import net.indcomplex.economy.EconData;
import net.indcomplex.manage.AwayCap;
import net.indcomplex.manage.TempManager;

import java.util.List;
import java.util.UUID;

/**
 * "/indc check oilaway": three refineries with 3 pumpjacks and every unit run 3 minutes of real server ticks, with no player
 * on the server: away with a Site Manager, away without one, and one that counts as attended. Logs dollars per real hour.
 */
final class OilAwayCheck {
    private OilAwayCheck() {}
    private static final int TICKS = 3600, PER_HOUR = 72_000 / TICKS;
    private static final String[] NAME = {"away with a Site Manager", "away without a Site Manager", "online"};

    static void run(Checks.Report r) {
        var server = r.server;
        OilSites d = OilSites.get(server);
        List<OilPlots.Plot> plots = OilPlots.all().stream().filter(x -> !d.sites.containsKey(x.id())).limit(3).toList();
        if (!r.check("three unsold plots and nobody online", plots.size() == 3 && server.getPlayerList().getPlayerCount() == 0)) { r.done(); return; }
        EconData e = EconData.get(server);
        UUID[] owner = {new UUID(0, 7101), new UUID(0, 7102), new UUID(0, 7103)};
        RefinerySite[] s = new RefinerySite[3];
        long[] stock = new long[3];
        long now = server.overworld().getGameTime();
        OilSiteModule.checkHere = owner[2];
        for (int k = 0; k < 3; k++) {
            e.bal.put(owner[k], 1_000_000L);
            s[k] = OilSiteCheck.working(server, plots.get(k), owner[k], "", 3);
            if (k == 1) {
                s[k].staff.remove(Role.MANAGER);
                StaffData.get(server).crew(s[k].plot).hired &= ~(1 << Role.MANAGER.ordinal());
            }
            // fill the pipeline first, so the three minutes show a running site and not an empty one starting
            for (int i = 0; i < 40; i++) OilSiteModule.step(server, s[k], now, true, OilSiteModule.AWAY_PCT);
            d.forget(owner[k]);
            StaffData.Crew c = StaffData.get(server).crew(s[k].plot);
            java.util.Arrays.fill(c.left, 0);
            e.bal.put(owner[k], 1_000_000L);
            stock[k] = value(s[k]);
        }
        hours(r, server, plots.get(1), owner[1]);
        r.after(TICKS, () -> {
            long[] cash = new long[3], all = new long[3];
            for (int k = 0; k < 3; k++) {
                cash[k] = e.balance(owner[k]) - 1_000_000L;
                all[k] = cash[k] + value(s[k]) - stock[k];
                r.check(NAME[k] + ": $" + cash[k] * PER_HOUR + " per real hour in cash, $" + all[k] * PER_HOUR
                        + " with the change in stock at list price (3 minutes, sales less wages)", true);
            }
            r.check("without a Site Manager nothing is earned, made or paid", cash[1] == 0 && all[1] == 0, cash[1] + ", " + all[1]);
            r.check("away with a Site Manager it earns, and less than online", all[0] > 0 && all[0] < all[2], all[0] + " and " + all[2]);
            List<String> told = OilSiteModule.summary(server, owner[0]);
            r.check("the login summary names the refinery's earnings", told.size() == 1 && told.get(0).startsWith("Refinery: sold "), told);
            r.check("and tells it once", OilSiteModule.summary(server, owner[0]).isEmpty());
            OilSiteModule.checkHere = null;
            for (int k = 0; k < 3; k++) OilSiteCheck.drop(server, plots.get(k).id(), owner[k]);
            r.done();
        });
    }

    /**
     * One real hour of site steps (200) at once for 3, 8 and 14 pumpjacks, away with a Site Manager; the day's sales limits start
     * again twice (an hour is three game days). Then the stand-in and the offline limit on the same plot.
     */
    private static void hours(Checks.Report r, net.minecraft.server.MinecraftServer server, OilPlots.Plot unused, UUID unusedOwner) {
        OilSites d = OilSites.get(server);
        OilPlots.Plot plot = OilPlots.all().stream().filter(x -> !d.sites.containsKey(x.id())).findFirst().orElse(null);
        if (!r.check("a fourth plot for the hour runs", plot != null)) return;
        EconData e = EconData.get(server);
        UUID who = new UUID(0, 7104);
        AwayCap.forceLimit = 0L;
        for (int pumps : new int[]{3, 8, 14}) {
            long cash = hour(server, plot, who, pumps, false, new long[1]);
            r.check(pumps + " pumpjacks, away with a Site Manager: $" + cash + " in one real hour", cash > 0, OilSites.get(server).sites.get(plot.id()).pumpjacks.size() + " pumps left");
            OilSiteCheck.drop(server, plot.id(), who);
        }
        long[] low = new long[1];
        long cash = hour(server, plot, who, 3, true, low);
        String account = OilSiteModule.account(OilSites.get(server).sites.get(plot.id()));
        r.check("stand-in: the refinery sells and pays its wages out of that, never below what was there", cash > 0 && low[0] >= 1_000_000L, "$" + cash + ", low " + low[0]);
        TempManager.drop(server, account);
        OilSiteCheck.drop(server, plot.id(), who);
        AwayCap.forceLimit = 0L;
        long free = hour(server, plot, who, 8, false, new long[1]);
        AwayCap.forget(server, account, who);
        AwayCap.forceLimit = 20_000L;
        cash = hour(server, plot, who, 8, false, new long[1]);
        long made = hour(server, plot, who, 8, false, new long[1]);
        r.check("past the offline limit the refinery goes on, slower", cash > 20_000 && made > 0 && made < free * 6 / 10, "$" + cash + ", then $" + made + ", unlimited $" + free);
        AwayCap.forceLimit = null;
        AwayCap.forget(server, account, who);
        OilSiteCheck.drop(server, plot.id(), who);
    }

    private static long hour(net.minecraft.server.MinecraftServer server, OilPlots.Plot plot, UUID who, int pumps, boolean standIn, long[] low) {
        EconData e = EconData.get(server);
        OilSites d = OilSites.get(server);
        e.bal.put(who, 1_000_000L);
        RefinerySite s = OilSiteCheck.working(server, plot, who, "", pumps);
        if (standIn) {
            s.staff.remove(Role.MANAGER);
            StaffData.get(server).crew(s.plot).hired &= ~(1 << Role.MANAGER.ordinal());
        }
        long now = server.overworld().getGameTime();
        for (int i = 0; i < 40; i++) OilSiteModule.step(server, s, now, true, OilSiteModule.AWAY_PCT);
        d.forget(who);
        java.util.Arrays.fill(StaffData.get(server).crew(s.plot).left, 0);
        e.bal.put(who, 1_000_000L);
        if (standIn) TempManager.give(server, OilSiteModule.account(s));
        low[0] = Long.MAX_VALUE;
        for (int i = 0; i < 200; i++) {
            if (i == 67 || i == 134) d.forget(who);
            OilSiteModule.step(server, s, now + (long) i * OilSiteModule.EVERY, false, OilSiteModule.AWAY_PCT);
            low[0] = Math.min(low[0], e.balance(who));
        }
        return e.balance(who) - 1_000_000L;
    }

    private static long value(RefinerySite s) {
        long n = 0;
        for (Product q : Product.values()) n += (s.amount(q) / RefinerySite.MB + s.atFiller[q.ordinal()] + s.depot[q.ordinal()]) * q.list;
        return n;
    }
}
