/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A burning flare on its way down; the first one of a drop also brings the glitter cloud. Lives 4 seconds and is never saved. */
public class FlareEntity extends Entity {
    public static final int LIFE = 80;
    public FlareEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 300 * 300; }

    @Override public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement().scale(0.95).add(0, -0.022, 0);
        setDeltaMovement(v);
        if (level().isClientSide) {
            if (tickCount > 8) level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, getX(), getY(), getZ(), 0, 0.01, 0);
            for (int i = 0; i < 2; i++) level().addParticle(ParticleTypes.FIREWORK, true, getX(), getY(), getZ(), random.nextGaussian() * 0.04, random.nextGaussian() * 0.04, random.nextGaussian() * 0.04);
            if (tickCount == 2 && getId() % 4 == 0) for (int i = 0; i < 90; i++)   // chaff
                level().addParticle(random.nextBoolean() ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK, true, getX() + random.nextGaussian() * 1.6, getY() + 0.8 + random.nextGaussian() * 1.2,
                        getZ() + random.nextGaussian() * 1.6, random.nextGaussian() * 0.02, -0.02, random.nextGaussian() * 0.02);
        } else if (tickCount > LIFE) { discard(); return; }
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
    }
}
