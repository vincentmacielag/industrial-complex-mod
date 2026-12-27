/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.aircombat.AirRules;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;

/** Missile and rocket of jets, attack helicopters, and IFV/SHORAD ground vehicles: flies straight, follows locked aircraft (AirRules.Guide), or flies as a locked/wire-guided ATGM. Never saved. */
public class JetMissile extends Entity {
    private static final EntityDataAccessor<Boolean> IS_ATGM = SynchedEntityData.defineId(JetMissile.class, EntityDataSerializers.BOOLEAN);
    private UUID owner;
    private int life;
    private float power = 3.6f;
    private int homingId = -1;
    private boolean atgm, wireGuided;
    private float directDamage;
    public void setPower(float p) { power = p; }
    private double top = 3.2;
    /** Without a lock it still has to be faster than the jet it leaves. */
    public void fast(double speed) { top = Math.max(top, speed); }
    private AirRules.Guide guide;   // 043 jets
    private int lostFor;

    public boolean isAtgm() { return entityData.get(IS_ATGM); }

    /** Configure this missile as a ground-launched TOW / ATGM anti-tank guided missile (defaults to SACLOS wire-guided until setAtgmTarget is called). */
    public void configureAtgm(float directDmg, float blastPower, LivingEntity gunner) {
        this.atgm = true;
        this.wireGuided = true;
        this.directDamage = directDmg;
        this.power = blastPower;
        this.top = 2.05;
        entityData.set(IS_ATGM, true);
        setOwner(gunner);
    }

    /** Lock an ATGM onto a ground/naval/air target (falls back to wire-guidance if the target dies mid-flight). */
    public void setAtgmTarget(Entity e) {
        if (e == null) return;
        this.homingId = Dmg.root(e).getId();
        this.wireGuided = false;
    }

