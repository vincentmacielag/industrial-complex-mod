/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

import java.util.*;

/**
 * Ironclad security guard. NEUTRAL until provoked; then it hunts the provoking player (and their party),
 * shoots a hitscan rifle, strafes, takes cover and radios the others. Hired guards (owner set) protect one player's property.
 */
public class SecurityGuard extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(SecurityGuard.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(SecurityGuard.class, EntityDataSerializers.INT);
    public static final int HOLD = 0, FOLLOW = 1, PATROL = 2;

    protected UUID owner;
    private String post = "town";
    protected BlockPos postPos;
    private BlockPos patrolA, patrolB;
    private boolean patrolToB = true;
    private final Map<UUID, Long> hostile = new HashMap<>();
    private int shotCd, burst, looseIdle;

    public SecurityGuard(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0f);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40).add(Attributes.ARMOR, 8).add(Attributes.ARMOR_TOUGHNESS, 2)
                .add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 56)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4).add(Attributes.ATTACK_DAMAGE, 4);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(AIMING, false); b.define(MODE, HOLD);
    }
    public boolean isAiming() { return entityData.get(AIMING); }
    public int mode() { return entityData.get(MODE); }
    public UUID getOwnerId() { return owner; }
    protected float damageScale() { return 1f; }
    protected double spreadScale() { return 1.0; }
    protected float rateScale() { return 1f; }
    protected boolean friendly(Player p) { return p.getUUID().equals(owner); }
    public void setMode(int m) { entityData.set(MODE, m); }

    public static SecurityGuard create(ServerLevel l, BlockPos p, UUID owner, String post) {
        SecurityGuard g = SecEntities.GUARD.get().create(l);
        if (g == null) return null;
        g.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, l.random.nextFloat() * 360f, 0);
        g.owner = owner; g.post = post; g.postPos = p;
        if (owner != null || !post.equals("reinforcement")) g.restrictTo(p, 14);
        g.finalizeSpawn(l, l.getCurrentDifficultyAt(p), MobSpawnType.MOB_SUMMONED, null);
        l.addFreshEntity(g);
        return g;
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor l, DifficultyInstance d, MobSpawnType t, SpawnGroupData g) {
        SpawnGroupData r = super.finalizeSpawn(l, d, t, g);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(SecItems.GUARD_RIFLE.get()));
        if (postPos == null) postPos = blockPosition();
        return r;
    }

    // ------------------------------------------------------------------ provocation
    public boolean isHostileTo(Player p) { if (owner != null && net.indcomplex.property.CompanyLand.member(level(), blockPosition(), p.getUUID())) return false; return hostile.getOrDefault(p.getUUID(), 0L) > level().getGameTime() && !net.indcomplex.rules.Rules.isSpared(p); }
    public void forgive(UUID id) { hostile.remove(id); if (getTarget() instanceof Player t && t.getUUID().equals(id)) setTarget(null); }
    /** Spawn-area guards hold a grudge for 5 minutes, everyone else for 1. */
    private int window() { return owner == null && !net.indcomplex.underworld.Gang.is(this) && net.indcomplex.rules.Rules.inSpawnArea(level(), blockPosition()) ? net.indcomplex.rules.Rules.LETHAL_TICKS : 1200; }

    /** Turn hostile to this player and anyone standing with them; radio the neighbours. */
    public void provoke(ServerPlayer culprit) {
        if (!net.indcomplex.underworld.Gang.is(this) && net.indcomplex.rules.Rules.calmFor(this, culprit)) { net.indcomplex.rules.Rules.thiefSeen(this, culprit); return; }
        long until = level().getGameTime() + window();
        boolean fresh = !isHostileTo(culprit);
        hostile.put(culprit.getUUID(), until);
        if (fresh && getTarget() == null) setTarget(culprit);
    }

    // crimeguards: below
    private void rouse(ServerLevel sl, ServerPlayer p, int radius) {
        String g = net.indcomplex.underworld.Gang.of(this);
        for (SecurityGuard o : sl.getEntitiesOfClass(SecurityGuard.class, new AABB(blockPosition()).inflate(radius)))
            if (o.owner == null && g.equals(net.indcomplex.underworld.Gang.of(o))) o.provoke(p);
    }

    @Override public boolean hurt(DamageSource src, float amt) {
        if (level() instanceof ServerLevel sl && src.getEntity() instanceof ServerPlayer p && !friendly(p)) {
            if (net.indcomplex.underworld.Gang.is(this)) rouse(sl, p, 36);   // crimeguards: a gang fights its own fights, no police and no stars
            else if (!CrimeVictim.stray(this, p)) {
                Wanted.because(p, "you hit a guard");
                net.indcomplex.rules.Rules.guardAttacked(this, p);
                provoke(p);
                Alarms.raise(sl, blockPosition(), p, 36, false, 1);
                Wanted.raise(p, 1, 0);
            }
        }
        boolean r = super.hurt(src, amt);
        if (r && src.getEntity() instanceof SecurityGuard o && o != this && net.indcomplex.underworld.Gang.is(o) != net.indcomplex.underworld.Gang.is(this)) defend(o);   // crimeguards: gang guards and other guards fight back at each other
        return r;
    }

    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel sl && src.getEntity() instanceof ServerPlayer p && !friendly(p)) {
            if (net.indcomplex.underworld.Gang.is(this)) rouse(sl, p, 40);
            else {
                Wanted.because(p, "you killed a guard");
                net.indcomplex.rules.Rules.guardAttacked(this, p);
                Alarms.raise(sl, blockPosition(), p, 40, false, 2);
                Wanted.raise(p, 2, 1);
            }
        }
        super.die(src);
    }

    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.PLAYER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canPickUpLoot() { return false; }

    // ------------------------------------------------------------------ AI
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new CombatGoal());
        goalSelector.addGoal(2, new FollowOwnerGoal());
        goalSelector.addGoal(3, new PatrolGoal());
        goalSelector.addGoal(4, new ReturnToPostGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.45, 0.003f));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 9f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        long gt = level().getGameTime();
        if (tickCount == 1 || tickCount % 100 == 0) net.indcomplex.underworld.Gang.of(this);   // crimeguards: a hideout guard of an older world changes over
        if (tickCount % 100 == 0) { looseIdle = LooseGuards.check(this, post, looseIdle); if (isRemoved()) return; }
        hostile.values().removeIf(v -> v < gt);
        LivingEntity cur = getTarget();
        if (cur != null) {
            boolean bad = !cur.isAlive() || distanceToSqr(cur) > 70 * 70;
            if (!bad && cur instanceof Player p) bad = !isHostileTo(p) || p.isSpectator();
            if (!bad && !(cur instanceof Player) && owner == null && !(cur instanceof net.indcomplex.crime.Insurgent) && !(cur instanceof SecurityGuard && net.indcomplex.underworld.Gang.is(this))) bad = true;   // crimeguards
            if (bad) setTarget(null);
            else if (cur instanceof Player p && hasLineOfSight(p)) hostile.put(p.getUUID(), gt + window());
        }
        if (tickCount % 10 == 0 && getTarget() == null) pickTarget();
    }

    private void pickTarget() {
        LivingEntity best = null; double bd = 56 * 56;
        for (Player p : level().players()) {
            if (p.isSpectator() || !p.isAlive() || !isHostileTo(p)) continue;
            double d = distanceToSqr(p);
            if (d < bd) { bd = d; best = p; }
        }
        if (best == null && owner != null) {
            Player o = level().getPlayerByUUID(owner);
            Vec3 c = o != null && o.distanceToSqr(this) < 900 ? o.position() : position();
            for (Monster m : level().getEntitiesOfClass(Monster.class, new AABB(c, c).inflate(16, 6, 16))) {
                double d = distanceToSqr(m);
                if (d < bd && hasLineOfSight(m)) { bd = d; best = m; }
            }
        }
        if (best == null && owner != null)
            for (net.minecraft.world.entity.Mob m : level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, getBoundingBox().inflate(48, 12, 48), x -> x.getTags().contains("indc_raider") && x.isAlive())) {
                double d = distanceToSqr(m);
                if (d < bd && hasLineOfSight(m)) { bd = d; best = m; }
            }
        if (best == null && tickCount % 20 == 0 && !net.indcomplex.underworld.Gang.is(this))   // insurgents are everybody's enemy
            for (var m : level().getEntitiesOfClass(net.indcomplex.crime.Insurgent.class, getBoundingBox().inflate(32, 10, 32), net.indcomplex.crime.Insurgent::menace)) {
                double d = distanceToSqr(m);
                if (d < bd && hasLineOfSight(m)) { bd = d; best = m; }
            }
        if (best != null) setTarget(best);
    }

    /** Tell this guard to defend its owner against whoever hurt them. */
    public void defend(LivingEntity attacker) {
        if (getTarget() == null && attacker != null && attacker.isAlive()) {
            if (attacker instanceof ServerPlayer p) provoke(p);
            else setTarget(attacker);
        }
    }

    // ------------------------------------------------------------------ shooting
    protected boolean spares(Entity e) { return false; }
    public void shoot(LivingEntity t) {
        if (!(level() instanceof ServerLevel sl)) return;
        int diff = SecConfig.difficulty();
        double spread = switch (diff) { case 0 -> 2.8; case 2 -> 0.7; default -> 1.4; } * spreadScale();
        float dmg = switch (diff) { case 0 -> 4f; case 2 -> 8f; default -> 6f; } * damageScale();
        Vec3 aim = new Vec3(t.getX(), t.getY() + t.getBbHeight() * 0.62, t.getZ());
        Vec3 eye = getEyePosition().add(aim.subtract(getEyePosition()).normalize().scale(0.5)).add(0, -0.15, 0);
        if (t.getDeltaMovement().horizontalDistanceSqr() > 0.01) spread *= 1.7;
        Vec3 dir = aim.subtract(eye).normalize();
        double sp = Math.toRadians(spread);
        dir = dir.add(random.nextGaussian() * sp, random.nextGaussian() * sp * 0.6, random.nextGaussian() * sp).normalize();
        Vec3 end = eye.add(dir.scale(64));
        BlockHitResult bh = sl.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(sl, this, eye, stop, new AABB(eye, stop).inflate(1.0),
                e -> e instanceof LivingEntity le && le != this && le.isAlive() && (!(le instanceof SecurityGuard) || le == t) && !e.isSpectator());
        if (eh != null && eh.getEntity() != t && (eh.getEntity() instanceof Player || Security.isCompanyNpc(eh.getEntity()) || spares(eh.getEntity()))) { net.indcomplex.rules.Rules.heldFire(this, eh.getEntity(), t); return; }
        if (eh != null) {
            stop = eh.getLocation();
            if (eh.getEntity() instanceof LivingEntity le) {
                le.hurt(net.indcomplex.core.DamageTypes.bullet(sl, this, this), dmg);
                le.invulnerableTime = 0;
                Vec3 kb = dir.scale(0.25);
                le.push(kb.x, 0.05, kb.z);
            }
        }
        // tracer + muzzle flash
        double len = stop.distanceTo(eye);
        DustParticleOptions tr = new DustParticleOptions(new Vector3f(1f, 0.88f, 0.45f), 0.7f);
        for (double d = 1.2; d < len; d += 1.1) {
            Vec3 pt = eye.add(dir.scale(d));
            sl.sendParticles(tr, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }
        sl.sendParticles(ParticleTypes.FLAME, eye.x + dir.x * .3, eye.y + dir.y * .3, eye.z + dir.z * .3, 2, .03, .03, .03, .01);
        sl.sendParticles(ParticleTypes.SMOKE, eye.x + dir.x * .4, eye.y + dir.y * .4, eye.z + dir.z * .4, 2, .05, .05, .05, .01);
        if (eh == null && bh.getType() == HitResult.Type.BLOCK)
            sl.sendParticles(ParticleTypes.CRIT, stop.x, stop.y, stop.z, 3, .1, .1, .1, .1);
        sl.playSound(null, getX(), getY(), getZ(), ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 2.2f, 0.95f + random.nextFloat() * 0.1f);
        swing(InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------ orders
    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (owner == null || (!owner.equals(p.getUUID()) && !net.indcomplex.property.CompanyLand.shared(level(), blockPosition(), owner, p.getUUID()))) return InteractionResult.PASS;
        ItemStack s = p.getItemInHand(hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (s.getItem() instanceof GuardRadioItem) {
            BlockPos a = GuardRadioItem.point(s, "a"), b = GuardRadioItem.point(s, "b");
            if (a != null && b != null) {
                patrolA = a; patrolB = b; patrolToB = true; entityData.set(MODE, PATROL); clearRestriction();
                GuardRadioItem.clear(s);
                p.displayClientMessage(Component.literal("Guard: patrolling A-B."), true);
            } else if (mode() == FOLLOW) {
                entityData.set(MODE, HOLD); postPos = blockPosition(); restrictTo(postPos, 12);
                p.displayClientMessage(Component.literal("Guard: holding this post."), true);
            } else {
                entityData.set(MODE, FOLLOW); clearRestriction();
                p.displayClientMessage(Component.literal("Guard: following you."), true);
            }
            return InteractionResult.CONSUME;
        }
        String m = mode() == FOLLOW ? "following you" : mode() == PATROL ? "patrolling" : "holding post";
        p.displayClientMessage(Component.literal("Ironclad guard (" + (int) getHealth() + "/40): " + m + ". Orders: guard radio."), true);
        return InteractionResult.CONSUME;
    }

    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (owner != null) t.putUUID("Owner", owner);
        t.putString("Post", post);
        t.putInt("Mode", mode());
        if (postPos != null) t.putLong("PostPos", postPos.asLong());
        if (patrolA != null) t.putLong("PA", patrolA.asLong());
        if (patrolB != null) t.putLong("PB", patrolB.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        post = t.getString("Post");
        entityData.set(MODE, t.getInt("Mode"));
        postPos = t.contains("PostPos") ? BlockPos.of(t.getLong("PostPos")) : null;
        patrolA = t.contains("PA") ? BlockPos.of(t.getLong("PA")) : null;
        patrolB = t.contains("PB") ? BlockPos.of(t.getLong("PB")) : null;
        if (postPos != null && mode() == HOLD) restrictTo(postPos, 14);
    }

    // ------------------------------------------------------------------ goals
    private class CombatGoal extends Goal {
        int strafeDir = 1, strafeTimer, losTicks, coverLeft;
        Vec3 cover;
        CombatGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { LivingEntity t = getTarget(); return t != null && t.isAlive(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { entityData.set(AIMING, true); setAggressive(true); shotCd = 12; burst = 0; }
        @Override public void stop() { entityData.set(AIMING, false); setAggressive(false); getNavigation().stop(); cover = null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            double d = distanceTo(t);
            boolean los = hasLineOfSight(t);
            getLookControl().setLookAt(t, 40, 40);
            losTicks = los ? losTicks + 1 : 0;
            if (cover != null) {
                if (--coverLeft <= 0) { cover = null; burst = 0; shotCd = 14; }
                else {
                    if (distanceToSqr(cover) > 2.0 && getNavigation().isDone()) getNavigation().moveTo(cover.x, cover.y, cover.z, 1.25);
                    return;
                }
            }
            if (d > 26 || !los) {
                if (tickCount % 10 == 0 || getNavigation().isDone()) getNavigation().moveTo(t, 1.15);
            } else if (d < 9) {
                Vec3 away = position().subtract(t.position()).normalize().scale(6).add(position());
                getNavigation().moveTo(away.x, away.y, away.z, 1.15);
            } else {
                if (--strafeTimer <= 0) { strafeDir = -strafeDir; strafeTimer = 20 + random.nextInt(30); }
                Vec3 fwd = t.position().subtract(position()).normalize();
                Vec3 side = new Vec3(-fwd.z, 0, fwd.x).scale(3.5 * strafeDir);
                Vec3 to = position().add(side);
                getNavigation().moveTo(to.x, to.y, to.z, 1.0);
            }
            if (los && losTicks > 12 && d < 46 && --shotCd <= 0) {
                shoot(t);
                burst++;
                shotCd = Math.max(2, Math.round((burst % 3 == 0 ? 22 + random.nextInt(14) : 9) * rateScale()));
                if (burst % 3 == 0 && (getHealth() < getMaxHealth() * 0.6f ? random.nextFloat() < 0.8f : random.nextFloat() < 0.35f)) {
                    cover = findCover(t);
                    if (cover != null) { coverLeft = 45 + random.nextInt(35); getNavigation().moveTo(cover.x, cover.y, cover.z, 1.3); }
                }
            }
        }

        Vec3 findCover(LivingEntity t) {
            Vec3 best = null; double bd = 1e9;
            Vec3 teye = t.getEyePosition();
            for (int i = 0; i < 18; i++) {
                int x = blockPosition().getX() + random.nextInt(15) - 7, z = blockPosition().getZ() + random.nextInt(15) - 7;
                for (int y = blockPosition().getY() + 2; y >= blockPosition().getY() - 2; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (level().getBlockState(p).isAir() && level().getBlockState(p.above()).isAir() && level().getBlockState(p.below()).isSolid()) {
                        Vec3 c = new Vec3(x + .5, y, z + .5);
                        BlockHitResult hit = level().clip(new ClipContext(c.add(0, 1.6, 0), teye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, SecurityGuard.this));
                        if (hit.getType() == HitResult.Type.BLOCK && c.distanceToSqr(position()) < bd) { bd = c.distanceToSqr(position()); best = c; }
                        break;
                    }
                }
            }
            return best;
        }
    }

    private class FollowOwnerGoal extends Goal {
        FollowOwnerGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        Player o() { return owner == null ? null : level().getPlayerByUUID(owner); }
        @Override public boolean canUse() { Player p = o(); return mode() == FOLLOW && p != null && distanceToSqr(p) > 36; }
        @Override public boolean canContinueToUse() { Player p = o(); return mode() == FOLLOW && p != null && distanceToSqr(p) > 9 && getTarget() == null; }
        @Override public void tick() {
            Player p = o();
            if (p == null) return;
            if (distanceToSqr(p) > 900) { teleportTo(p.getX(), p.getY(), p.getZ()); return; }
            if (tickCount % 8 == 0) getNavigation().moveTo(p, 1.15);
        }
    }

    private class PatrolGoal extends Goal {
        PatrolGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return mode() == PATROL && patrolA != null && patrolB != null && getTarget() == null; }
        @Override public void tick() {
            BlockPos g = patrolToB ? patrolB : patrolA;
            if (blockPosition().distSqr(g) < 4) patrolToB = !patrolToB;
            else if (getNavigation().isDone()) getNavigation().moveTo(g.getX() + .5, g.getY(), g.getZ() + .5, 0.6);
        }
    }

    private class ReturnToPostGoal extends Goal {
        ReturnToPostGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return mode() == HOLD && postPos != null && getTarget() == null && blockPosition().distSqr(postPos) > 14 * 14; }
        @Override public void start() { getNavigation().moveTo(postPos.getX() + .5, postPos.getY(), postPos.getZ() + .5, 0.9); }
        @Override public boolean canContinueToUse() { return !getNavigation().isDone() && getTarget() == null; }
    }
}
