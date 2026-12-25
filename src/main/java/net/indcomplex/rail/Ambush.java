/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/** Escort contracts (accept at a freight desk), the roadblock ambush, and the guards a train carries. */
final class Ambush {
    private Ambush() {}
    static final Map<Integer, List<UUID>> GUARDS = new HashMap<>();
    static List<UUID> guardsOf(int train) { return GUARDS.computeIfAbsent(train, k -> new ArrayList<>()); }

    static final class Amb { int train, contract; double s; boolean placed, done; int stopTicks, age; List<UUID> bandits = new ArrayList<>(); List<BlockPos> blocks = new ArrayList<>(); long fleeAt; }
    static final Map<Integer, Amb> AMB = new HashMap<>();     // by train id

    // ------------------------------------------------------------------ guards
    static void provokeGuards(ServerLevel lv, RailNet n, RailNet.TrainRec r, TrainEntity e, ServerPlayer sp) {
        if (r.guardsOut || e.pose.length == 0) return;
        r.guardsOut = true;
        int ci = Math.min(1, e.pose.length - 1);
        TrainPose.Car c = e.pose[ci];
        double yaw = Math.toRadians(c.yaw), sx = Math.cos(yaw), sz = Math.sin(yaw);
        for (int i = 0; i < r.guards; i++) {
            double lat = (i % 2 == 0 ? 1 : -1) * (3.6 + i), al = -4 + i * 5;
            int x = (int) Math.floor(c.x + sx * lat - Math.sin(yaw) * al), z = (int) Math.floor(c.z + sz * lat + Math.cos(yaw) * al);
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Entity g = net.indcomplex.security.LooseGuards.spawn(lv, new BlockPos(x, y, z), "train");
            if (g != null) guardsOf(r.id).add(g.getUUID());
        }
    }

