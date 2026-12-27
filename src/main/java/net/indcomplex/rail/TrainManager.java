/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.rail;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Runs every train: kinematics (always, even with nobody near), the entity shell near players, robbery, signals and contracts. */
public final class TrainManager {
    private TrainManager() {}
    public static final String[] CONSIST = {"LOCO", "COACH", "BOX", "BOX", "TANK", "FLAT", "BOX", "LOCOR"};
    static final double DT = 0.05, ACC = 0.5, SERVICE = 0.8, EMERG = 2.6;
    static final int NEAR = 230;
    static final double HOLD = 1e7;
    static final Map<Integer, Integer> lastSignalPhase = new HashMap<>();
    public static final Map<UUID, int[]> forcing = new HashMap<>();   // player -> {train, car, ticks, needed}
    static RailNet cachedNet;

    static RailNet net(ServerLevel lv) { if (cachedNet == null || lv.getServer().overworld() != cached) { cached = lv.getServer().overworld(); cachedNet = RailNet.get(cached); } return cachedNet; }
    static ServerLevel cached;

    static void createTrain(ServerLevel lv, RailNet n, RailNet.Line line) {
        RailNet.TrainRec r = new RailNet.TrainRec();
        r.id = n.newId(); r.line = line.id; r.cars = CONSIST.clone(); r.kind = "mixed";
        RailNet.Station a = n.stations.get(line.stA);
        r.sc = a.s; r.dir = 1; r.state = RailNet.DWELL; r.timer = HOLD; r.name = line.name + " Freight";
        n.trains.put(r.id, r); n.setDirty();
    }

    // ------------------------------------------------------------------ tick
    public static void tick(MinecraftServer srv) {
        ServerLevel lv = srv.overworld();
        RailNet n = net(lv);
        if (n.trains.isEmpty()) return;
        long gt = lv.getGameTime();
        Timetable.tick(lv, n, gt);
        for (RailNet.TrainRec r : new ArrayList<>(n.trains.values())) {
            RailNet.Line line = n.lines.get(r.line);
            if (line == null || line.track == null || !line.built) continue;
            boolean near = nearPlayer(lv, line.track, r, NEAR);
            sim(lv, n, line, r, near, gt);
            if (gt % 20 == (r.id % 20)) manageEntity(lv, line, r, near);
        }
        if (gt % 5 == 0) signals(lv, n, gt);
        tickForcing(lv, n);
        Ambush.tick(lv, n, gt);
    }

    static boolean nearPlayer(ServerLevel lv, Track tr, RailNet.TrainRec r, double dist) {
        double[] o = new double[5]; tr.at(r.sc, o);
        double d2 = dist * dist;
        for (ServerPlayer p : lv.players()) { double dx = p.getX() - o[0], dz = p.getZ() - o[2]; if (dx * dx + dz * dz < d2 + 100 * 100) return true; }
        return false;
    }

