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
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** 8-wheel armored personnel carrier: driver, turret gunner (seat 1, hitscan cannon) and four troops. */
public class Apc extends LandVehicle {
    private int gunFlags, fireCooldown, shotsSinceAmmo;
    public Apc(EntityType<?> type, Level level) { super(type, level); }

    @Override public float maxHealth() { return 220; }
    @Override public float armor() { return 0.3f; }
    @Override public double maxSpeed() { return 0.5; }
    @Override public double accel() { return 0.015; }
    @Override public double turnRate() { return 2.8; }
    @Override public float wheelRadiusPx() { return 7f; }
    @Override public float stepHeight() { return 1.3f; }
    @Override public int maxSeats() { return 6; }
    @Override public Item vehicleItem() { return Vehicles.APC_ITEM.get(); }
    @Override public float engineSoundPitch() { return 0.5f; }
    @Override public float hornPitch() { return 1.2f; }
    @Override public float modelScale() { return 1.15f; }
    @Override public double cullRadius() { return 5.0; }
    @Override protected boolean keepPassengerFree(Entity e) { return getPassengers().indexOf(e) == 1; }

    /** driver front-left, gunner in the turret hatch, four troops on the rear benches */
    @Override protected Vec3 seatOffset(int i) {
        return switch (i) {
            case 0 -> new Vec3(0.45, 0.2, 2.55);
            case 1 -> new Vec3(0, 1.0, 0.2);
            case 2 -> new Vec3(0.78, 0.06, -1.1);
            case 3 -> new Vec3(-0.78, 0.06, -1.1);
            case 4 -> new Vec3(0.78, 0.06, -2.2);
            default -> new Vec3(-0.78, 0.06, -2.2);
        };
    }
    @Override public boolean gunnerSeat(int seat) { return seat == 1; }
    @Override protected boolean canEngageVehicles() { return true; }
    @Override protected double npcRange() { return 50; }
    private int npcCd;
    @Override protected void npcCombat(Entity t) {
        Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(turretPivot());
        double d = to.length();
        if (d > 55 || d < 2) return;
        Vec3 dir = to.normalize();
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), pitch = (float) -(Math.asin(dir.y) * Mth.RAD_TO_DEG);
        setAim(Mth.wrapDegrees(yaw - getYRot()), pitch);
        if (npcCd > 0) { npcCd--; return; }
        npcCd = 7;
        setFlag(F_FIRE, true);
        hitscan(turretPivot().add(dir.scale(2.4)), dir, 70, 3f, null, 0.75f);
        level().broadcastEntityEvent(this, (byte) 9);
    }
    public Vec3 turretPivot() { return position().add(new Vec3(0, 2.25, 0.2).scale(modelScale()).yRot(-getYRot() * Mth.DEG_TO_RAD)); }

    @Override protected void seatInput(ServerPlayer p, int seat, int flags) { if (seat == 1) gunFlags = flags; }
    @Override protected void serverTick() {
        super.serverTick();
        if (fireCooldown > 0) fireCooldown--;
        if (getPassengers().size() < 2 || !(getPassengers().get(1) instanceof ServerPlayer g)) { gunFlags = 0; if (fireCooldown <= 0 && npcCd <= 0) setFlag(F_FIRE, false); return; }
        if ((gunFlags & IN_FIRE) != 0) fire(g);
        setFlag(F_FIRE, (gunFlags & IN_FIRE) != 0 && fireCooldown > 0);
    }
    @Override public void horn() { super.horn(); }

    public void fire(ServerPlayer gunner) {
        if (fireCooldown > 0 || !(level() instanceof ServerLevel sl)) return;
        if (!consumeAmmo(gunner, 8)) { fireCooldown = 10; return; }
        fireCooldown = 3;
        Vec3 dir = gunner.getLookAngle();
        Vec3 from = turretPivot().add(dir.scale(2.4));
        Vec3 to = from.add(dir.scale(96));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(gunner, from, end, new AABB(from, end).inflate(1.0),
                e -> e.isPickable() && !e.isSpectator() && e != this && !hasPassenger(e) && e != gunner, 9216.0);
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            t.hurt(sl.damageSources().playerAttack(gunner), net.indcomplex.core.Dmg.gun(8.0f, true));
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 5, 0.1, 0.1, 0.1, 0.1);
        } else if (bh.getType() != HitResult.Type.MISS) sl.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
        double len = end.subtract(from).length();
        Vec3 step = end.subtract(from).normalize();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.8f, 0.25f), 0.8f);
        for (double d = 0.5; d < len; d += 1.6) { Vec3 p = from.add(step.scale(d)); sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 3, 0.06, 0.06, 0.06, 0.01);
        sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.6f, 0.75f + random.nextFloat() * 0.1f);
        level().broadcastEntityEvent(this, (byte) 9);
    }
    @Override public void handleEntityEvent(byte id) { if (id == 9) recoil = 1f; else super.handleEntityEvent(id); }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : null;
        if (g != null) {
            turretYaw = Mth.wrapDegrees(g.getYRot() - getYRot());
            gunPitch = Mth.clamp(g.getXRot(), -12f, 40f);
        } else { turretYaw += (aimYaw() - turretYaw) * 0.2f; gunPitch += (Mth.clamp(aimPitch(), -12f, 40f) - gunPitch) * 0.2f; }
        float d = turretYaw - prevTurretYaw;
        if (d > 180) prevTurretYaw += 360; else if (d < -180) prevTurretYaw -= 360;
    }
}