    // ------------------------------------------------------------------ contracts
    static void departed(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r) {
        for (RailNet.Contract c : n.contracts.values()) {
            if (c.state != 0 || c.train != r.id) continue;
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.player);
            double[] o = new double[5]; line.track.at(r.sc, o);
            if (p == null || p.distanceToSqr(o[0], o[1], o[2]) > 140 * 140) { c.state = 2; if (p != null) p.sendSystemMessage(Component.literal("The freight left without you. Escort contract cancelled.")); continue; }
            RailNet.Station from = n.stations.get(c.fromStation), to = n.stations.get(c.toStation);
            double a = r.sc, b = to.s;
            c.ambushS = a + (b - a) * (0.35 + lv.random.nextDouble() * 0.30);
            c.ambushDone = false; c.state = 1;
            p.sendSystemMessage(Component.literal("Escort started: " + r.name + " -> " + to.name + ". Stay with the train. Expect trouble."));
        }
    }

    static void arrived(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station here) {
        for (RailNet.Contract c : n.contracts.values()) {
            if (c.state != 1 || c.train != r.id) continue;
            if (c.toStation != here.id) continue;
            c.state = 2;
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.player);
            int boxes = 0, intact = 0;
            for (int i = 0; i < r.cars.length; i++) if (Cars.cargo(r.cars[i])) { boxes++; if ((r.looted >> i & 1) == 0) intact++; }
            double frac = boxes == 0 ? 1 : intact / (double) boxes;
            double[] o = new double[5]; line.track.at(r.sc, o);
            if (p == null || p.distanceToSqr(o[0], o[1], o[2]) > 160 * 160) { if (p != null) p.sendSystemMessage(Component.literal("You were not with the freight at " + here.name + ". Escort failed, no pay.")); continue; }
            long pay = Math.round(c.pay * (0.2 + 0.8 * frac));
            Hooks.deposit.deposit(p, pay, "Rail escort");
            p.sendSystemMessage(Component.literal("Freight delivered to " + here.name + ": " + intact + "/" + boxes + " cars intact. Paid $" + pay + "."));
            Hooks.postNews.post(lv, "rail", Component.literal(r.name + " arrives at " + here.name + (frac < 1 ? " minus " + (boxes - intact) + " looted car(s)" : " with a full load")), new BlockPos(here.x, here.y, here.z));
        }
        // a run that ends clears any leftover ambush
        Amb a = AMB.remove(r.id);
        if (a != null) cleanup(lv, a);
        n.setDirty();
    }

    // ------------------------------------------------------------------ the ambush itself
    /** forced from a dev command or by a contract trigger: roadblock + bandits ahead of the train */
    static void force(ServerLevel lv, RailNet n, RailNet.TrainRec r, RailNet.Contract c) {
        RailNet.Line line = n.lines.get(r.line);
        if (line == null || AMB.containsKey(r.id)) return;
        Amb a = new Amb(); a.train = r.id; a.contract = c == null ? -1 : c.id;
        double len = TrainPose.totalLength(r.cars);
        double sl = r.sc + r.dir * len / 2;
        a.s = sl + r.dir * Math.max(95, r.v * r.v / 5.0 + 60);
        a.s = Math.max(5, Math.min(line.track.n - 6, a.s));
        AMB.put(r.id, a);
    }

    static void tick(ServerLevel lv, RailNet n, long gt) {
        // trigger from contracts
        for (RailNet.Contract c : n.contracts.values()) {
            if (c.state != 1 || c.ambushDone) continue;
            RailNet.TrainRec r = n.trains.get(c.train);
            if (r == null || r.state != RailNet.RUN) continue;
            double len = TrainPose.totalLength(r.cars), sl = r.sc + r.dir * len / 2;
            double trigger = Math.max(120, r.v * r.v / 5.0 + 70);
            if ((c.ambushS - sl) * r.dir <= trigger + 40) { c.ambushDone = true; force(lv, n, r, c); }
        }
        if (AMB.isEmpty()) return;
        for (Iterator<Amb> it = AMB.values().iterator(); it.hasNext(); ) {
            Amb a = it.next();
            RailNet.TrainRec r = n.trains.get(a.train);
            RailNet.Line line = r == null ? null : n.lines.get(r.line);
            if (r == null || line == null) { cleanup(lv, a); it.remove(); continue; }
            a.age++;
            Track tr = line.track;
            double[] o = new double[5]; tr.at(a.s, o);
            if (!a.placed) {
                int x = (int) o[0], z = (int) o[2];
                if (!ChunkGate.ready(lv, x - 40, z - 40, x + 40, z + 40)) { if (a.age > 600) { it.remove(); } continue; }
                place(lv, tr, a, o, r);
                a.placed = true;
                continue;
            }
            // bandits: alive count, looting a stationary train, flee after the job
            int alive = 0; double[] lead = new double[5];
            List<Entity> bs = new ArrayList<>();
            for (UUID u : a.bandits) { Entity e = lv.getEntity(u); if (e != null && e.isAlive()) { alive++; bs.add(e); if (e instanceof RailBandit rb) rb.goalPos = trainTarget(tr, r); } }
            if (alive == 0 && !a.done) {
                a.done = true; removeBarricade(lv, a);
                notifyEscort(lv, n, a, "The road is clear. The train is moving again.");
                it.remove(); continue;
            }
            if (!a.done && r.v < 0.3) {
                boolean near = false;
                for (Entity e : bs) { TrainPose.Car[] pose = TrainPose.compute(tr, r.sc, r.cars); for (TrainPose.Car c : pose) if (e.distanceToSqr(c.x, c.y, c.z) < 40 * 40) { near = true; break; } if (near) break; }
                if (near) a.stopTicks++;
                if (a.stopTicks == 1) notifyEscort(lv, n, a, "Bandits! Kill them before they loot the cars!");
                if (a.stopTicks >= 900) {
                    int taken = 0;
                    for (int i = 0; i < r.cars.length; i++) if (Cars.cargo(r.cars[i]) && (r.looted >> i & 1) == 0) { r.looted |= 1 << i; taken++; }
                    a.done = true; a.fleeAt = lv.getGameTime() + 400;
                    removeBarricade(lv, a);
                    notifyEscort(lv, n, a, "The bandits looted " + taken + " car(s) and are running!");
                    Hooks.postNews.post(lv, "heist", Component.literal(r.name + " held up by bandits: " + taken + " cars looted"), BlockPos.containing(o[0], o[1], o[2]));
                    n.setDirty();
                }
            }
            if (a.done && a.fleeAt > 0 && lv.getGameTime() > a.fleeAt) { for (Entity e : bs) e.discard(); it.remove(); }
        }
    }

    static net.minecraft.world.phys.Vec3 trainTarget(Track tr, RailNet.TrainRec r) {
        double[] p = new double[5]; tr.at(r.sc + r.dir * 40, p);
        return new net.minecraft.world.phys.Vec3(p[0] + 3.5, p[1], p[2]);
    }

    static void place(ServerLevel lv, Track tr, Amb a, double[] o, RailNet.TrainRec r) {
        double yaw = Math.toRadians(o[3]), nx = Math.cos(yaw), nz = Math.sin(yaw);
        int y0 = (int) Math.floor(o[1]);
        BlockState log = Blocks.OAK_LOG.defaultBlockState(), hay = Blocks.HAY_BLOCK.defaultBlockState();
        for (int k = -3; k <= 3; k++) {
            int X = (int) Math.floor(o[0] + nx * k * 0.9), Z = (int) Math.floor(o[2] + nz * k * 0.9);
            for (int h = 1; h <= 3; h++) {
                BlockPos p = new BlockPos(X, y0 + h, Z);
                if (lv.getBlockState(p).isAir()) { lv.setBlock(p, h == 3 && k % 2 == 0 ? hay : log, 3); a.blocks.add(p); }
            }
        }
        for (int i = 0; i < 5; i++) {
            double lat = (i % 2 == 0 ? 1 : -1) * (5 + i * 1.5), al = (i < 3 ? 6 : -4) * (r.dir);
            double fx = -Math.sin(yaw), fz = Math.cos(yaw);
            int X = (int) Math.floor(o[0] + nx * lat + fx * al), Z = (int) Math.floor(o[2] + nz * lat + fz * al);
            int Y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z);
            RailBandit b = Rail.BANDIT.get().create(lv);
            if (b == null) continue;
            b.moveTo(X + 0.5, Y, Z + 0.5, lv.random.nextFloat() * 360, 0);
            b.trainId = r.id;
            b.finalizeSpawn(lv, lv.getCurrentDifficultyAt(b.blockPosition()), MobSpawnType.MOB_SUMMONED, null);
            if (i == 0) { b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(44); b.setHealth(44); b.setCustomName(Component.literal("Bandit leader")); }
            lv.addFreshEntity(b);
            a.bandits.add(b.getUUID());
        }
        Hooks.postNews.post(lv, "crime", Component.literal("Highwaymen block the line near " + (int) o[0] + ", " + (int) o[2]), BlockPos.containing(o[0], o[1], o[2]));
    }

    static void removeBarricade(ServerLevel lv, Amb a) {
        for (BlockPos p : a.blocks) { var s = lv.getBlockState(p); if (s.is(Blocks.OAK_LOG) || s.is(Blocks.HAY_BLOCK)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3); }
        a.blocks.clear();
    }
    static void cleanup(ServerLevel lv, Amb a) { removeBarricade(lv, a); for (UUID u : a.bandits) { Entity e = lv.getEntity(u); if (e != null) e.discard(); } }

    static void notifyEscort(ServerLevel lv, RailNet n, Amb a, String msg) {
        RailNet.Contract c = n.contracts.get(a.contract);
        if (c != null) { ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.player); if (p != null) p.sendSystemMessage(Component.literal(msg)); return; }
        RailNet.TrainRec r = n.trains.get(a.train);
        for (ServerPlayer p : lv.players()) p.displayClientMessage(Component.literal(msg), true);
    }
}