    // ------------------------------------------------------------------ kinematics
    static void sim(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, boolean near, long gt) {
        Track tr = line.track;
        RailNet.Station sa = n.stations.get(line.stA), sb = n.stations.get(line.stB);
        double len = TrainPose.totalLength(r.cars);
        net.indcomplex.bigrides.LocoDrive.input(lv, r, gt);
        switch (r.state) {
            case RailNet.DWELL, RailNet.PARKED -> {
                r.v = 0;
                boolean forced = forcing.values().stream().anyMatch(f -> f[0] == r.id);
                if (!forced) r.timer -= DT;
                boolean go = r.state == RailNet.DWELL && (r.timer <= 0 || (!forced && Timetable.mayDepart(lv, n, line, r, sa, sb, gt)));
                if (go && r.timer > 0) go = net.indcomplex.bigrides.LocoDrive.letGo(r, gt);
                if (go) depart(lv, n, line, r, sa, sb);
                return;
            }
            case RailNet.DISABLED -> {
                r.v = Math.max(0, r.v - 1.2 * DT); r.sc += r.dir * r.v * DT;
                r.timer -= DT;
                if (r.timer <= 0 && r.v == 0) { r.locoHealth = 160; r.state = RailNet.RUN; r.brake = false; }
                return;
            }
            case RailNet.HELD -> {
                r.v = Math.max(0, r.v - EMERG * DT); r.sc += r.dir * r.v * DT;
                if (r.v == 0) { r.timer -= DT; if (r.timer <= 0) { r.state = RailNet.RUN; r.brake = false; } }
                return;
            }
            default -> {}
        }
        // RUN
        double vmax = Cars.loco(r.cars[0]) ? 24 : 18; vmax = Math.min(vmax, line.vmax);
        double stopS = r.dir > 0 ? sb.s : sa.s;
        double dRem = (stopS - r.sc) * r.dir;
        double vt = Math.min(vmax, Math.sqrt(Math.max(0, 2 * 0.7 * (dRem - 0.3))));
        double sl = r.sc + r.dir * len / 2;
        float[] lim = tr.limits((float) vmax);
        int li = (int) Math.max(0, Math.min(tr.n - 1, Math.round(sl)));
        vt = Math.min(vt, lim[li]);
        double dec = SERVICE;
        if (near && gt % 4 == (r.id % 4)) r.ambushed = obstacleAhead(lv, tr, r, sl);   // reuse flag as "obstacle seen"
        if (near && r.ambushed) { vt = 0; dec = EMERG; }
        if (r.brake) { vt = 0; dec = EMERG; }
        double[] hand = net.indcomplex.bigrides.LocoDrive.control(r, vt, dec, vmax, dRem, gt);
        vt = hand[0]; dec = hand[1];
        if (r.v < vt) r.v = Math.min(vt, r.v + ACC * DT);
        else r.v = Math.max(vt, r.v - dec * DT);
        r.sc += r.dir * r.v * DT;
        if (dRem < 0.5 && r.v < 0.4) arrive(lv, n, line, r, stopS, sa, sb);
        else if (dRem < -2) { r.sc = stopS; r.v = 0; arrive(lv, n, line, r, stopS, sa, sb); }
    }

