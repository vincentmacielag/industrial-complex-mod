/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.traffic;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class TrafficManager {
    private TrafficManager() {}
    static final int[] COLORS = {0xFFC4452B, 0xFF2F6DB5, 0xFFE8E9EC, 0xFF3F8A52, 0xFF2E3238, 0xFFE0A81E, 0xFF8A8F96, 0xFF6B2D5C, 0xFF1F3A5F, 0xFFD97B2B};
    static final int[] BUS_COLORS = {0xFFE0A81E, 0xFF2F6DB5, 0xFFD84A3A};
    static final int MAX_TOTAL = 48;

    static void reset() { JOBS.clear(); }

    static void tick(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        long t = ow.getGameTime();
        if (!JOBS.isEmpty()) runJobs(ow);
        if (t % 20 == 3 && !ow.players().isEmpty()) spawnTick(ow);
        TrafficData d = TrafficData.get(ow);
        if (t % 200 == 11) d.tick(ow);
        // convoys
        if (!d.convoys.isEmpty()) {
            boolean sec = t % 20 == 9;
            for (TrafficData.Convoy c : d.convoys) {
                if (c.arrived) { c.present = false; continue; }
                if (sec) presence(ow, c);
                if (c.present) d.tickConvoy(ow, c, 1);
                else if (sec) d.tickConvoy(ow, c, 20);
            }
            if (sec) { boolean any = d.convoys.removeIf(c -> c.arrived && !c.present); if (any) d.setDirty(); }
        }
    }

    /** keep a convoy's trucks as entities while a player is within ~150 blocks, drop them when nobody is near */
    private static void presence(ServerLevel ow, TrafficData.Convoy c) {
        Vec3 lead = c.leadPos();
        double near = 1e18;
        for (ServerPlayer p : ow.players()) near = Math.min(near, p.distanceToSqr(lead.x, lead.y, lead.z));
        boolean want = near < 150 * 150 && !c.arrived;
        if (near > 190 * 190 || c.arrived) {
            for (int i = 0; i < c.ent.length; i++) { Entity e = c.ent[i] == null ? null : ow.getEntity(c.ent[i]); if (e != null) e.discard(); c.ent[i] = null; }
            c.present = false;
            return;
        }
        if (!want && !c.present) return;
        boolean any = false;
        for (int i = 0; i < c.kind.length; i++) {
            if (!c.alive(i)) continue;
            Entity e = c.ent[i] == null ? null : ow.getEntity(c.ent[i]);
            if (e != null && !e.isRemoved()) { any = true; continue; }
            double si = c.s - c.offset(i);
            if (si < 0) continue;
            double[] p = new double[3]; c.route.pos(si, p);
            if (!ow.isPositionEntityTicking(BlockPos.containing(p[0], p[1], p[2]))) continue;
            int col = Hooks.factionColor.argb(c.nation);
            TrafficVehicle v = TrafficVehicle.spawn(ow, c.kind[i], c.route, si, col, c.nation, c.id, i);
            v.setHp(c.hp[i]);
            c.ent[i] = v.getUUID();
            any = true;
        }
        c.present = any;
    }

    // ------------------------------------------------------------------ civilian traffic
    private static void spawnTick(ServerLevel ow) {
        RoadNet net = RoadNet.get(ow);
        if (net.roads.isEmpty()) return;
        boolean night = Hooks.townNight.test(ow);
        int cap = night ? 3 : 7;
        int total = 0;
        for (TrafficVehicle v : TrafficVehicle.ALL) if (!v.isConvoy()) total++;
        if (total >= MAX_TOTAL) return;
        Random rnd = new Random();
        for (ServerPlayer p : ow.players()) {
            if (p.isSpectator()) continue;
            int n = 0;
            for (TrafficVehicle v : TrafficVehicle.ALL) if (!v.isConvoy() && v.distanceToSqr(p) < 170 * 170) n++;
            if (n >= cap) continue;
            for (int attempt = 0; attempt < 5; attempt++) {
                double ang = rnd.nextDouble() * Math.PI * 2, dist = 66 + rnd.nextDouble() * 90;
                double px = p.getX() + Math.cos(ang) * dist, pz = p.getZ() + Math.sin(ang) * dist;
                RoadNet.Hit h = net.nearest(px, pz, 30, -1, true, true);
                if (h == null) continue;
                RoadNet.Road r = net.roads.get(h.road());
                if (r.kind == RoadNet.TEST || r.isDriveway()) continue;
                double[] pt = new double[3]; r.at(h.d(), pt);
                double dd = Math.hypot(pt[0] - p.getX(), pt[2] - p.getZ());
                if (dd < 64 || dd > 168) continue;
                if (dd < 100) { // not right in front of the player's face
                    Vec3 look = p.getLookAngle();
                    double dot = ((pt[0] - p.getX()) * look.x + (pt[2] - p.getZ()) * look.z) / dd;
                    if (dot > 0.45) continue;
                }
                int dir = rnd.nextBoolean() ? 1 : -1;
                Route rt = net.wander(r, h.d(), dir, 450, rnd);
                if (rt.n < 2 || rt.len < 40) continue;
                double lane = TrafficVehicle.laneForWidth(r.width);
                double[] sp = new double[3]; rt.pos(0, sp);
                float ry = rt.yaw(0);
                double rx = -Math.cos(ry * Mth.DEG_TO_RAD), rz = -Math.sin(ry * Mth.DEG_TO_RAD);
                double sx = sp[0] + rx * lane, sy = sp[1], sz = sp[2] + rz * lane;
                BlockPos bp = BlockPos.containing(sx, sy, sz);
                if (!ow.isPositionEntityTicking(bp)) continue;
                if (ow.getNearestPlayer(sx, sy, sz, 56, false) != null) continue;
                BlockState below = ow.getBlockState(BlockPos.containing(sx, sy - 0.6, sz));
                if (below.isAir() || below.getFluidState().isSource()) continue;
                if (!isSpawnClear(ow, rt, lane, sx, sy, sz, 24.0)) continue;
                int kind = Kinds.pick(rnd, r.kind != RoadNet.STREET);
                int col = kind == Kinds.BUS ? BUS_COLORS[rnd.nextInt(BUS_COLORS.length)] : kind == Kinds.SEMI || kind == Kinds.BOX ? COLORS[2 + rnd.nextInt(4)] : COLORS[rnd.nextInt(COLORS.length)];
                TrafficVehicle.spawn(ow, kind, rt, 0, col, "", 0, 0);
                break;
            }
        }
    }

    private static boolean isSpawnClear(ServerLevel ow, Route rt, double lane, double sx, double sy, double sz, double minTrafficDist) {
        double minSq = minTrafficDist * minTrafficDist;
        for (TrafficVehicle v : TrafficVehicle.ALL) {
            if (v.distanceToSqr(sx, sy, sz) < minSq) return false;
        }
        AABB vbBox = new AABB(sx - 6.0, sy - 2.0, sz - 6.0, sx + 6.0, sy + 4.0, sz + 6.0);
        if (!ow.getEntitiesOfClass(VehicleBase.class, vbBox, v -> !v.isRemoved()).isEmpty()) return false;
        // Solid full-block clearance at spawn point and 3m ahead along the route
        double[] pp = new double[3];
        for (double sd : new double[]{0.0, Math.min(3.0, rt.len)}) {
            rt.pos(sd, pp);
            float py = rt.yaw(sd);
            double prx = -Math.cos(py * Mth.DEG_TO_RAD), prz = -Math.sin(py * Mth.DEG_TO_RAD);
            double cx = pp[0] + prx * lane, cz = pp[2] + prz * lane;
            if (TrafficVehicle.hasFullBlockObstacle(ow, cx, pp[1] + 0.9, pp[1] + 1.8, cz, 0.6)) return false;
        }
        return true;
    }

    /** dev: spawn n vehicles on the road nearest to the player, spread along it, 20..120 blocks away */
    static int spawnNear(ServerLevel ow, ServerPlayer p, int n, int forceKind) {
        RoadNet net = RoadNet.get(ow);
        Random rnd = new Random();
        int made = 0;
        for (int i = 0; i < n * 6 && made < n; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2, dist = 18 + rnd.nextDouble() * 110;
            RoadNet.Hit h = net.nearest(p.getX() + Math.cos(ang) * dist, p.getZ() + Math.sin(ang) * dist, 20, -1, true, true);
            if (h == null) h = net.nearest(p.getX(), p.getZ(), 300, -1, true, true);
            if (h == null) return made;
            RoadNet.Road r = net.roads.get(h.road());
            if (r.kind == RoadNet.TEST || r.isDriveway()) continue;
            double d = h.d() + (rnd.nextDouble() - 0.5) * 60; d = Mth.clamp(d, 2, r.len - 2);
            double[] pt = new double[3]; r.at(d, pt);
            if (Math.hypot(pt[0] - p.getX(), pt[2] - p.getZ()) < 12) continue;
            Route rt = net.wander(r, d, rnd.nextBoolean() ? 1 : -1, 450, rnd);
            if (rt.n < 2) continue;
            double lane = TrafficVehicle.laneForWidth(r.width);
            double[] sp = new double[3]; rt.pos(0, sp);
            float ry = rt.yaw(0);
            double rx = -Math.cos(ry * Mth.DEG_TO_RAD), rz = -Math.sin(ry * Mth.DEG_TO_RAD);
            double sx = sp[0] + rx * lane, sy = sp[1], sz = sp[2] + rz * lane;
            if (!isSpawnClear(ow, rt, lane, sx, sy, sz, 16.0)) continue;
            int kind = forceKind >= 0 ? forceKind : Kinds.pick(rnd, r.kind != RoadNet.STREET);
            int col = kind == Kinds.BUS ? BUS_COLORS[rnd.nextInt(BUS_COLORS.length)] : COLORS[rnd.nextInt(COLORS.length)];
            TrafficVehicle.spawn(ow, kind, rt, 0, col, "", 0, 0);
            made++;
        }
        return made;
    }

    // ------------------------------------------------------------------ dev test road (flat worlds)
    private static final class Job { int x1, z1, x2, z2, y; final List<int[]> tiles = new ArrayList<>(); int idx; }
    private static final List<Job> JOBS = new ArrayList<>();

    /** a 3-wide concrete road: 160 m straight east, a 30 m radius bend to the south, 100 m south, and a town street branching north at 80 m. Flat ground assumed. */
    static String buildTestRoad(ServerLevel ow, BlockPos at) {
        int gy = at.getY() - 1;
        double x0 = at.getX() + 12, z0 = at.getZ();
        List<double[]> main = new ArrayList<>(), street = new ArrayList<>();
        for (int i = 0; i <= 160; i += 4) main.add(new double[]{x0 + i, gy + 1, z0, 0});
        double R = 30;
        for (int a = 6; a <= 90; a += 6) main.add(new double[]{x0 + 160 + R * Math.sin(Math.toRadians(a)), gy + 1, z0 + R * (1 - Math.cos(Math.toRadians(a))), 0});
        for (int i = 4; i <= 100; i += 4) main.add(new double[]{x0 + 160 + R, gy + 1, z0 + R + i, 0});
        for (int i = 90; i >= 0; i -= 6) street.add(new double[]{x0 + 80, gy + 1, z0 - i, 0});
        Job j = new Job(); j.y = gy;
        HashSet<Long> seen = new HashSet<>();
        for (List<double[]> line : List.of(main, street)) {
            for (int i = 0; i + 1 < line.size(); i++) {
                double[] a = line.get(i), b = line.get(i + 1);
                double len = Math.hypot(b[0] - a[0], b[2] - a[2]); int k = (int) Math.ceil(len * 2);
                double nx = -(b[2] - a[2]) / len, nz = (b[0] - a[0]) / len;
                for (int q = 0; q <= k; q++) {
                    double t = q / (double) k, cx = a[0] + (b[0] - a[0]) * t, cz = a[2] + (b[2] - a[2]) * t;
                    for (int w = -1; w <= 1; w++) {
                        int bx = Mth.floor(cx + nx * w), bz = Mth.floor(cz + nz * w);
                        if (seen.add(((long) bx << 32) ^ (bz & 0xffffffffL))) j.tiles.add(new int[]{bx, bz, w == 0 ? 1 : 0});
                    }
                }
            }
        }
        int mnx = Integer.MAX_VALUE, mnz = Integer.MAX_VALUE, mxx = Integer.MIN_VALUE, mxz = Integer.MIN_VALUE;
        for (int[] t : j.tiles) { mnx = Math.min(mnx, t[0]); mxx = Math.max(mxx, t[0]); mnz = Math.min(mnz, t[1]); mxz = Math.max(mxz, t[1]); }
        j.x1 = mnx - 2; j.x2 = mxx + 2; j.z1 = mnz - 2; j.z2 = mxz + 2;
        JOBS.add(j);
        RoadNet net = RoadNet.get(ow);
        net.add(RoadNet.HIGHWAY, "ostrand", "test highway", 3f, main);
        net.add(RoadNet.STREET, "ostrand", "test street", 3f, street);
        return "test road: " + j.tiles.size() + " tiles, x " + j.x1 + ".." + j.x2 + " z " + j.z1 + ".." + j.z2 + ", surface y " + (gy + 1);
    }
    private static void runJobs(ServerLevel ow) {
        Job j = JOBS.get(0);
        if (!ChunkGate.ready(ow, j.x1, j.z1, j.x2, j.z2)) return;
        BlockState road = Blocks.GRAY_CONCRETE.defaultBlockState(), stripe = Blocks.WHITE_CONCRETE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 60 && j.idx < j.tiles.size(); n++, j.idx++) {
            int[] t = j.tiles.get(j.idx);
            boolean dash = t[2] == 1 && ((t[0] + t[1]) / 3) % 2 == 0;
            for (int dy = 1; dy <= 5; dy++) { m.set(t[0], j.y + dy, t[1]); if (!ow.getBlockState(m).isAir()) ow.setBlock(m, air, 2); }
            m.set(t[0], j.y, t[1]);
            ow.setBlock(m, dash ? stripe : road, 2);
        }
        if (j.idx >= j.tiles.size()) JOBS.remove(0);
    }
    static boolean building() { return !JOBS.isEmpty(); }
}
