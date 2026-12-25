/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Thrown frag grenade: bounces, 3 s fuse, explosion (no block damage unless config says so). */
public class FragGrenadeEntity extends ThrowableItemProjectile {
    public static final int FUSE = 60;
    private int fuse = FUSE;

    public FragGrenadeEntity(EntityType<? extends FragGrenadeEntity> t, Level l) { super(t, l); }
    public FragGrenadeEntity(Level l, LivingEntity owner) { super(Defense.GRENADE.get(), owner, l); }

    @Override protected Item getDefaultItem() { return DefItems.FRAG_GRENADE.get(); }
    @Override protected double getDefaultGravity() { return 0.05; }

    @Override
    protected void onHit(HitResult hit) {
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult b) {
            Vec3 v = getDeltaMovement();
            Vec3 n = new Vec3(b.getDirection().getStepX(), b.getDirection().getStepY(), b.getDirection().getStepZ());
            Vec3 r = v.subtract(n.scale(2 * v.dot(n))).scale(0.45);
            if (b.getDirection().getAxis().isVertical() && Math.abs(r.y) < 0.06) r = new Vec3(r.x * 0.8, 0, r.z * 0.8);
            setDeltaMovement(r);
            if (!level().isClientSide) level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.IRON_GOLEM_STEP, SoundSource.NEUTRAL, 0.6f, 1.6f);
        }
        // entities: just fall off them
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.15, getZ(), 0, 0.02, 0);
            return;
        }
        if (--fuse <= 0) {
            ServerLevel sl = (ServerLevel) level();
            boolean blocks = DefConfig.GRENADE_BLOCK_DAMAGE.get() && !net.indcomplex.core.Hooks.protectedArea.is(sl, blockPosition());
            sl.explode(this, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, this), net.indcomplex.core.Dmg.calc(this, getOwner()),
                    getX(), getY() + 0.2, getZ(), 2.6f, false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
            sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 2, 0.3, 0.2, 0.3, 0);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 12, 0.5, 0.4, 0.5, 0.03);
            sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.5f, 1.5f);
            discard();
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putInt("fuse", fuse); }
    @Override public void readAdditionalSaveData(CompoundTag t) { super.readAdditionalSaveData(t); fuse = t.contains("fuse") ? t.getInt("fuse") : FUSE; }
}
