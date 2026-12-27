/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.heavy;

import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Sam {
    private Sam() {}
    public static final int LOCK_TICKS = 30, RANGE = 260, STEP = 2;
    public static final double CONE = Math.cos(Math.toRadians(7.5));
    public record Lock(int target, int ticks) { public boolean locked() { return ticks >= LOCK_TICKS; } }
    private static final Map<UUID, Lock> LOCKS = new HashMap<>();
    private static final Map<UUID, Boolean> SHOWN = new HashMap<>();

    public static Lock lockOf(ServerPlayer p) { return LOCKS.get(p.getUUID()); }
    public static void clear(ServerPlayer p) {
        LOCKS.remove(p.getUUID());
        if (SHOWN.remove(p.getUUID()) != null) PacketDistributor.sendToPlayer(p, new HeavyNet.SamState(-1, 0));
    }
    /** flying aircraft the seeker can see (not parked) */
    public static boolean aircraft(Entity e) { return (e instanceof Helicopter || e instanceof Fighter) && e.isAlive() && !e.onGround(); }

    static void tick(ServerPlayer p) {
        if (!(p.getMainHandItem().getItem() instanceof SamLauncherItem) || p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem())) { if (LOCKS.containsKey(p.getUUID()) || SHOWN.containsKey(p.getUUID())) clear(p); return; }
        if (p.tickCount % STEP != 0) return;
        ServerLevel sl = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        VehicleBase best = null; double bestDot = CONE;
        List<VehicleBase> near = sl.getEntitiesOfClass(VehicleBase.class, p.getBoundingBox().inflate(RANGE), v -> aircraft(v) && p.getRootVehicle() != v);
        for (VehicleBase v : near) {
            Vec3 c = v.getBoundingBox().getCenter();
            Vec3 d = c.subtract(eye);
            double dist = d.length();
            if (dist < 10 || dist > net.indcomplex.aircombat.AirRules.lockRange(RANGE, v)) continue;   // 043 jets: stealth
            double dot = d.scale(1 / dist).dot(look);
            if (dot < bestDot) continue;
            if (!net.indcomplex.aircombat.AirRules.clear(sl, eye, c, p)) continue;
            best = v; bestDot = dot;
        }
        Lock old = LOCKS.get(p.getUUID());
        if (best == null) { if (old != null) clear(p); return; }
        int ticks = old != null && old.target() == best.getId() ? Math.min(LOCK_TICKS, old.ticks() + (p.tickCount / STEP * LOCK_TICKS % net.indcomplex.aircombat.AirRules.lockTicks(LOCK_TICKS, best) < LOCK_TICKS ? STEP : 0)) : 0;
        Lock now = new Lock(best.getId(), ticks);
        LOCKS.put(p.getUUID(), now);
        net.indcomplex.aircombat.Threats.seen(best, now.locked());
        SHOWN.put(p.getUUID(), true);
        PacketDistributor.sendToPlayer(p, new HeavyNet.SamState(best.getId(), ticks));
        if (now.locked()) { if (p.tickCount % 6 == 0) tone(p, 1.9f); }
        else if (p.tickCount % 6 == 0) tone(p, 0.7f + ticks * 0.02f);
    }
    private static void tone(ServerPlayer p, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.5f, pitch);
    }
}
