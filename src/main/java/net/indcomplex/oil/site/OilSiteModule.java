/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.oil.site;

import net.indcomplex.business.Business;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

public final class OilSiteModule {
    private OilSiteModule() {}

    /** ticks a step; every unit rate x 1000 / (72000 / EVERY) is a whole number of millibarrels */
    public static final int EVERY = 360;
    /** speed away, percent: the other half of Away's rule, double wages per unit of work, is in OilStaff.run */
    static final int AWAY_PCT = 100 / net.indcomplex.manage.Away.WAGE_FACTOR;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(OilSiteModule::tick);
        NeoForge.EVENT_BUS.addListener(OilInstall::tick);
        NeoForge.EVENT_BUS.addListener(PumpMove::tick);
        NeoForge.EVENT_BUS.addListener(PumpMove::saved);
        Checks.add("pumps", PumpCheck::run);
        // these change a sold plot: only on a test server
        if (System.getenv("INDC_PUMPTEST") != null) {
        Checks.add("pumpsold", PumpCheck::old);
        Checks.add("pumpsgo", PumpCheck::go);
        Checks.add("pumpsfill", PumpCheck::fill);
        Checks.add("pumpsreport", PumpCheck::report);
        }
        NeoForge.EVENT_BUS.addListener(OilClear::tick);
        net.indcomplex.core.Checks.add("oilaway", OilAwayCheck::run);
        NeoForge.EVENT_BUS.addListener(OilFlat::tick);
        net.indcomplex.hq.my.Lines.register(new OilLine());
        net.indcomplex.manage.Away.EXTRA.add(OilSiteModule::summary);
        net.indcomplex.manage.TempManager.EXTRA.add(OilSiteModule::unmanaged);
        net.indcomplex.manage.TempManager.LEAVING.add(OilStaff::standInGone);
        // the finished building is not mined away by accident: sneaking takes a block down on purpose
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel lv) || e.getPlayer().isCreative() || e.getPlayer().isShiftKeyDown()) return;
            if (!Facility.part(lv, e.getPos(), e.getState())) return;
            e.setCanceled(true);
            e.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.literal("Part of your refinery building. Sneak while breaking to take it down."), true);
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate.class, e -> {
            if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel lv) e.getAffectedBlocks().removeIf(p -> Facility.part(lv, p, lv.getBlockState(p)));
        });
        Checks.add("oil", OilSiteCheck::run);
        // LAND: offers, sale guards, structures held off the unsold plots
        OilPlotSale.init();
        NeoForge.EVENT_BUS.addListener(OilPlotSale::commands);
        NeoForge.EVENT_BUS.addListener(OilLand::sync);
        net.indcomplex.landsale.Busy.add(OilLand::busy, OilLand::busyMove);   // 042: units, oil and crew go along to a company
        net.indcomplex.world.NoStructures.reserve(() -> Lanes.on("oil") ? OilPlots.all().stream()
                .map(p -> new int[]{p.box().x0(), p.box().z0(), p.box().x1(), p.box().z1()}).toList() : java.util.List.of());
    }

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % EVERY != 0 || !Lanes.on("oil")) return;
        OilSites d = OilSites.get(server);
        long now = server.overworld().getGameTime();
        for (RefinerySite s : d.sites.values())
            if (step(server, s, now, here(server, s), AWAY_PCT)) d.setDirty();
    }

    /**
     * One step of one site (every EVERY ticks). here = the owner side is online. Away, only pct of the steps do work.
     * True = the record changed. The self check calls it with its own clock.
     */
    static boolean step(MinecraftServer server, RefinerySite s, long now, boolean here, int pct) {
        if (!here) {
            // away: only a Site Manager (or the one-time stand-in) keeps it going
            if (pct <= 0 || !net.indcomplex.manage.Away.enabled() || !managed(server, s)) {
                if (s.stood || s.staff.isEmpty()) return false;
                s.stood = true;
                return true;
            }
            // the offline limit: nothing is used up and nobody is paid once not even one barrel of the best could be sold
            String account = account(s);
            if (net.indcomplex.manage.AwayCap.room(server, account) < OilStaff.dearest(server)) {
                net.indcomplex.manage.AwayCap.hit(server, account);
                OilPlant.sync(server.overworld(), s);
                return false;
            }
            s.slow += net.indcomplex.manage.AwayCap.slower() ? (int) Math.round(net.indcomplex.manage.AwayCap.rate(server, account) * 100) : pct;
            if (s.slow < 100) {
                // the units are still running: keep their lamps from going stale
                OilPlant.sync(server.overworld(), s);
                return true;
            }
            s.slow -= 100;
        }
        OilLand.pump(s, EVERY);
        OilUnits.run(s, now, EVERY);
        OilStaff.run(server, s, now, EVERY, !here);
        OilStaff.pipe(server, s, !here);
        OilPickup.run(server, s, !here);
        return true;
    }

    /** The site is running: the owner side is online, or the offline share lets it run without them. Lamps, people and set-up ask this. */
    public static boolean online(MinecraftServer server, RefinerySite s) {
        return here(server, s) || net.indcomplex.manage.Away.enabled() && managed(server, s);
    }

    static String account(RefinerySite s) { return net.indcomplex.manage.Away.of(s.owner, s.biz); }

    private static boolean managed(MinecraftServer server, RefinerySite s) {
        return s.staff.contains(Role.MANAGER) || standIn(server, s);
    }

    /** The stand-in runs this site: it has no Site Manager of its own. */
    static boolean standIn(MinecraftServer server, RefinerySite s) {
        return net.indcomplex.manage.TempManager.active(server, account(s)) && !StaffData.get(server).crew(s.plot).has(Role.MANAGER);
    }

    /** Running refineries without a Site Manager (TempManager, once). */
    static java.util.List<String> unmanaged(MinecraftServer server) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (RefinerySite s : OilSites.get(server).sites.values()) {
            StaffData.Crew c = StaffData.get(server).crew(s.plot);
            if (s.facility && c.hired != 0 && !c.has(Role.MANAGER)) out.add(account(s));
        }
        return out;
    }

    /** Set only by /indc check oilaway, which has no player: sites of this owner count as attended. */
    static UUID checkHere;

    private static boolean here(MinecraftServer server, RefinerySite s) {
        return s.owner.equals(checkHere) || present(server, s.owner, s.biz);
    }

    static java.util.List<String> summary(MinecraftServer server, UUID who) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (RefinerySite s : OilSites.get(server).sites.values()) {
            if (!who.equals(net.indcomplex.manage.Away.owner(server, net.indcomplex.manage.Away.of(s.owner, s.biz)))) continue;
            String line = OilStaff.awayLine(server, s);
            if (line != null) {
                out.add("Refinery: " + line.substring(line.indexOf(": ") + 2));
                OilStaff.settle(server, s);
            }
            if (s.stood) {
                if (!s.staff.contains(Role.MANAGER)) out.add("Refinery: stood still, there is no working Site Manager (People page).");
                s.stood = false;
                OilSites.get(server).setDirty();
            }
        }
        return out;
    }

    /** Someone of the owner's side is online (same rule as the data center sites). */
    public static boolean present(MinecraftServer server, UUID owner, String biz) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (biz.isEmpty() ? p.getUUID().equals(owner) || Business.canUse(p.getUUID(), owner) : Business.isMember(biz, p.getUUID())) return true;
        return false;
    }
}
