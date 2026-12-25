/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A thrown, lit dynamite stick. 2.5 s fuse, bounces, then clears rock around it but leaves every ore block standing. */
public class DynamiteEntity extends ThrowableItemProjectile {
    public static final int FUSE = 50;
    public static final double RADIUS = 3.2;
    private int fuse = FUSE;

    public DynamiteEntity(EntityType<? extends DynamiteEntity> t, Level l) { super(t, l); }
    public DynamiteEntity(Level l, LivingEntity owner) { super(MineGear.DYNAMITE_ENTITY.get(), owner, l); }

    @Override protected Item getDefaultItem() { return MineGear.DYNAMITE.get(); }
    @Override protected double getDefaultGravity() { return 0.05; }

    @Override
    protected void onHit(HitResult hit) {
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult b) {
            Vec3 v = getDeltaMovement();
            Vec3 n = new Vec3(b.getDirection().getStepX(), b.getDirection().getStepY(), b.getDirection().getStepZ());
            Vec3 r = v.subtract(n.scale(2 * v.dot(n))).scale(0.3);
            if (b.getDirection().getAxis().isVertical() && Math.abs(r.y) < 0.06) r = new Vec3(r.x * 0.5, 0, r.z * 0.5);
            setDeltaMovement(r);
            if (!level().isClientSide) level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 0.7f, 0.9f);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.25, getZ(), 0, 0.02, 0);
            level().addParticle(ParticleTypes.FLAME, getX(), getY() + 0.28, getZ(), 0, 0.01, 0);
            return;
        }
        if (tickCount % 10 == 0) level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.25f, 2.0f);
        if (--fuse <= 0) {
            MineBlast.blast((ServerLevel) level(), position().add(0, 0.2, 0), RADIUS, getOwner());
            discard();
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putInt("fuse", fuse); }
    @Override public void readAdditionalSaveData(CompoundTag t) { super.readAdditionalSaveData(t); fuse = t.contains("fuse") ? t.getInt("fuse") : FUSE; }
}
