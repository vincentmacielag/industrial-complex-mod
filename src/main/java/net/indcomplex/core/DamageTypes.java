/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Shared damage types. Every gun, turret and soldier shot uses BULLET so ballistic armor can tell bullets apart (also tagged minecraft:is_projectile). */
public final class DamageTypes {
    private DamageTypes() {}
    public static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, Reg.id("bullet"));
    public static DamageSource bullet(Level level, @Nullable Entity shooter, @Nullable Entity direct) {
        DamageSource base = level.damageSources().source(BULLET, shooter, direct == null ? shooter : direct);
        return new DamageSource(base.typeHolder(), base.getDirectEntity(), base.getEntity()) {
            @Override public net.minecraft.network.chat.Component getLocalizedDeathMessage(net.minecraft.world.entity.LivingEntity victim) {
                if (getEntity() instanceof net.minecraft.world.entity.LivingEntity k && !k.getMainHandItem().isEmpty())
                    return net.minecraft.network.chat.Component.translatable("death.attack.indcomplex.bullet.item", victim.getDisplayName(), getEntity().getDisplayName(), k.getMainHandItem().getHoverName());
                return super.getLocalizedDeathMessage(victim);
            }
        };
    }
    public static boolean isBullet(DamageSource s) { return s.is(BULLET); }
}
