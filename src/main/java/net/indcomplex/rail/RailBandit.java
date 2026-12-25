/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.security.SecItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** Highwayman: hostile to players within range, loots a stopped train. Deliberately NOT a SecurityGuard (hitting it must not raise an alarm). */
public class RailBandit extends PathfinderMob {
    public int trainId = -1;
    public Vec3 goalPos;

    public RailBandit(EntityType<? extends RailBandit> t, Level l) { super(t, l); xpReward = 8; }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, 0.29).add(Attributes.FOLLOW_RANGE, 40)
                .add(Attributes.ARMOR, 3).add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new ShootGoal());
        goalSelector.addGoal(2, new ApproachTrainGoal());
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, e -> !((Player) e).isCreative() && !e.isSpectator()));
    }

    @Override public boolean removeWhenFarAway(double d) { return trainId < 0; }

    @Override protected void dropCustomDeathLoot(ServerLevel l, DamageSource s, boolean recentlyHit) {
        super.dropCustomDeathLoot(l, s, recentlyHit);
        if (random.nextFloat() < 0.6f) spawnAtLocation(SecItems.cash(150 + random.nextInt(450)));
    }

    @Override public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor l, net.minecraft.world.DifficultyInstance d, MobSpawnType t, net.minecraft.world.entity.SpawnGroupData g) {
        var r = super.finalizeSpawn(l, d, t, g);
        var it = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse("indcomplex:guard_rifle"));
        setItemSlot(EquipmentSlot.MAINHAND, it.isPresent() ? new ItemStack(it.get()) : new ItemStack(net.minecraft.world.item.Items.CROSSBOW));
        return r;
    }

    /** hitscan rifle: within 28 m with a clear line */
    class ShootGoal extends Goal {
        int cd;
        ShootGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { LivingEntity t = getTarget(); return t != null && t.isAlive() && distanceToSqr(t) < 40 * 40; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void tick() {
            LivingEntity t = getTarget(); if (t == null) return;
            getLookControl().setLookAt(t, 30, 30);
            double d = distanceTo(t);
            boolean los = hasLineOfSight(t);
            if (d > 18 || !los) getNavigation().moveTo(t, 1.05); else if (d < 8) getNavigation().stop(); else getNavigation().stop();
            if (--cd <= 0 && los && d < 30) {
                cd = 26 + random.nextInt(14);
                Vec3 from = getEyePosition().add(0, -0.2, 0), to = t.getEyePosition().add(0, -0.4, 0);
                if (level() instanceof ServerLevel sl) {
                    sl.playSound(null, blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1.6f, 1.2f);
                    DustParticleOptions dust = new DustParticleOptions(new org.joml.Vector3f(1f, 0.85f, 0.3f), 0.7f);
                    Vec3 dir = to.subtract(from); double len = dir.length(); Vec3 n = dir.normalize();
                    for (double k = 1; k < len; k += 2.0) { Vec3 p = from.add(n.scale(k)); sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
                    if (random.nextFloat() < Math.max(0.25, 0.8 - d * 0.02)) t.hurt(net.indcomplex.core.DamageTypes.bullet(sl, RailBandit.this, RailBandit.this), 3.5f);
                }
                swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
    }

    /** with no player to fight, walk to the stopped train */
    class ApproachTrainGoal extends Goal {
        int cd;
        ApproachTrainGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return getTarget() == null && goalPos != null; }
        @Override public void tick() { if (--cd <= 0) { cd = 30; if (distanceToSqr(goalPos) > 36) getNavigation().moveTo(goalPos.x, goalPos.y, goalPos.z, 1.0); } }
    }
}
