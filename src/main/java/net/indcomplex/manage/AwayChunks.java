/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.core.Config;
import net.indcomplex.datacenter.DcBlock;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.RobotList;
import net.indcomplex.business.Business;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AwayChunks {
    private AwayChunks() {}
    private static final int LASTS = 60, EVERY = 20;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indc_offline", Comparator.comparingLong(ChunkPos::toLong), LASTS);
    private static Set<ChunkPos> wanted = Set.of();

    public static int held() { return wanted.size() + sites.size() + asked; }

    private static Set<ChunkPos> sites = Set.of();
    private static int asked;
    private static final Set<UUID> tooMany = new java.util.HashSet<>();

    static void clear() { wanted = Set.of(); sites = Set.of(); asked = 0; tooMany.clear(); pretend.clear(); }
    /** Set only by the self-check: owners to treat as online. */
    static final Set<UUID> pretend = new java.util.HashSet<>();

    static void tick(MinecraftServer s) {
        if (s.getTickCount() % EVERY != 3) return;
        wanted = Away.on() ? plan(s, Config.offlineChunksPerPlayer(), Config.offlineChunksServer()) : Set.of();
        sites = online(s, Config.siteChunksPerOwner(), Config.siteChunksServer());
        ServerLevel lv = s.overworld();
        // without players the world stops ticking machines after 15 s unless told otherwise
        if (!wanted.isEmpty() || !sites.isEmpty()) lv.resetEmptyTime();
        for (ChunkPos c : wanted) lv.getChunkSource().addRegionTicket(TICKET, c, 2, c);
        for (ChunkPos c : sites) lv.getChunkSource().addRegionTicket(TICKET, c, 2, c);
        // a button waiting for a robot that is not loaded: its chunk, until it is applied
        asked = 0;
        if (RobotList.on() && (s.getPlayerList().getPlayerCount() > 0 || !pretend.isEmpty()))
            for (RobotList.Rec r : RobotList.get(s).list(x -> !x.pending.isEmpty())) {
                ServerLevel at = RobotList.level(s, r.dim);
                if (at == null || asked >= 16) continue;
                ChunkPos c = new ChunkPos(r.pos);
                at.resetEmptyTime();
                at.getChunkSource().addRegionTicket(TICKET, c, 2, c);
                asked++;
            }
    }

    /** The chunks of the sites with work whose owner side has someone online. */
    static Set<ChunkPos> online(MinecraftServer s, int perOwner, int server) {
        Set<ChunkPos> all = new LinkedHashSet<>();
        if (!RobotList.on()) return all;
        List<UUID> here = new ArrayList<>(pretend);
        for (var p : s.getPlayerList().getPlayers()) if (!(p instanceof net.neoforged.neoforge.common.util.FakePlayer)) here.add(p.getUUID());
        if (here.isEmpty()) return all;
        Set<UUID> owners = new LinkedHashSet<>();
        for (Order o : OrderManager.get(s).openOrders()) owners.add(o.owner);
        List<UUID> turn = new ArrayList<>(owners);
        // when the server limit does not fit everyone, the first place moves on every 10 minutes
        if (!turn.isEmpty()) java.util.Collections.rotate(turn, -(int) (s.overworld().getGameTime() / 12000 % turn.size()));
        for (UUID who : turn) {
            if (here.stream().noneMatch(p -> Business.canUse(p, who))) continue;
            List<BlockPos> anchors = RobotList.work(s, who);
            if (anchors.isEmpty()) { tooMany.remove(who); continue; }
            int before = all.size();
            add(all, chunks(anchors, perOwner), Math.min(server, before + perOwner));
            if (all.size() == before && server <= before && tooMany.add(who)) {
                var p = s.getPlayerList().getPlayer(who);
                if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Robots] The server already keeps as many sites running as it may: yours waits until you are near it."));
            }
        }
        return all;
    }

    private static void add(Set<ChunkPos> all, List<ChunkPos> more, int most) {
        for (ChunkPos c : more) if (all.size() < most) all.add(c);
    }

    /** The chunks under the anchors and 4 blocks around; the whole box between them when that fits (robots walk there). */
    static List<ChunkPos> chunks(List<BlockPos> anchors, int most) {
        Set<ChunkPos> out = new LinkedHashSet<>();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : anchors)
            for (int x = p.getX() - 4 >> 4; x <= p.getX() + 4 >> 4; x++)
                for (int z = p.getZ() - 4 >> 4; z <= p.getZ() + 4 >> 4; z++) {
                    out.add(new ChunkPos(x, z));
                    x0 = Math.min(x0, x); z0 = Math.min(z0, z); x1 = Math.max(x1, x); z1 = Math.max(z1, z);
                }
        if (!out.isEmpty() && (long) (x1 - x0 + 1) * (z1 - z0 + 1) <= most)
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) out.add(new ChunkPos(x, z));
        return new ArrayList<>(out);
    }

    private static boolean quiet;

    public static Set<ChunkPos> planForCheck(MinecraftServer s) {
        Boolean was = Away.forceShift;
        Away.forceShift = true;
        quiet = true;
        try { return plan(s, Config.offlineChunksPerPlayer(), Config.offlineChunksServer()); }
        finally { Away.forceShift = was; quiet = false; }
    }

    static Set<ChunkPos> plan(MinecraftServer s, int perPlayer, int server) {
        Set<ChunkPos> all = new LinkedHashSet<>();
        Map<UUID, Integer> used = new HashMap<>();
        ManageData d = ManageData.get(s);
        PropertyData land = PropertyData.get(s.overworld());
        for (String account : d.accounts.keySet()) {
            if (!Away.onShift(s, account)) continue;
            UUID who = Away.owner(s, account);
            if (who == null) continue;
            List<BlockPos> anchors = new ArrayList<>();
            Long crate = d.crates.get(account);
            if (crate != null && openOrders(s, who)) anchors.add(BlockPos.of(crate));
            List<BlockPos> robots = new ArrayList<>(RobotList.on() ? RobotList.work(s, who) : List.of());
            if (openOrders(s, who)) robots.addAll(net.indcomplex.chips.FabCrew.anchors(s, who));
            DcData dc = DcData.get(s);
            for (var n : dc.nodes.entrySet()) {
                if (n.getValue().kind() != DcBlock.Kind.CONSOLE || !n.getValue().uplink()) continue;
                BlockPos at = BlockPos.of(n.getKey());
                Claim c = land.claimAt(at.getX(), at.getZ());
                if (c == null || c.owner == null || !account.equals(Away.of(c.owner, c.company() ? c.biz : ""))) continue;
                anchors.add(at);
                Long gen = dc.gens.get(n.getKey());
                if (gen != null) anchors.add(BlockPos.of(gen));
            }
            for (BlockPos at : anchors) {
                Claim c = land.claimAt(at.getX(), at.getZ());
                if (c == null || c.owner == null || !c.isMember(who)) continue;
                for (ChunkPos p : around(c, at)) {
                    if (used.getOrDefault(who, 0) >= perPlayer || all.size() >= server) break;
                    if (all.add(p)) used.merge(who, 1, Integer::sum);
                }
            }
            // the robots' site gets what it gets with someone online: cut off at 9 chunks, robots stop at the edge of their own lot
            int most = perPlayer <= 0 ? 0 : Math.max(perPlayer, Config.siteChunksPerOwner());
            for (ChunkPos p : chunks(robots, most)) {
                if (used.getOrDefault(who, 0) >= most || all.size() >= server) break;
                if (mine(land, p, who) && all.add(p)) used.merge(who, 1, Integer::sum);
            }
            if (!quiet && !anchors.isEmpty() && used.getOrDefault(who, 0) == 0)
                Away.stopped(s, account, "no chunks could be kept loaded for your machines (server limit, or not on your land)");
        }
        return all;
    }

    private static boolean mine(PropertyData land, ChunkPos p, UUID who) {
        BlockPos mid = p.getMiddleBlockPosition(64);
        for (int x : new int[]{p.getMinBlockX(), mid.getX(), p.getMaxBlockX()})
            for (int z : new int[]{p.getMinBlockZ(), mid.getZ(), p.getMaxBlockZ()}) {
                Claim c = land.claimAt(x, z);
                if (c != null && c.isMember(who)) return true;
            }
        return false;
    }

    private static boolean openOrders(MinecraftServer s, UUID who) {
        for (Order o : OrderManager.get(s).orders(who)) if (!o.state.over() && !o.paused) return true;
        return false;
    }

    /** The claim's chunks, nearest to the anchor first, the anchor's neighbours at most 4 away. */
    private static List<ChunkPos> around(Claim c, BlockPos at) {
        int ax = at.getX() >> 4, az = at.getZ() >> 4;
        List<ChunkPos> out = new ArrayList<>();
        for (int x = Math.max(c.x0 >> 4, ax - 4); x <= Math.min(c.x1 >> 4, ax + 4); x++)
            for (int z = Math.max(c.z0 >> 4, az - 4); z <= Math.min(c.z1 >> 4, az + 4); z++) out.add(new ChunkPos(x, z));
        out.sort(Comparator.comparingInt(p -> Math.abs(p.x - ax) + Math.abs(p.z - az)));
        return out;
    }
}
