/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class InterceptorEntity extends Entity {
    public InterceptorEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }
    // a round nobody steers any more (server stopped, shot over) does not hang in the air
    @Override public void tick() {
        super.tick();
        if (!level().isClientSide) { if (tickCount > 1200) discard(); return; }
        Vec3 moved = position().subtract(xo, yo, zo);
        if (moved.lengthSqr() < 0.01) return;
        Vec3 d = moved.normalize();
        for (int i = 0; i < 4; i++) {
            double k = 0.8 + i * 0.7;
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, getX() - d.x * k, getY() - d.y * k, getZ() - d.z * k, 0, 0.005, 0);
        }
        level().addParticle(ParticleTypes.FLAME, true, getX() - d.x, getY() - d.y, getZ() - d.z, -d.x * 0.1, -d.y * 0.1, -d.z * 0.1);
    }

    /** Server: one step of the flight that AirShots counts. */
    void fly(Vec3 to, Vec3 dir) {
        setPos(to); setDeltaMovement(dir);
        setYRot((float) (Math.atan2(-dir.x, dir.z) * 57.2958));
        setXRot((float) -(Math.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * 57.2958));
    }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 300 * 300; }
}