    /** Call after shoot: an aircraft is followed by the shared air rules, anything else as before. */
    public void setHoming(Entity e) {
        guide = AirRules.guide(this, e, getDeltaMovement().lengthSqr() < 1e-6 ? getLookAngle() : getDeltaMovement());
        homingId = e == null || guide != null ? -1 : e.getId();
    }
    public AirRules.Guide guide() { return guide; }
    @Override public boolean shouldBeSaved() { return false; }
    public JetMissile(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    public UUID owner() { return owner; }
    public void setOwner(LivingEntity e) { owner = e == null ? null : e.getUUID(); }
    public void shoot(Vec3 dir, double speed) {
        setDeltaMovement(dir.normalize().scale(speed));
        setYRot((float) (Math.atan2(-dir.x, dir.z) * 57.2958)); setXRot((float) -(Math.asin(dir.normalize().y) * 57.2958));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(IS_ATGM, false); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }

    /** SACLOS wire-guidance aim point along the gunner's current crosshair. */
    private Vec3 wireAimPoint(ServerLevel sl, LivingEntity gunner) {
        Vec3 eye = gunner.getEyePosition();
        Vec3 look = gunner.getLookAngle().normalize();
        Vec3 far = AirRules.loaded(sl, eye, eye.add(look.scale(180.0)));
        BlockHitResult bh = sl.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(gunner, eye, end, new AABB(eye, end).inflate(1.5),
                e -> e.isPickable() && !e.isSpectator() && e != this && e != gunner && !mine(gunner, e), 180.0 * 180.0);
        if (eh != null) return eh.getEntity().getBoundingBox().getCenter();
        return end;
    }

    @Override public void tick() {
        super.tick();
        life++;
        Vec3 v = getDeltaMovement();
        if (atgm) {
            double sp = Math.min(top, Math.max(1.25, v.length() + (life > 2 && life <= 130 ? 0.08 : 0.0)));
            Vec3 dir = v.lengthSqr() > 1e-6 ? v.normalize() : getLookAngle();
            if (!level().isClientSide) {
                ServerLevel sl = (ServerLevel) level();
                if (homingId >= 0 && life > 2) {
                    Entity tg = sl.getEntity(homingId);
                    if (tg != null && tg.isAlive()) {
                        double leadTicks = Math.min(10.0, position().distanceTo(tg.position()) / Math.max(0.5, sp));
                        Vec3 aim = tg.getBoundingBox().getCenter().add(tg.getDeltaMovement().scale(leadTicks * 0.6));
                        Vec3 to = aim.subtract(position());
                        if (to.lengthSqr() > 0.25) {
                            dir = dir.scale(0.76).add(to.normalize().scale(0.24)).normalize();
                        }
                    } else {
                        homingId = -1;
                        wireGuided = true;
                    }
                } else if (wireGuided && life > 2 && life <= 135) {
                    Entity own = shooter();
                    if (own instanceof LivingEntity le && le.isAlive() && (carrier == null || le.getVehicle() == carrier)) {
                        Vec3 aim = wireAimPoint(sl, le);
                        Vec3 to = aim.subtract(position());
                        if (to.lengthSqr() > 4.0) {
                            Vec3 want = to.normalize();
                            if (want.dot(dir) > 0.25) {
                                dir = dir.scale(0.82).add(want.scale(0.18)).normalize();
                            }
                        }
                    }
                }
                v = dir.scale(sp);
                if (life > 130) v = v.add(0, -0.025, 0);   // rocket motor burnout
            }
        } else {
            if (life > 4) v = v.scale(1.012).add(0, -0.004, 0);
            if (homingId >= 0 && life > 6 && !level().isClientSide) {
                Entity tg = level().getEntity(homingId);
                if (tg != null && tg.isAlive()) {
                    Vec3 want = tg.position().add(0, tg.getBbHeight() * 0.5, 0).subtract(position()).normalize();
                    double sp = v.length();
                    v = v.normalize().scale(0.86).add(want.scale(0.14)).normalize().scale(sp);
                }
            }
            if (guide != null && !level().isClientSide) {
                double sp = Math.min(5.2, v.length() + 0.12);
                Vec3 d = v.normalize();
                v = (life > 4 ? guide.steer(d, sp, AirRules.TURN) : d).scale(sp);
                if (guide.lost() && ++lostFor > 40) { explode(shooter()); return; }   // flown past: it blows itself up
                Entity hit = life > 4 ? guide.caught(position(), position().add(v), AirRules.FUZE) : null;
                if (hit != null) {
                    Vec3 at = hit.getBoundingBox().getCenter();
                    setPos(at.x, at.y, at.z);
                    struck = hit;
                    AirRules.strike((ServerLevel) level(), this, owner, hit);
                    explode(shooter());
                    return;
                }
            } else if (!level().isClientSide && v.length() > top) v = v.normalize().scale(top);
        }
        setDeltaMovement(v);
        if (v.lengthSqr() > 1e-6) {
            setYRot((float) (Math.atan2(-v.x, v.z) * 57.2958));
            setXRot((float) -(Math.asin(v.normalize().y) * 57.2958));
        }
        if (!level().isClientSide) {
            ServerLevel sl = (ServerLevel) level();
            Entity own = shooter();
            if (!sl.isPositionEntityTicking(BlockPos.containing(getX() + v.x, getY(), getZ() + v.z))) { discard(); return; }   // it would hang there
            int minLife = atgm ? 1 : 3;
            HitResult hr = ProjectileUtil.getHitResultOnMoveVector(this, e -> e.isPickable() && !e.isSpectator() && e != own
                    && !mine(own, e) && life > minLife);
            if (hr.getType() != HitResult.Type.MISS) {
                Vec3 p = Dmg.off(hr, 0.4);
                setPos(p.x, p.y, p.z);
                if (atgm && hr instanceof EntityHitResult eh) {
                    Entity hitRoot = Dmg.root(eh.getEntity());
                    if (!Hooks.protectedArea.is(sl, hitRoot.blockPosition()) && !AirRules.friend(own, hitRoot)) {
                        float dmg = directDamage > 0 ? directDamage : 75f;
                        if (hitRoot instanceof Apc) dmg *= 2.0f;   // shaped-charge HEAT penetration vs APC armor
                        hitRoot.hurt(sl.damageSources().explosion(this, own), dmg);
                        if (hitRoot instanceof LivingEntity le) le.invulnerableTime = 0;
                        struck = hitRoot;
                    }
                } else if (guide != null && hr instanceof EntityHitResult eh && Dmg.root(eh.getEntity()).getId() == guide.target) {   // nose, tail or wing of the target: a full hit too
                    struck = Dmg.root(eh.getEntity());
                    AirRules.strike(sl, this, owner, struck);
                }
                explode(own);
                return;
            }
            if (life > 160) { explode(own); return; }
        } else {
            if (isAtgm()) {
                DustParticleOptions flare = new DustParticleOptions(new Vector3f(1.0f, 0.68f, 0.16f), 1.35f);
                for (int i = 0; i < 3; i++) {
                    double t = i / 3.0;
                    double px = getX() - v.x * t, py = getY() - v.y * t, pz = getZ() - v.z * t;
                    level().addParticle(ParticleTypes.SMOKE, px, py, pz, 0, 0.015, 0);
                    level().addParticle(flare, px, py, pz, 0, 0, 0);
                }
                level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.25, getY() - v.y * 0.25, getZ() - v.z * 0.25, 0, 0, 0);
                if (life % 2 == 0) level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX() - v.x * 0.5, getY() - v.y * 0.5, getZ() - v.z * 0.5, 0, 0.01, 0);
            } else {
                for (int i = 0; i < 2; i++) level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.5 * i, getY() - v.y * 0.5 * i, getZ() - v.z * 0.5 * i, 0, 0.01, 0);
                level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.2, getY() - v.y * 0.2, getZ() - v.z * 0.2, 0, 0, 0);
            }
        }
        if (!level().isClientSide) setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
    }

    private Entity struck, carrier;
    /** The aircraft it hit, for checks. */
    public Entity struck() { return struck; }
    private Entity shooter() { return owner != null && level() instanceof ServerLevel sl ? sl.getEntity(owner) : null; }
    /** The craft that carries it: an AI pilot has no player to know it by. */
    public void setCarrier(Entity e) { carrier = e; }
    private boolean mine(Entity own, Entity e) {
        Entity r = Dmg.root(e);
        return r == carrier || r instanceof net.indcomplex.aircombat.FlareEntity || own != null && r.getRootVehicle() == own.getRootVehicle() || AirRules.friend(own, r)
                || guide != null && (guide.dud || guide.fooled()) && r.getId() == guide.target;
    }

    private void explode(Entity own) {
        if (!(level() instanceof ServerLevel sl)) return;
        if (atgm) {
            boolean canCrater = own instanceof Player pl
                    && !Hooks.protectedArea.is(sl, blockPosition())
                    && Hooks.canBuild.can(pl, blockPosition());
            ExplosionDamageCalculator base = AirRules.safe(sl, own, struck);
            ExplosionDamageCalculator calc = new ExplosionDamageCalculator() {
                @Override public Optional<Float> getBlockExplosionResistance(Explosion x, BlockGetter g, BlockPos b, BlockState s, FluidState f) {
                    if (g instanceof Level lv) {
                        if (Hooks.protectedArea.is(lv, b)) return Optional.of(3600000f);
                        if (own instanceof Player pl && !Hooks.canBuild.can(pl, b)) return Optional.of(3600000f);
                        if (lv.getBlockEntity(b) != null) return Optional.of(3600000f);
                        float hard = s.getDestroySpeed(lv, b);
                        if (hard < 0f || hard > 6.0f) return Optional.of(3600000f);
                    }
                    return base.getBlockExplosionResistance(x, g, b, s, f);
                }
                @Override public boolean shouldBlockExplode(Explosion x, BlockGetter g, BlockPos b, BlockState s, float p) {
                    if (g instanceof Level lv) {
                        if (Hooks.protectedArea.is(lv, b)) return false;
                        if (own instanceof Player pl && !Hooks.canBuild.can(pl, b)) return false;
                        if (lv.getBlockEntity(b) != null) return false;
                        float hard = s.getDestroySpeed(lv, b);
                        if (hard < 0f || hard > 6.0f) return false;
                    }
                    return base.shouldBlockExplode(x, g, b, s, p);
                }
                @Override public boolean shouldDamageEntity(Explosion x, Entity e) { return base.shouldDamageEntity(x, e); }
                @Override public float getEntityDamageAmount(Explosion x, Entity e) { return base.getEntityDamageAmount(x, e); }
                @Override public float getKnockbackMultiplier(Entity e) { return base.getKnockbackMultiplier(e); }
            };
            sl.explode(own, Explosion.getDefaultDamageSource(sl, own), calc,
                    getX(), getY(), getZ(), power, false,
                    canCrater ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.FLASH, getX(), getY() + 0.2, getZ(), 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.3, getZ(), 28, 0.9, 0.6, 0.9, 0.18);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.6, getZ(), 24, 1.3, 0.8, 1.3, 0.06);
            sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.0f, 0.95f);
            discard();
            return;
        }
        boolean blocks = Vehicles.blockDamage() && !Hooks.protectedArea.is(sl, blockPosition());
        sl.explode(own, Explosion.getDefaultDamageSource(sl, own), AirRules.safe(sl, own, struck),
                getX(), getY(), getZ(), guide != null ? Math.min(power, 2.4f) : power, false, blocks ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        discard();
    }
}
