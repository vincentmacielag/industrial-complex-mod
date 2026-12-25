/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class MineBridge {
    private MineBridge() {}

    public static MineSites.Site siteOfPad(String pad) { return OreWork.siteOfPad(pad); }
    public static Claim claim(MinecraftServer s, String pad) { return OreWork.claim(s, pad); }
    public static boolean runs(MinecraftServer s, Claim c, UUID u) { return OreWork.runs(s, c, u); }
    /** The record of an owned claim, with whatever an old desk still holds moved into it. */
    public static OreData.Plot record(MinecraftServer s, Claim c) {
        OreData.Plot p = OreWork.record(s, c);
        MineSites.Site site = p == null ? null : MineSites.byId(p.site);
        if (site != null && OreApi.on()) for (MineDeskBE desk : OreWork.desks(s.overworld(), site, p.pad)) desk.migrate(p);
        return p;
    }
    public static String hire(ServerPlayer p, Claim c) { return OreWork.hire(p, c); }
    public static String dismiss(ServerPlayer p, Claim c) { return OreWork.dismiss(p, c); }
    public static String takeRobot(ServerPlayer p, Claim c) { return OreWork.takeRobot(p, c); }
    public static String stopRent(ServerPlayer p, String pad) { return OreWork.stopRent(p, pad); }
    public static String openStore(ServerPlayer p, String site, String account) { return OreWork.storeOf(p, site, account); }
    public static double toolMult(OreData.Plot p) { return OreWork.toolMult(p); }
    public static int perMiner(MineSites.Site s) { return s.quarry() ? OreWork.QUARRY_MINER : OreWork.MINE_MINER; }
    public static int perRobot(MineSites.Site s) { return s.quarry() ? OreWork.QUARRY_ROBOT : OreWork.MINE_ROBOT; }
    public static final String FULL = OreWork.FULL, LIMIT = OreWork.LIMIT, UNPAID = OreWork.UNPAID, BATTERY = OreWork.BATTERY;

    /** One whole game day of work, for the self-check: the same steps the server's tick takes. */
    public static void workDay(net.indcomplex.cargo.Env env, OreData d, OreData.Plot p, MineSites.Site s) {
        for (int i = 0; i < OreWork.DAY / OreWork.STEP; i++) OreWork.step(p);
        p.progress = 0;
        OreWork.period(env, d, p, s);
    }

    public static boolean openRack(ServerPlayer p, net.minecraft.core.BlockPos desk, Claim c) {
        if (p.distanceToSqr(desk.getX() + 0.5, desk.getY() + 0.5, desk.getZ() + 0.5) > 100 || !(p.serverLevel().getBlockEntity(desk) instanceof MineDeskBE be)) return false;
        Claim at = be.claim();
        if (at == null || !at.key.equals(c.key) || be.access(p) != null) return false;
        p.openMenu(be);
        return true;
    }
}