    static boolean obstacleAhead(ServerLevel lv, Track tr, RailNet.TrainRec r, double sl) {
        double look = Math.min(170, r.v * r.v / 5.0 + 55);
        double[] o = new double[5];
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (double d = 8; d <= look; d += 6) {
            double s = sl + r.dir * d;
            if (s < 1 || s > tr.n - 2) break;
            tr.at(s, o);
            int x = (int) Math.floor(o[0]), z = (int) Math.floor(o[2]);
            if (!net.indcomplex.core.ChunkGate.has(lv, mp.set(x, 64, z))) return false;
            for (int dy = 1; dy <= 3; dy++) {
                mp.set(x, (int) Math.floor(o[1]) + dy, z);
                var st = lv.getBlockState(mp);
                if (!st.isAir() && !st.getCollisionShape(lv, mp).isEmpty()) return true;
            }
        }
        // people / animals on the rails ahead
        double[] p = new double[5]; tr.at(sl + r.dir * Math.min(look, 60), p);
        if (!lv.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(p[0] - 2, p[1], p[2] - 2, p[0] + 2, p[1] + 3, p[2] + 2), e -> !(e.getVehicle() instanceof TrainEntity) && e.isAlive()).isEmpty()) return true;
        return false;
    }

    static void arrive(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, double stopS, RailNet.Station sa, RailNet.Station sb) {
        r.v = 0; r.sc = stopS; r.state = RailNet.DWELL; r.timer = HOLD; r.brake = false; r.ambushed = false;
        net.indcomplex.bigrides.LocoDrive.arrived(lv, r, Math.abs(sb.s - sa.s));
        RailNet.Station here = r.dir > 0 ? sb : sa;
        Timetable.arrived(lv, n, line, r, here, lv.getGameTime());
        sound(lv, line.track, r, Rail.BRAKE.get(), 1.6f, 1f);
        Ambush.arrived(lv, n, line, r, here);
        despawnGuards(lv, r);
    }

    static void depart(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station sa, RailNet.Station sb) {
        r.dir = r.sc < (sa.s + sb.s) / 2 ? 1 : -1;
        if (r.svcK < 0 || r.timer <= 0) { r.freightSvc = false; Timetable.ensure(n, line); var nx = Timetable.next(line, r.dir > 0, Timetable.clock(lv)); r.svcK = nx.k(); r.freightSvc = Timetable.isFreight(line, nx.k()); r.lateMin = 0; }
        r.state = RailNet.RUN; r.departures++;
        Boarding.punch(lv, r);
        net.indcomplex.bigrides.LocoDrive.departed(r);
        Timetable.departed(lv, n, line, r, r.dir > 0 ? sa : sb, r.dir > 0 ? sb : sa);
        if (r.departures > 1 || true) r.looted = 0;   // restocked at the terminal
        despawnGuards(lv, r);
        sound(lv, line.track, r, Rail.HORN.get(), 4f, 1f);
        Ambush.departed(lv, n, line, r);
        n.setDirty();
    }

    static void sound(ServerLevel lv, Track tr, RailNet.TrainRec r, SoundEvent ev, float vol, float pitch) {
        double[] o = new double[5]; tr.at(r.sc + r.dir * TrainPose.totalLength(r.cars) / 2, o);
        lv.playSound(null, o[0], o[1] + 3, o[2], ev, SoundSource.NEUTRAL, vol * 3f, pitch);
    }

    /** self check: one tick of a train that is not part of the world's railway */
    public static void checkSim(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, long gt) { sim(lv, n, line, r, false, gt); }

    // ------------------------------------------------------------------ entity shell
    static void manageEntity(ServerLevel lv, RailNet.Line line, RailNet.TrainRec r, boolean near) {
        Entity e = r.entity == null ? null : lv.getEntity(r.entity);
        boolean need = nearPlayer(lv, line.track, r, 200);
        if (e != null && !(e instanceof TrainEntity)) e = null;
        if (e != null && !e.isRemoved()) {
            if (!nearPlayer(lv, line.track, r, 330) && e.getPassengers().isEmpty()) e.discard();
            return;
        }
        if (!need) return;
        double[] o = new double[5]; line.track.at(r.sc, o);
        if (!net.indcomplex.core.ChunkGate.has(lv, BlockPos.containing(o[0], o[1], o[2]))) return;
        TrainEntity t = Rail.TRAIN.get().create(lv);
        if (t == null) return;
        t.moveTo(o[0], o[1], o[2], 0, 0);
        t.getEntityData().set(TrainEntity.TRAIN, r.id);
        t.getEntityData().set(TrainEntity.LINE, r.line);
        t.getEntityData().set(TrainEntity.CARS, String.join(",", r.cars));
        t.track = line.track;
        lv.addFreshEntity(t);
        r.entity = t.getUUID();
    }

    static void syncEntity(TrainEntity e) {
        ServerLevel lv = (ServerLevel) e.level();
        RailNet n = net(lv);
        RailNet.TrainRec r = n.trains.get(e.getEntityData().get(TrainEntity.TRAIN));
        if (r == null) { e.discard(); return; }
        RailNet.Line line = n.lines.get(r.line);
        if (line == null) { e.discard(); return; }
        e.track = line.track;
        var d = e.getEntityData();
        d.set(TrainEntity.S, (float) r.sc); d.set(TrainEntity.V, (float) r.v); d.set(TrainEntity.DIR, r.dir);
        d.set(TrainEntity.LOOTED, r.looted);
        int f = (r.state == RailNet.DISABLED ? 1 : 0) | (Hooks.townNight.test(lv) ? 2 : 0) | (r.brake || r.ambushed ? 4 : 0) | (r.state == RailNet.HELD ? 8 : 0);
        if (net.indcomplex.bigrides.LocoDrive.owned(lv, r.line)) f |= 16;
        var loco = net.indcomplex.bigrides.LocoData.get(lv).owner(r.line);
        d.set(TrainEntity.PAINT, loco == null ? -1 : loco.paint());
        d.set(TrainEntity.TITLE, loco == null ? "" : loco.title());
        d.set(TrainEntity.DRIVER, net.indcomplex.bigrides.LocoDrive.driverId(e, r));
        d.set(TrainEntity.FLAGS, f);
    }

    static void entityTick(TrainEntity e) {
        ServerLevel lv = (ServerLevel) e.level();
        RailNet n = net(lv);
        RailNet.TrainRec r = n.trains.get(e.getEntityData().get(TrainEntity.TRAIN));
        if (r == null || e.pose.length == 0) return;
        long gt = lv.getGameTime();
        // run over things on the rails
        if (r.v > 2.5 && gt % 2 == 0) {
            for (int i = 0; i < e.activeParts; i += 1) {
                TrainPart p = e.parts[i];
                for (LivingEntity le : lv.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.2), x -> !(x.getVehicle() instanceof TrainEntity) && x.isAlive())) {
                    double dmg = 4 + r.v * 0.9;
                    le.hurt(lv.damageSources().flyIntoWall(), (float) dmg);
                    Vec3 push = le.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(0.8 + r.v * 0.05);
                    le.setDeltaMovement(push.x, 0.4, push.z); le.hurtMarked = true;
                }
            }
        }
        // smoke when the loco is dead; exhaust otherwise
        if (r.state == RailNet.DISABLED && gt % 3 == 0) {
            TrainPose.Car c = e.pose[0];
            lv.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 4.4, c.z, 2, 0.4, 0.3, 0.4, 0.02);
        } else if (r.v > 0.5 && gt % 6 == 0) {
            for (int k = 0; k < e.pose.length; k++) if (Cars.loco(e.pose[k].type)) {
                TrainPose.Car c = e.pose[k]; double sgn = e.cars[k].equals("LOCOR") ? -1 : 1;
                double yaw = Math.toRadians(c.yaw);
                lv.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x - Math.sin(yaw) * -sgn * 0, c.y + 4.3, c.z, 0, 0, 0.12, 0, 1);
            }
        }
        // wheel clack from the leading bogie
        if (r.v > 3 && gt % Math.max(4, (int) (22 - r.v * 0.6)) == 0) {
            TrainPose.Car c = e.pose[r.dir > 0 ? 0 : e.pose.length - 1];
            lv.playSound(null, c.bF[0], c.bF[1], c.bF[2], Rail.CLACK.get(), SoundSource.NEUTRAL, 0.7f, 0.9f + (float) (r.v / 80));
        }
        // passengers get off on the platform, next to their coach, a few seconds after the train has stopped (not those who just got on here)
        if (r.state == RailNet.DWELL && !e.getPassengers().isEmpty() && r.arrTick > 0 && gt - r.arrTick > 50) {
            RailNet.Line line = n.lines.get(r.line);
            RailNet.Station st = n.stations.get(r.dir > 0 ? line.stB : line.stA);
            if (st != null) {
                TrainPose.Car c = e.pose[Math.min(e.seatCar(), e.pose.length - 1)];
                double lx = -st.uz * st.side, lz = st.ux * st.side, fy = Math.toRadians(c.yaw), fx = -Math.sin(fy), fz = Math.cos(fy);
                int i = 0;
                for (Entity p : new ArrayList<>(e.getPassengers())) {
                    if (p.getPersistentData().getInt(Boarding.FROM) == st.id) continue;
                    if (net.indcomplex.bigrides.LocoDrive.driving(e, p)) continue;
                    p.stopRiding();
                    double al = (i++ - 0.5) * 1.6;
                    p.teleportTo(c.x + lx * 5.6 + fx * al, st.y + 0.05, c.z + lz * 5.6 + fz * al);
                    if (p instanceof ServerPlayer sp) { Boarding.clear(sp); sp.displayClientMessage(Component.literal("Arrived at " + st.name + ", platform 1"), true); }
                }
            }
        }
    }

    static void despawnGuards(ServerLevel lv, RailNet.TrainRec r) {
        Ambush.guardsOf(r.id).forEach(u -> { Entity g = lv.getEntity(u); if (g != null && g.isAlive()) g.discard(); });
        Ambush.guardsOf(r.id).clear(); r.guardsOut = false;
    }

    // ------------------------------------------------------------------ interaction
    static InteractionResult interactPart(TrainEntity e, TrainPart part, Player p, InteractionHand h) {
        if (!(p instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        ServerLevel lv = sp.serverLevel();
        RailNet n = net(lv);
        RailNet.TrainRec r = n.trains.get(e.getEntityData().get(TrainEntity.TRAIN));
        if (r == null) return InteractionResult.PASS;
        int car = part.car;
        String type = car < r.cars.length ? r.cars[car] : "";
        InteractionResult own = net.indcomplex.bigrides.LocoDrive.interact(e, r, type, sp, h);
        if (own != null) return own;
        ItemStack held = sp.getItemInHand(h);
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
        if (held.getItem() == Rail.TICKET.get()) {
            if (r.v > 1) { sp.displayClientMessage(Component.literal("Wait for the train to stop."), true); return InteractionResult.CONSUME; }
            var cd = held.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            int ln = cd == null ? -1 : cd.copyTag().getInt("line");
            if (ln != r.line) { sp.displayClientMessage(Component.literal("That ticket is for a different line."), true); return InteractionResult.CONSUME; }
            if (sp.getVehicle() == e) return InteractionResult.CONSUME;
            if (e.getPassengers().size() >= 8) { sp.displayClientMessage(Component.literal("Train is full."), true); return InteractionResult.CONSUME; }
            Boarding.board(sp, e, n, n.lines.get(r.line), r, held);
            return InteractionResult.CONSUME;
        }
        if (type.equals("BOX") && !r.freightSvc && (id.equals("thermal_drill") || id.equals("bolt_cutters"))) { sp.displayClientMessage(Component.literal("This boxcar is empty: only the freight trips carry cargo (see the departure board)."), true); return InteractionResult.CONSUME; }
        if (type.equals("BOX") && (id.equals("thermal_drill") || id.equals("bolt_cutters"))) {
            if ((r.looted >> car & 1) != 0) { sp.displayClientMessage(Component.literal("This car has been emptied."), true); return InteractionResult.CONSUME; }
            if (r.v > 0.6) { sp.displayClientMessage(Component.literal("The train is moving. Stop it first!"), true); return InteractionResult.CONSUME; }
            if (forcing.containsKey(sp.getUUID())) return InteractionResult.CONSUME;
            forcing.put(sp.getUUID(), new int[]{r.id, car, 0, id.equals("thermal_drill") ? 70 : 110});
            Ambush.provokeGuards(lv, n, r, e, sp);
            sp.displayClientMessage(Component.literal("Forcing the boxcar door... stay close. Guards are coming!"), true);
            return InteractionResult.CONSUME;
        }
        if (Cars.loco(type) && r.state != RailNet.DISABLED) {
            if (r.v > 0.5) {
                r.brake = true; r.state = RailNet.HELD; r.timer = 90;
                sp.displayClientMessage(Component.literal("Emergency brake pulled."), true);
                sound(lv, e.track, r, Rail.BRAKE.get(), 1.4f, 1f);
            } else sp.displayClientMessage(Component.literal(r.state == RailNet.DWELL ? "The driver is waiting for the departure time on the board." : "Locomotive."), true);
            return InteractionResult.CONSUME;
        }
        if (type.equals("COACH")) { sp.displayClientMessage(Component.literal("Passenger coach - hold a ticket to board (buy it at the station ticket desk)."), true); return InteractionResult.CONSUME; }
        sp.displayClientMessage(Component.literal(Cars.label(type).substring(0, 1).toUpperCase() + Cars.label(type).substring(1) + (type.equals("BOX") ? ": hold a thermal drill or bolt cutters to force the door." : ".")), true);
        return InteractionResult.CONSUME;
    }

    static boolean hurtPart(TrainEntity e, TrainPart part, DamageSource s, float a) {
        if (!(e.level() instanceof ServerLevel lv)) return false;
        RailNet n = net(lv);
        RailNet.TrainRec r = n.trains.get(e.getEntityData().get(TrainEntity.TRAIN));
        if (r == null || part.car >= r.cars.length) return false;
        if (!Cars.loco(r.cars[part.car])) { return false; }
        if (s.getEntity() instanceof ServerPlayer sp) { Ambush.provokeGuards(lv, n, r, e, sp); }
        if (r.state == RailNet.DISABLED) return true;
        r.locoHealth -= a;
        lv.sendParticles(ParticleTypes.CRIT, part.getX(), part.getY() + 2, part.getZ(), 4, 0.3, 0.3, 0.3, 0.1);
        if (r.locoHealth <= 0) {
            r.state = RailNet.DISABLED; r.timer = 300; r.brake = true;
            sound(lv, e.track, r, Rail.BRAKE.get(), 1.6f, 0.9f);
            if (s.getEntity() instanceof ServerPlayer sp) sp.displayClientMessage(Component.literal("Locomotive disabled! It will be towed away in a few minutes."), true);
            Hooks.postNews.post(lv, "rail", Component.literal(r.name + " halted: locomotive disabled by gunfire"), e.blockPosition());
        }
        return true;
    }

    // ------------------------------------------------------------------ robbery
    static void tickForcing(ServerLevel lv, RailNet n) {
        if (forcing.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, int[]>> it = forcing.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            ServerPlayer sp = lv.getServer().getPlayerList().getPlayer(en.getKey());
            int[] f = en.getValue();
            RailNet.TrainRec r = n.trains.get(f[0]);
            RailNet.Line line = r == null ? null : n.lines.get(r.line);
            if (sp == null || r == null || line == null) { it.remove(); continue; }
            Track tr = line.track;
            TrainPose.Car[] pose = TrainPose.compute(tr, r.sc, r.cars);
            TrainPose.Car c = pose[Math.min(f[1], pose.length - 1)];
            double d = Math.sqrt(sp.distanceToSqr(c.x, c.y + 1, c.z));
            if (d > 8 || r.v > 0.8) { sp.displayClientMessage(Component.literal("You lost the door."), true); it.remove(); continue; }
            f[2]++;
            if (f[2] % 10 == 0) {
                sp.displayClientMessage(Component.literal("Forcing door... " + (int) (100.0 * f[2] / f[3]) + "%"), true);
                lv.sendParticles(ParticleTypes.CRIT, c.x, c.y + 1.5, c.z, 8, 1.2, 0.5, 0.5, 0.2);
            }
            if (f[2] >= f[3]) {
                it.remove();
                r.looted |= 1 << f[1];
                var rnd = lv.random;
                List<ItemStack> loot = new ArrayList<>(net.indcomplex.security.Loot.cargo(rnd));
                loot.addAll(net.indcomplex.security.Loot.cash(rnd));
                for (ItemStack s : loot) if (!sp.getInventory().add(s)) sp.drop(s, false);
                sp.displayClientMessage(Component.literal("Door open! You grab " + loot.size() + " stacks of cargo and cash. Get away!"), false);
                BlockPos at = BlockPos.containing(c.x, c.y, c.z);
                net.indcomplex.security.Wanted.because(sp, "you robbed a train");
                Hooks.alarm.raise(lv, at, sp, 60);
                Hooks.postNews.post(lv, "heist", Component.literal(r.name + " robbed on the " + line.name + " line"), at);
                if (r.state == RailNet.DWELL) r.timer = Math.min(r.timer, 25);
                n.setDirty();
            }
        }
    }

    // ------------------------------------------------------------------ crossings
    static void signals(ServerLevel lv, RailNet n, long gt) {
        for (RailNet.Line line : n.lines.values()) {
            if (line.crossings.isEmpty() || line.track == null) continue;
            RailNet.TrainRec r = null;
            for (RailNet.TrainRec t : n.trains.values()) if (t.line == line.id) r = t;
            if (r == null) continue;
            double len = TrainPose.totalLength(r.cars);
            for (int[] cr : line.crossings) {
                boolean active = r.v > 0.5 && cr[0] >= r.sc - len / 2 - 60 && cr[0] <= r.sc + len / 2 + 60;
                active = active && (r.dir > 0 ? cr[0] > r.sc - len / 2 - 10 : cr[0] < r.sc + len / 2 + 10);
                Track tr = line.track;
                int i = cr[0];
                double dx = tr.x[Math.min(tr.n - 1, i + 1)] - tr.x[Math.max(0, i - 1)], dz = tr.z[Math.min(tr.n - 1, i + 1)] - tr.z[Math.max(0, i - 1)], l = Math.hypot(dx, dz);
                double nx = -dz / l, nz = dx / l;
                for (int side = -1; side <= 1; side += 2) {
                    int X = (int) Math.floor(tr.x[i] + nx * 3.9 * side), Z = (int) Math.floor(tr.z[i] + nz * 3.9 * side);
                    BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos(X, 0, Z);
                    if (!net.indcomplex.core.ChunkGate.has(lv, mp)) continue;
                    int y = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, X, Z);
                    for (int yy = y + 2; yy >= y - 3; yy--) {
                        mp.setY(yy);
                        var st = lv.getBlockState(mp);
                        if (st.getBlock() == RailBlocks.SIGNAL.get()) {
                            boolean ph = active && (gt / 10) % 2 == (side > 0 ? 0 : 1);
                            if (st.getValue(RailBlocks.SignalBlock.ACTIVE) != active || st.getValue(RailBlocks.SignalBlock.PHASE) != ph)
                                lv.setBlock(mp, st.setValue(RailBlocks.SignalBlock.ACTIVE, active).setValue(RailBlocks.SignalBlock.PHASE, ph), 3);
                            if (active && side > 0 && (gt / 10) % 2 == 0 && gt % 10 == 0) lv.playSound(null, mp, Rail.BELL.get(), SoundSource.BLOCKS, 0.7f, 1f);
                            break;
                        }
                    }
                }
            }
        }
    }
}
