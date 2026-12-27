/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.law;

import net.indcomplex.core.Hooks;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Police officer: patrol (taser + baton), desk officer (station front desk), SWAT (rifle). Non-lethal below 5 stars; arrests instead of killing. */
public class PoliceOfficer extends PathfinderMob {
    private int cuff;
    public static final int PATROL = 0, DESK = 1, SWAT = 2;
    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(PoliceOfficer.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(PoliceOfficer.class, EntityDataSerializers.BOOLEAN);
    private UUID target;
    private net.minecraft.world.phys.Vec3 lastKnown, searchAt; private long nextSearch;
    private long nextTase, nextHit, nextShot, lastLost;
    /** players who hurt this officer recently (so even a 0-star player gets fought back) */
    private final Map<UUID, Long> provoked = new HashMap<>();
    int carId = -1;

    public PoliceOfficer(EntityType<? extends PathfinderMob> t, Level l) {
        super(t, l);
        addTag(Law.POLICE_TAG);
        setPersistenceRequired();
    }
    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 6).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.FOLLOW_RANGE, 56).add(Attributes.KNOCKBACK_RESISTANCE, 0.3).add(Attributes.ATTACK_DAMAGE, 3);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(ROLE, PATROL); b.define(AIMING, false); }
    public int role() { return entityData.get(ROLE); }
    public boolean isAiming() { return entityData.get(AIMING); }
    public void setRole(int r) {
        entityData.set(ROLE, r);
        setItemSlot(EquipmentSlot.MAINHAND, r == SWAT ? new ItemStack(SecItems.GUARD_RIFLE.get()) : r == DESK ? ItemStack.EMPTY : new ItemStack(LawItems.TASER.get()));
        setItemSlot(EquipmentSlot.OFFHAND, r == PATROL ? new ItemStack(LawItems.BATON.get()) : ItemStack.EMPTY);
        if (r == SWAT) { getAttribute(Attributes.MAX_HEALTH).setBaseValue(44); getAttribute(Attributes.ARMOR).setBaseValue(12); setHealth(44); }
        if (r == DESK) setCustomName(net.minecraft.network.chat.Component.literal("Desk Officer"));
        setCustomNameVisible(false);
    }
    public static PoliceOfficer spawn(ServerLevel l, double x, double y, double z, int role) {
        PoliceOfficer o = LawEntities.OFFICER.get().create(l);
        if (o == null) return null;
        o.moveTo(x, y, z, l.random.nextFloat() * 360f, 0);
        o.setRole(role);
        l.addFreshEntity(o);
        return o;
    }
    @Override public void onAddedToLevel() { super.onAddedToLevel(); Law.UNITS.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); Law.UNITS.remove(this); }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override public boolean canPickUpLoot() { return false; }

    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.putInt("role", role()); }
    @Override public void readAdditionalSaveData(CompoundTag t) { super.readAdditionalSaveData(t); setRole(t.getInt("role")); }

    @Override public InteractionResult mobInteract(Player p, InteractionHand h) {
        if (role() == DESK && p instanceof ServerPlayer sp) { LawNet.openDesk(sp, this); return InteractionResult.SUCCESS; }
        return role() == DESK ? InteractionResult.sidedSuccess(level().isClientSide) : InteractionResult.PASS;
    }

    @Override public boolean hurt(DamageSource src, float amt) {
        if (level() instanceof ServerLevel sl && src.getEntity() instanceof ServerPlayer p && !Arrest.isJailed(p) && (Wanted.level(p) >= 2 || !net.indcomplex.security.CrimeVictim.stray(this, p))) {
            if (Wanted.level(p) < 2) Wanted.raise(p, 2, 0, "you hit a police officer");
            provoked.put(p.getUUID(), sl.getGameTime() + 1200);
            if (target == null) target = p.getUUID();
        }
        return super.hurt(src, amt);
    }
    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel && src.getEntity() instanceof ServerPlayer p) Wanted.raise(p, 4, 0, "you killed a police officer");
        super.die(src);
    }

    private void chase(ServerLevel sl, ServerPlayer p, boolean los, long gt, double speed) {
        boolean known = los || gt - Law.SEEN.getOrDefault(p.getUUID(), -9999L) < 40;
        if (known || lastKnown == null) { lastKnown = p.position(); searchAt = null; getNavigation().moveTo(p, speed); return; }
        if (searchAt == null && distanceToSqr(lastKnown) > 3 * 3) { if (tickCount % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(lastKnown.x, lastKnown.y, lastKnown.z, speed); return; }
        if (searchAt == null || getNavigation().isDone() || gt >= nextSearch) {
            double a = random.nextDouble() * Math.PI * 2, r = 4 + random.nextDouble() * 10;
            searchAt = lastKnown.add(Math.cos(a) * r, 0, Math.sin(a) * r); nextSearch = gt + 100;
            getNavigation().moveTo(searchAt.x, searchAt.y, searchAt.z, 0.85);
        }
    }

    private ServerPlayer pickTarget(ServerLevel sl, long gt) {
        if (target != null) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(target);
            if (p != null && p.level() == sl && p.isAlive() && !Arrest.isJailed(p) && !p.isCreative() && !p.isSpectator() && distanceToSqr(p) < 90 * 90
                    && (Wanted.level(p) >= 3 || provoked.getOrDefault(p.getUUID(), 0L) > gt)) return p;
            target = null;
        }
        ServerPlayer best = null; double bd = 56 * 56;
        for (ServerPlayer p : sl.players()) {
            if (p.isCreative() || p.isSpectator() || Arrest.isJailed(p)) continue;
            if (Wanted.level(p) < 3 && provoked.getOrDefault(p.getUUID(), 0L) <= gt) continue;
            double d = distanceToSqr(p);
            if (d < bd) { bd = d; best = p; }
        }
        if (best != null) target = best.getUUID();
        return best;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl)) return;
        long gt = sl.getGameTime();
        int role = role();
        if (role == DESK) {
            Player near = sl.getNearestPlayer(this, 6);
            if (near != null) getLookControl().setLookAt(near, 30, 30);
            getNavigation().stop();
            return;
        }
        if (tickCount % 5 != 0 && target == null) return;
        ServerPlayer p = (tickCount % 4 == 0 || target == null) ? pickTarget(sl, gt) : (target == null ? null : sl.getServer().getPlayerList().getPlayer(target));
        if (p == null || !p.isAlive()) {
            entityData.set(AIMING, fightCrooks(sl, gt));
            if (tickCount % 200 == 0 && sl.getNearestPlayer(this, 130) == null) discard();
            return;
        }
        double d2 = distanceToSqr(p);
        boolean los = hasLineOfSight(p);
        if (los) Law.SEEN.put(p.getUUID(), gt);
        if (los) getLookControl().setLookAt(p, 40, 40);
        boolean tased = Law.isTased(p);
        if (tased) {
            getNavigation().moveTo(p, 1.25);
            if (d2 < 2.6 * 2.6) {
                if (cuff++ % 10 == 0) p.displayClientMessage(net.minecraft.network.chat.Component.literal("BEING CUFFED!").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD), true);
                if (cuff >= 30) { cuff = 0; Arrest.bust(p, this); }
                return;
            }
            cuff = 0;
            entityData.set(AIMING, false);
            return;
        }
        if (role == SWAT && Wanted.level(p) >= 5) {
            entityData.set(AIMING, los && d2 < 40 * 40);
            if (los && d2 < 38 * 38 && gt >= nextShot) { shootRifle(sl, p); nextShot = gt + 8 + random.nextInt(8); }
            if (!los || d2 > 14 * 14) chase(sl, p, los, gt, 1.2); else getNavigation().stop();
            return;
        }
        entityData.set(AIMING, los && d2 < 10 * 10 && gt >= nextTase);
        if (los && d2 > 2.5 * 2.5 && d2 < 9 * 9 && gt >= nextTase) {
            shootTaser(sl, p);
            nextTase = gt + 160;
        }
        chase(sl, p, los, gt, 1.12);
        if (d2 < 2.4 * 2.4 && gt >= nextHit) {
            swing(InteractionHand.MAIN_HAND);
            sl.playSound(null, blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.8f, 1.1f);
            Law.hit(p, this, 3f, false);
            nextHit = gt + 24;
        }
    }

    private net.indcomplex.crime.Insurgent crook;
    /** Nobody to arrest: shoot insurgents in sight. */
    private boolean fightCrooks(ServerLevel sl, long gt) {
        if (crook == null || !crook.isAlive() || distanceToSqr(crook) > 40 * 40) {
            crook = null;
            if (tickCount % 20 != 0) return false;
            for (var i : sl.getEntitiesOfClass(net.indcomplex.crime.Insurgent.class, getBoundingBox().inflate(28, 10, 28), net.indcomplex.crime.Insurgent::menace))
                if (hasLineOfSight(i) && (crook == null || distanceToSqr(i) < distanceToSqr(crook))) crook = i;
            if (crook == null) return false;
        }
        boolean los = hasLineOfSight(crook);
        getLookControl().setLookAt(crook, 40, 40);
        if (!los || distanceToSqr(crook) > 16 * 16) getNavigation().moveTo(crook, 1.1); else getNavigation().stop();
        if (los && gt >= nextShot) {
            nextShot = gt + 20;
            beam(sl, getEyePosition(), crook.position().add(0, 1.1, 0), new Vector3f(1f, 0.85f, 0.3f));
            sl.playSound(null, blockPosition(), SoundEvents.DISPENSER_LAUNCH, SoundSource.HOSTILE, 1.0f, 1.9f);
            crook.hurt(sl.damageSources().mobAttack(this), 4f);
        }
        return true;
    }

    private void shootTaser(ServerLevel sl, ServerPlayer p) {
        Vec3 from = getEyePosition().add(getLookAngle().scale(0.5)), to = p.position().add(0, 1.0, 0);
        beam(sl, from, to, new Vector3f(0.4f, 0.7f, 1f));
        swing(InteractionHand.MAIN_HAND);
        double dd = distanceTo(p);
        if (random.nextFloat() < (dd < 4.5 ? 0.7f : dd < 6.5 ? 0.5f : 0.3f)) Law.tase(p, this);
        else sl.playSound(null, blockPosition(), LawSounds.TASER.get(), SoundSource.HOSTILE, 0.8f, 1.4f);
    }
    private void shootRifle(ServerLevel sl, ServerPlayer p) {
        Vec3 from = getEyePosition(), to = p.position().add(0, 1.1, 0).add((random.nextDouble() - .5) * 1.4, (random.nextDouble() - .5) * 0.8, (random.nextDouble() - .5) * 1.4);
        beam(sl, from, to, new Vector3f(1f, 0.85f, 0.3f));
        sl.playSound(null, blockPosition(), SoundEvents.DISPENSER_LAUNCH, SoundSource.HOSTILE, 1.0f, 1.9f);
        if (to.distanceTo(p.position().add(0, 1.0, 0)) < 0.9) Law.hit(p, this, 4.5f, true);
    }
    static void beam(ServerLevel sl, Vec3 a, Vec3 b, Vector3f col) {
        Vec3 d = b.subtract(a); int n = (int) Math.min(24, d.length() * 1.5);
        for (int i = 0; i <= n; i++) { Vec3 q = a.add(d.scale(i / (double) Math.max(1, n))); sl.sendParticles(new DustParticleOptions(col, 0.7f), q.x, q.y, q.z, 1, 0, 0, 0, 0); }
    }
}
