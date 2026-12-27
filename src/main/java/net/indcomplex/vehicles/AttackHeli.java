/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Tandem 2-seat gunship: pilot (rear, seat 0), gunner (front, seat 1) with a chin cannon that follows their look, rocket pods and 2 guided missiles. Armored. */
public class AttackHeli extends Helicopter {
    protected static final EntityDataAccessor<Integer> MISSILES = SynchedEntityData.defineId(AttackHeli.class, EntityDataSerializers.INT);
    private int gunFlags, prevGunFlags, cannonCd, rocketCd, rockets = 14, reload, missileCd, npcRocketCd;
    public AttackHeli(EntityType<?> type, Level level) { super(type, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(MISSILES, 2); }
    public int missiles() { return entityData.get(MISSILES); }
    @Override public void rearmAll() { super.rearmAll(); entityData.set(MISSILES, 2); rockets = 14; }

    @Override public int variant() { return 1; }
    @Override public float maxHealth() { return 140; }
    @Override public float armor() { return 0.3f; }
    @Override protected double speedMul() { return 1.15; }
    @Override public int maxSeats() { return 2; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Vehicles.ATTACK_HELI_ITEM.get();
    }
    @Override public float modelScale() { return 1.8f; }
    @Override protected double exitZ() { return 2.8; }
    @Override protected double[][] partSpec() { return new double[][]{{5.5, 1.5, 2.0}, {-4.5, 1.2, 1.6}, {-7, 1.0, 2.2}, {0.2, 5.0, 1.0}}; }
    @Override public double cullRadius() { return 11.0; }
    @Override public boolean gunnerSeat(int seat) { return seat == 1 || (seat == 0 && getPassengers().size() == 1); }
    @Override protected boolean keepPassengerFree(Entity e) { int idx = getPassengers().indexOf(e); return idx == 1 || (idx == 0 && getPassengers().size() == 1); }
    @Override protected Vec3 seatOffset(int i) { return i == 0 ? new Vec3(0, 0.375, 0.05) : new Vec3(0, 0.125, 1.35); }
    @Override protected double npcRange() { return 90; }

    public Vec3 turretPivot() { return toWorld(0, 0.33, 2.4); }

    @Override protected void seatInput(ServerPlayer p, int seat, int flags) {
        if (seat == 1 || (seat == 0 && getPassengers().size() == 1)) gunFlags = flags;
    }
    @Override protected void onInputEdges(ServerPlayer p, int edges) { if ((edges & IN_MISSILE) != 0) guidedMissile(p); }

    @Override protected void serverTick() {
        super.serverTick();
        if (cannonCd > 0) cannonCd--;
        if (rocketCd > 0) rocketCd--;
        if (missileCd > 0) missileCd--;
        if (npcRocketCd > 0) npcRocketCd--;
        if (rockets < 14 && ++reload > 100) { rockets = 14; reload = 0; }
        if (missiles() < 2 && tickCount % 400 == 0) entityData.set(MISSILES, missiles() + 1);
        ServerPlayer gp = null;
        int flags = 0;
        if (getPassengers().size() > 1 && getPassengers().get(1) instanceof ServerPlayer p1) { gp = p1; flags = gunFlags; }
        else if (!getPassengers().isEmpty() && getPassengers().get(0) instanceof ServerPlayer p0) { gp = p0; flags = inFlags | gunFlags; }
        if (gp != null) {
            setAim(Mth.wrapDegrees(gp.getYRot() - getYRot()), gp.getXRot());
            if ((flags & IN_FIRE) != 0) cannon(gp, gp.getLookAngle());
            if (getPassengers().size() > 1 && (flags & IN_MISSILE) != 0 && (prevGunFlags & IN_MISSILE) == 0) rocketSalvo(gp, gp.getLookAngle());
            prevGunFlags = flags;
        } else { gunFlags = 0; prevGunFlags = 0; }
        if (cannonCd <= 0) setFlag(F_FIRE, false);
    }

    @Override public void devFire() {
        Vec3 d = Vec3.directionFromRotation(8f, getYRot());
        for (int i = 0; i < 6; i++) { rocketCd = 0; rocketSalvo(null, d); }
        launchGuidedDev();
    }
    private void launchGuidedDev() { if (level() instanceof ServerLevel sl) launchGuided(sl, null, Vec3.directionFromRotation(4f, getYRot()), 1.9); }
    private void cannon(Player shooter, Vec3 dir) {
        if (cannonCd > 0) return;
        if (shooter != null && !consumeAmmo(shooter, 12)) { cannonCd = 10; return; }
        cannonCd = shooter == null ? 6 : 3;
        setFlag(F_FIRE, true);
        hitscan(turretPivot().add(dir.scale(1.2)), dir, 100, shooter == null ? 3f : net.indcomplex.core.Dmg.gun(5f, true), shooter, 1.2f);
        level().broadcastEntityEvent(this, (byte) 9);
    }
    @Override public void handleEntityEvent(byte id) { if (id == 9) recoil = 1f; else super.handleEntityEvent(id); }

    /** unguided rockets from the stub-wing pods */
    private void rocketSalvo(Player shooter, Vec3 dir) {
        if (rocketCd > 0 || !(level() instanceof ServerLevel sl)) return;
        boolean free = shooter == null || shooter.getAbilities().instabuild || isLocked();
        if (free && rockets <= 0) return;
        if (!free && ammo2() <= 0) { shooter.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_rockets", "Out of rockets - rearm at an ammo crate"), true); rocketCd = 10; return; }
        rocketCd = 5;
        rockets--;
        if (!free) setAmmo2(ammo2() - 1);
        reload = 0;
        JetMissile m = Vehicles.JET_MISSILE.get().create(sl);
        if (m == null) return;
        double side = rockets % 2 == 0 ? 1.2 : -1.2;
        Vec3 p = toWorld(side, 0.56, 1.0);
        m.moveTo(p.x, p.y, p.z, getYRot(), getXRot());
        m.setOwner(shooter != null ? shooter : getControllingPassenger());
        m.setPower(1.8f);
        m.shoot(dir.add(random.nextGaussian() * 0.012, random.nextGaussian() * 0.012, random.nextGaussian() * 0.012), 1.7);
        sl.addFreshEntity(m);
        sl.playSound(null, p.x, p.y, p.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 0.9f, 1.7f);
    }

    /** pilot: guided missile at whatever the nose points at */
    private void guidedMissile(ServerPlayer pilot) {
        if (missileCd > 0 || !(level() instanceof ServerLevel sl)) return;
        boolean free = pilot.getAbilities().instabuild;
        if (missiles() <= 0 && !free) { pilot.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_missiles", "Out of missiles"), true); return; }
        missileCd = 30;
        if (!free) entityData.set(MISSILES, missiles() - 1);
        Vec3 dir = Vec3.directionFromRotation(Math.max(getXRot(), 0) + 5, getYRot());
        launchGuided(sl, pilot, dir, missiles() % 2 == 0 ? 1.9 : -1.9);
    }
    private void launchGuided(ServerLevel sl, LivingEntity owner, Vec3 dir, double side) {
        JetMissile m = Vehicles.JET_MISSILE.get().create(sl);
        if (m == null) return;
        Vec3 p = toWorld(side, 0.7, 0.2);
        m.moveTo(p.x, p.y, p.z, getYRot(), 0);
        m.setOwner(owner);
        // lock: the closest living thing / vehicle near the line of fire
        Vec3 end = p.add(dir.scale(120));
        var eh = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(this, p, end, new net.minecraft.world.phys.AABB(p, end).inflate(4),
                e -> e.isPickable() && !e.isSpectator() && e != this && !(e instanceof VehiclePart vp1 && vp1.getParent() == this) && e.getRootVehicle() != getRootVehicle(), 14400);
        m.setCarrier(this);
        m.shoot(dir, 1.5);
        if (eh != null && !net.indcomplex.aircombat.AirRules.friend(owner, eh.getEntity())) m.setHoming(net.indcomplex.core.Dmg.root(eh.getEntity()));
        sl.addFreshEntity(m);
        sl.playSound(null, p.x, p.y, p.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 1.4f, 1.1f);
    }

    @Override protected void npcCombat(Entity t) {
        Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(turretPivot());
        double d = to.length();
        if (d > 85) return;
        Vec3 dir = to.normalize();
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), pitch = (float) -(Math.asin(dir.y) * Mth.RAD_TO_DEG);
        setAim(Mth.wrapDegrees(yaw - getYRot()), pitch);
        if (Math.abs(Mth.wrapDegrees(yaw - getYRot())) < 70) {
            cannon(null, dir);
            if (npcRocketCd <= 0 && d > 20) { for (int i = 0; i < 4; i++) { rockets = Math.max(rockets, 1); rocketCd = 0; rocketSalvo(null, dir); } npcRocketCd = 120; }
        }
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putInt("Missiles", missiles()); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { super.readAdditionalSaveData(t); if (t.contains("Missiles")) entityData.set(MISSILES, t.getInt("Missiles")); }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : null;
        float ty, tp;
        if (g != null) { ty = Mth.wrapDegrees(g.getYRot() - getYRot()); tp = g.getXRot(); } else { ty = aimYaw(); tp = aimPitch(); }
        float d = ty - turretYaw; if (d > 180) turretYaw += 360; else if (d < -180) turretYaw -= 360;
        prevTurretYaw = turretYaw;
        turretYaw += (ty - turretYaw) * 0.4f;
        gunPitch += (Mth.clamp(tp, -10, 50) - gunPitch) * 0.4f;
        turretYaw = Mth.clamp(turretYaw, -110, 110);
    }
}
