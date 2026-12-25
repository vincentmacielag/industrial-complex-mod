/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.Hooks;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class PoliceDirector {
    private PoliceDirector() {}

    static final class Squad {
        final List<PoliceCar> cars = new ArrayList<>();
        final List<PoliceCar> block = new ArrayList<>();
        final List<PoliceOfficer> blockCops = new ArrayList<>();
        final List<Long> blockBarriers = new ArrayList<>();
        PoliceHeli heli; long blockExpire, nextBlock, nextSpawn, cooldown, lastNews; Vec3 prev = Vec3.ZERO; double speed; long created;
        boolean standing;
    }
    private static final Map<UUID, Squad> SQUADS = new HashMap<>();
    private static final Set<Long> ACTIVE = new HashSet<>();
    public static String lastStatus = "";

    public static void tick(MinecraftServer srv) {
        ServerLevel ow = srv.overworld();
        long gt = ow.getGameTime();
        if (gt % 20 != 3) return;
        if (!LawConfig.police()) return;
        // stale barrier / light sweep
        if (gt % 200 == 3) sweepStale(srv);
        if (gt % 40 == 3) trackCrimes(srv, gt);
        if (gt % 200 == 23) sendPosters(srv, gt);
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            Squad sq = SQUADS.get(p.getUUID());
            int stars = Wanted.level(p);
            boolean eligible = stars >= 3 && !Arrest.isJailed(p) && !p.isCreative() && !p.isSpectator() && p.isAlive() && p.level() instanceof ServerLevel;
            if (!eligible) {
                if (sq != null) { standDown(p, sq, ow); if (sq.cars.isEmpty() && sq.block.isEmpty() && sq.heli == null) SQUADS.remove(p.getUUID()); }
                continue;
            }
            ServerLevel sl = (ServerLevel) p.level();
            if (sl != ow) continue;
            if (sq == null) { sq = new Squad(); sq.created = gt; sq.nextSpawn = gt + 300; SQUADS.put(p.getUUID(), sq); announce(p, sq, gt); }
            sq.speed = sq.prev == Vec3.ZERO ? 0 : p.position().subtract(sq.prev).multiply(1, 0, 1).length();   // blocks per second
            sq.prev = p.position();
            sq.cars.removeIf(c -> c.isRemoved()); sq.block.removeIf(c -> c.isRemoved()); sq.blockCops.removeIf(c -> c.isRemoved());
            if (sq.heli != null && sq.heli.isRemoved()) sq.heli = null;
            if (Law.policeSees(p)) sq.cooldown = 0; 
            long lastSeen = Law.SEEN.getOrDefault(p.getUUID(), sq.created);
            if (sq.cooldown > gt) { standDown(p, sq, sl); continue; }
            if (gt - lastSeen > Math.min(LawConfig.searchTicks(), 40 * 20)) {
                p.displayClientMessage(Component.literal("Police lost track of you. Stay hidden while the stars fade.").withStyle(ChatFormatting.GREEN), true);
                Law.SEEN.remove(p.getUUID());
                standDown(p, sq, sl); sq.cooldown = gt + 1200; sq.created = gt; continue;
            }
            if (sq.blockExpire > 0 && gt > sq.blockExpire) clearRoadblock(sl, sq);
            int wantCars = stars == 3 ? 1 : stars == 4 ? 2 : 3;
            int total = Law.UNITS.size();
            if (sq.cars.size() < wantCars && total < LawConfig.maxPolice() - 3 && gt >= sq.nextSpawn) {
                boolean van = stars >= 5 && sq.cars.stream().noneMatch(PoliceCar::isVan);
                PoliceCar c = dispatchParked(sl, p, gt);
                if (c == null) c = spawnCar(sl, p, van, gt);
                if (c != null) sq.cars.add(c);
                sq.nextSpawn = gt + 200;
            }
            if (stars >= 4 && sq.heli == null && total < LawConfig.maxPolice() - 1) sq.heli = launchHeli(sl, p, gt);
            if (stars >= 4 && sq.block.isEmpty() && gt >= sq.nextBlock && sq.speed > 3.5 && total < LawConfig.maxPolice() - 6) {
                if (buildRoadblock(sl, p, sq, gt)) sq.nextBlock = gt + 20 * 70; else sq.nextBlock = gt + 100;
            }
            if (stars < 4 && sq.heli != null) { sq.heli.retire(); sq.heli = null; }
        }
        // squads whose player left
        for (var it = SQUADS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (srv.getPlayerList().getPlayer(e.getKey()) == null) { standDownAll(e.getValue(), ow); it.remove(); }
        }
    }

    private static void announce(ServerPlayer p, Squad sq, long gt) {
        p.sendSystemMessage(Component.literal("Police are on their way. Units: " + Wanted.level(p) + "-star response.").withStyle(ChatFormatting.AQUA));
        if (gt - sq.lastNews > 6000)
            Hooks.postNews.post(p.serverLevel(), "police", Component.literal("MANHUNT: police pursue " + p.getGameProfile().getName() + " (" + Wanted.level(p) + " stars)"), p.blockPosition());
        sq.lastNews = gt;
    }

    private static void standDown(ServerPlayer p, Squad sq, ServerLevel sl) {
        for (PoliceCar c : sq.cars) if (!c.isRemoved()) c.retire();
        sq.cars.clear();
        if (sq.heli != null) { sq.heli.retire(); sq.heli = null; }
        if (!sq.block.isEmpty() || !sq.blockBarriers.isEmpty()) clearRoadblock(sl, sq);
        // officers on foot: they discard themselves when no target; nudge them
        for (Entity u : Law.UNITS) if (u instanceof PoliceOfficer o && o.role() != PoliceOfficer.DESK && p.distanceToSqr(o) < 100 * 100 && Wanted.level(p) < 3) {}
    }
    private static void standDownAll(Squad sq, ServerLevel sl) {
        for (PoliceCar c : sq.cars) if (!c.isRemoved()) c.retire();
        if (sq.heli != null) sq.heli.retire();
        clearRoadblock(sl, sq);
        sq.cars.clear(); sq.heli = null;
    }

    // ------------------------------------------------------------------ spawning
    private static PoliceCar dispatchParked(ServerLevel sl, ServerPlayer p, long gt) {
        PoliceCar best = null; double bd = 170 * 170;
        for (Entity u : Law.UNITS) if (u instanceof PoliceCar c && c.mode() == PoliceCar.PARKED && c.level() == sl && !c.isRemoved()) {
            double d = c.distanceToSqr(p);
            if (d < bd) { bd = d; best = c; }
        }
        if (best != null) best.dispatch(p, gt);
        return best;
    }
    private static PoliceHeli launchHeli(ServerLevel sl, ServerPlayer p, long gt) {
        PoliceHeli best = null; double bd = 900 * 900;
        for (Entity u : Law.UNITS) if (u instanceof PoliceHeli h && !h.flying() && h.level() == sl && !h.isRemoved()) {
            double d = h.distanceToSqr(p);
            if (d < bd) { bd = d; best = h; }
        }
        if (best != null) { best.dispatch(p, gt); return best; }
        double a = sl.random.nextDouble() * Math.PI * 2;
        double x = p.getX() + Math.cos(a) * 120, z = p.getZ() + Math.sin(a) * 120;
        PoliceHeli h = PoliceHeli.spawn(sl, x, p.getY() + 45, z, (float) (a * Mth.RAD_TO_DEG), true);
        if (h != null) h.dispatch(p, gt);
        return h;
    }
    private static PoliceCar spawnCar(ServerLevel sl, ServerPlayer p, boolean van, long gt) {
        BlockPos g = findSpot(sl, p.position(), 62, 100, true, 18);
        if (g == null) return null;
        float yaw = (float) (Mth.atan2(-(p.getX() - g.getX()), p.getZ() - g.getZ()) * Mth.RAD_TO_DEG);
        PoliceCar c = PoliceCar.spawn(sl, g.getX() + 0.5, g.getY() + 1.0, g.getZ() + 0.5, yaw, van ? 1 : 0, PoliceCar.RESPOND);
        if (c != null) c.dispatch(p, gt);
        return c;
    }
    /** A loaded, flat ground spot 'min..max' from origin (prefers road blocks); null if none found. */
    static BlockPos findSpot(ServerLevel sl, Vec3 origin, int min, int max, boolean preferRoad, int tries) {
        BlockPos any = null;
        for (int i = 0; i < tries; i++) {
            double a = sl.random.nextDouble() * Math.PI * 2, d = min + sl.random.nextDouble() * (max - min);
            int x = Mth.floor(origin.x + Math.cos(a) * d), z = Mth.floor(origin.z + Math.sin(a) * d);
            if (!net.indcomplex.core.ChunkGate.hasChunk(sl, x >> 4, z >> 4)) continue;
            int gy = Law.groundY(sl, x, z, Mth.floor(origin.y) + 24);
            if (gy == Integer.MIN_VALUE) continue;
            BlockPos g = new BlockPos(x, gy, z);
            BlockState gs = sl.getBlockState(g);
            if (!gs.getFluidState().isEmpty()) continue;
            if (!sl.getBlockState(g.above()).getCollisionShape(sl, g.above()).isEmpty() || !sl.getBlockState(g.above(2)).getCollisionShape(sl, g.above(2)).isEmpty()) continue;
            if (!sl.getBlockState(g.above()).getFluidState().isEmpty()) continue;
            boolean flat = true;
            for (int[] o : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
                int h = Law.groundY(sl, x + o[0], z + o[1], gy + 3);
                if (h == Integer.MIN_VALUE || Math.abs(h - gy) > 1) { flat = false; break; }
            }
            if (!flat) continue;
            if (Law.isRoad(gs)) return g;
            if (any == null) any = g;
            if (!preferRoad) return g;
        }
        return any;
    }

    // ------------------------------------------------------------------ roadblock
    private static boolean buildRoadblock(ServerLevel sl, ServerPlayer p, Squad sq, long gt) {
        Vec3 v = p.position().subtract(sq.prev.equals(p.position()) ? p.position().add(0, 0, -1) : sq.prev);
        float heading = (float) (Mth.atan2(-(p.getDeltaMovement().x), p.getDeltaMovement().z) * Mth.RAD_TO_DEG);
        Vec3 dv = p.getDeltaMovement();
        if (dv.horizontalDistanceSqr() < 1e-4) heading = (float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG);
        BlockPos road = Hooks.roadAhead.find(sl, p.blockPosition(), heading, 90);
        Vec3 dir = Vec3.directionFromRotation(0, heading);
        BlockPos center = null;
        if (road != null) {
            int gy = Law.groundY(sl, road.getX(), road.getZ(), road.getY() + 8);
            if (gy != Integer.MIN_VALUE) center = new BlockPos(road.getX(), gy, road.getZ());
        }
        if (center == null) {
            for (int dist = 82; dist <= 100 && center == null; dist += 6) {
                int x = Mth.floor(p.getX() + dir.x * dist), z = Mth.floor(p.getZ() + dir.z * dist);
                if (!net.indcomplex.core.ChunkGate.hasChunk(sl, x >> 4, z >> 4)) continue;
                int gy = Law.groundY(sl, x, z, Mth.floor(p.getY()) + 24);
                if (gy == Integer.MIN_VALUE) continue;
                BlockPos g = new BlockPos(x, gy, z);
                if (!sl.getBlockState(g).getFluidState().isEmpty()) continue;
                center = g;
            }
        }
        if (center == null) return false;
        // across the player's heading
        Vec3 perp = Vec3.directionFromRotation(0, heading + 90);
        // 2 cruisers side by side across the line, officers behind them (further along the heading), barriers on the free road width
        float carYaw = heading + 90;
        int placed = 0;
        for (int k = -1; k <= 1; k += 2) {
            double off = 1.5 * k;
            int x = Mth.floor(center.getX() + 0.5 + perp.x * off), z = Mth.floor(center.getZ() + 0.5 + perp.z * off);
            int gy = Law.groundY(sl, x, z, center.getY() + 4);
            if (gy == Integer.MIN_VALUE || !sl.getBlockState(new BlockPos(x, gy, z)).getFluidState().isEmpty()) continue;
            PoliceCar c = PoliceCar.spawn(sl, x + 0.5, gy + 1.0, z + 0.5, carYaw + (k < 0 ? 12 : -12), 0, PoliceCar.BLOCK);
            if (c != null) { sq.block.add(c); placed++; c.stationId = -2; }
        }
        if (placed == 0) return false;
        LawData d = LawData.get(sl.getServer());
        for (int i = -8; i <= 8; i++) {
            if (Math.abs(i) < 3) continue;
            int x = Mth.floor(center.getX() + 0.5 + perp.x * i), z = Mth.floor(center.getZ() + 0.5 + perp.z * i);
            if (!net.indcomplex.core.ChunkGate.hasChunk(sl, x >> 4, z >> 4)) continue;
            int gy = Law.groundY(sl, x, z, center.getY() + 4);
            if (gy == Integer.MIN_VALUE) continue;
            BlockPos b = new BlockPos(x, gy + 1, z);
            if (!sl.getBlockState(new BlockPos(x, gy, z)).getFluidState().isEmpty()) continue;
            if (!sl.getBlockState(b).isAir() && !sl.getBlockState(b).canBeReplaced()) continue;
            if (Math.abs(gy - center.getY()) > 2) continue;
            if (!Law.isRoad(sl.getBlockState(new BlockPos(x, gy, z))) && Math.abs(i) > 5) continue;
            sl.setBlock(b, LawBlocks.BARRIER.get().defaultBlockState().setValue(LawBlocks.BarrierBlock.FACING, net.minecraft.core.Direction.fromYRot(heading + 90)), 3);
            sq.blockBarriers.add(b.asLong()); ACTIVE.add(b.asLong()); d.barriers.add(b.asLong());
        }
        d.setDirty();
        for (int k = 0; k < 2; k++) {
            double off = (k == 0 ? -2.5 : 2.5), back = 3.5;
            int x = Mth.floor(center.getX() + 0.5 + perp.x * off + dir.x * back), z = Mth.floor(center.getZ() + 0.5 + perp.z * off + dir.z * back);
            int gy = Law.groundY(sl, x, z, center.getY() + 4);
            PoliceOfficer o = PoliceOfficer.spawn(sl, x + 0.5, gy == Integer.MIN_VALUE ? center.getY() + 1 : gy + 1, z + 0.5, PoliceOfficer.PATROL);
            if (o != null) sq.blockCops.add(o);
        }
        sq.blockExpire = gt + 20 * 150;
        p.sendSystemMessage(Component.literal("Roadblock ahead!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        lastStatus = "roadblock at " + center.toShortString();
        return true;
    }
    private static void clearRoadblock(ServerLevel sl, Squad sq) {
        LawData d = LawData.get(sl.getServer());
        for (long l : sq.blockBarriers) { removeBarrier(sl, BlockPos.of(l)); ACTIVE.remove(l); d.barriers.remove(l); }
        d.setDirty();
        sq.blockBarriers.clear();
        for (PoliceCar c : sq.block) if (!c.isRemoved()) c.retire();
        for (PoliceOfficer o : sq.blockCops) if (!o.isRemoved()) o.discard();
        sq.block.clear(); sq.blockCops.clear(); sq.blockExpire = 0;
    }
    private static boolean removeBarrier(ServerLevel sl, BlockPos p) {
        if (!net.indcomplex.core.ChunkGate.has(sl, p)) return false;
        BlockState s = sl.getBlockState(p);
        if (s.is(LawBlocks.BARRIER.get()) || s.is(Blocks.LIGHT)) sl.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        return true;
    }
    /** Barriers/lights left over from a crash or unloaded chunks. */
    private static void sweepStale(MinecraftServer srv) {
        ServerLevel ow = srv.overworld(); LawData d = LawData.get(srv);
        if (d.barriers.isEmpty()) return;
        boolean ch = false;
        for (var it = d.barriers.iterator(); it.hasNext(); ) {
            long l = it.next();
            if (ACTIVE.contains(l)) continue;
            BlockPos p = BlockPos.of(l);
            if (PoliceHeliLightRegistry.isLive(l)) continue;
            if (net.indcomplex.core.ChunkGate.has(ow, p)) { removeBarrier(ow, p); it.remove(); ch = true; }
        }
        if (ch) d.setDirty();
    }
    static final class PoliceHeliLightRegistry {
        static boolean isLive(long l) {
            for (Entity u : Law.UNITS) if (u instanceof PoliceHeli h && h.lightPos != null && h.lightPos.asLong() == l) return true;
            return false;
        }
    }
    public static void cleanup(MinecraftServer srv) { SQUADS.clear(); ACTIVE.clear(); }
    public static void shutdown(MinecraftServer srv) {
        ServerLevel ow = srv.overworld(); LawData d = LawData.get(srv);
        for (var s : SQUADS.values()) standDownAll(s, ow);
        for (Entity u : new ArrayList<>(Law.UNITS)) if (u instanceof PoliceHeli h) h.discard();
        SQUADS.clear();
        for (var it = d.barriers.iterator(); it.hasNext(); ) { BlockPos p = BlockPos.of(it.next()); if (net.indcomplex.core.ChunkGate.has(ow, p)) { removeBarrier(ow, p); it.remove(); } }
        d.setDirty();
    }

    // ------------------------------------------------------------------ posters
    private static void trackCrimes(MinecraftServer srv, long gt) {
        LawData d = LawData.get(srv);
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            int s = Wanted.level(p);
            if (s < 2 || Arrest.isJailed(p) || p.isCreative()) continue;
            LawData.Crime c = d.crimes.computeIfAbsent(p.getUUID(), k -> new LawData.Crime());
            c.name = p.getGameProfile().getName(); c.peak = Math.max(c.peak, s); c.last = gt; d.setDirty();
        }
    }
    private static void sendPosters(MinecraftServer srv, long gt) {
        LawData d = LawData.get(srv);
        List<LawNet.Poster> list = new ArrayList<>();
        for (var e : d.crimes.entrySet()) {
            LawData.Crime c = e.getValue();
            ServerPlayer q = srv.getPlayerList().getPlayer(e.getKey());
            if (gt - c.last > 24000 || q == null || Arrest.isJailed(q)) { continue; }
            int now = Wanted.level(q);
            int stars = Math.max(now, c.peak);
            list.add(new LawNet.Poster(e.getKey(), c.name, stars, 1000 * stars * stars));
            if (list.size() >= 12) break;
        }
        d.crimes.entrySet().removeIf(e -> gt - e.getValue().last > 48000);
        LawNet.Posters pk = new LawNet.Posters(list);
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) LawNet.send(p, pk);
    }
    /** Dev: send posters right now. */
    public static void forcePosters(MinecraftServer srv) { sendPosters(srv, srv.overworld().getGameTime()); }
    public static int squadCount() { return SQUADS.size(); }
}
