/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.DefConfig;
import net.indcomplex.defense.DefItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

public class Grenade40Entity extends ThrowableItemProjectile {
    public Grenade40Entity(EntityType<? extends Grenade40Entity> t, Level l) { super(t, l); }
    public Grenade40Entity(Level l, LivingEntity owner) { super(Heavy.GRENADE40.get(), owner, l); }
    @Override protected Item getDefaultItem() { return DefItems.ITEMS.get("grenade_40mm").get(); }
    @Override protected double getDefaultGravity() { return 0.04; }

    @Override protected void onHit(HitResult hit) {
        if (!level().isClientSide) burst();
    }
    private void burst() {
        ServerLevel sl = (ServerLevel) level();
        boolean blocks = DefConfig.GRENADE_BLOCK_DAMAGE.get() && !net.indcomplex.core.Hooks.protectedArea.is(sl, blockPosition());
        sl.explode(this, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, this), net.indcomplex.core.Dmg.calc(this, getOwner()),
                getX(), getY() + 0.1, getZ(), 2.4f, false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 2, 0.3, 0.2, 0.3, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 8, 0.4, 0.3, 0.4, 0.03);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.2f, 1.7f);
        discard();
    }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0.01, 0); return; }
        if (tickCount > 80 && isAlive()) burst();
    }
}
