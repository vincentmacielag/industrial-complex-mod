/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Air-to-ground missile fired by the fighter: flies straight with a rocket motor, explodes on contact. */
public class JetMissile extends Entity {
    private UUID owner;
    private int life;
    private float power = 3.6f;
    private int homingId = -1;
    public void setPower(float p) { power = p; }
    public void setHoming(Entity e) { homingId = e == null ? -1 : e.getId(); }
    public JetMissile(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    public UUID owner() { return owner; }
    public void setOwner(LivingEntity e) { owner = e == null ? null : e.getUUID(); }
    public void shoot(Vec3 dir, double speed) {
        setDeltaMovement(dir.normalize().scale(speed));
        setYRot((float) (Math.atan2(-dir.x, dir.z) * 57.2958)); setXRot((float) -(Math.asin(dir.normalize().y) * 57.2958));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }

    @Override public void tick() {
        super.tick();
        life++;
        Vec3 v = getDeltaMovement();
        if (life > 4) v = v.scale(1.012).add(0, -0.004, 0);
        if (homingId >= 0 && life > 6 && !level().isClientSide) {
            Entity tg = level().getEntity(homingId);
            if (tg != null && tg.isAlive()) {
                Vec3 want = tg.position().add(0, tg.getBbHeight() * 0.5, 0).subtract(position()).normalize();
                double sp = v.length();
                v = v.normalize().scale(0.86).add(want.scale(0.14)).normalize().scale(sp);
            }
        }
        if (v.length() > 3.2) v = v.normalize().scale(3.2);
        setDeltaMovement(v);
        setYRot((float) (Math.atan2(-v.x, v.z) * 57.2958));
        setXRot((float) -(Math.asin(v.normalize().y) * 57.2958));
        if (!level().isClientSide) {
            Entity own = owner != null && level() instanceof ServerLevel sl ? sl.getEntity(owner) : null;
            HitResult hr = ProjectileUtil.getHitResultOnMoveVector(this, e -> e.isPickable() && !e.isSpectator() && e != own
                    && !(own != null && e.getRootVehicle() == own.getRootVehicle()) && life > 3);
            if (hr.getType() != HitResult.Type.MISS) { Vec3 p = net.indcomplex.core.Dmg.off(hr, 0.4); setPos(p.x, p.y, p.z); explode(own); return; }
            if (life > 160) { explode(own); return; }
        } else {
            for (int i = 0; i < 2; i++) level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.5 * i, getY() - v.y * 0.5 * i, getZ() - v.z * 0.5 * i, 0, 0.01, 0);
            level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.2, getY() - v.y * 0.2, getZ() - v.z * 0.2, 0, 0, 0);
        }
        if (!level().isClientSide) setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
    }

    private void explode(Entity own) {
        if (!(level() instanceof ServerLevel sl)) return;
        boolean blocks = Vehicles.blockDamage() && !Hooks.protectedArea.is(sl, blockPosition());
        sl.explode(own, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, own), net.indcomplex.core.Dmg.calc(own, own),
                getX(), getY(), getZ(), power, false, blocks ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        discard();
    }
}
