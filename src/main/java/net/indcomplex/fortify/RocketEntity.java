/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fortify;

import net.indcomplex.core.Dmg;
import net.indcomplex.core.ModSounds;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;

/** Recoilless HEAT shell, wire-guided TOW and fire-and-forget Spike. Never breaks blocks. Not saved. */
public class RocketEntity extends Entity {
    @Nullable private Emplaced from;
    @Nullable private Entity shooter, target;
    @Nullable private ServerPlayer guide;
    private Gun gun = Gun.RECOILLESS;
    private int life;

    public RocketEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }

    static void launch(ServerLevel sl, Emplaced from, @Nullable Entity shooter, @Nullable ServerPlayer guide, @Nullable Entity target, Vec3 at, Vec3 dir) {
        RocketEntity r = new RocketEntity(Fortify.ROCKET.get(), sl);
        r.from = from; r.gun = from.gun(); r.shooter = shooter; r.guide = guide; r.target = target;
        r.setPos(at.x, at.y, at.z);
        r.setDeltaMovement(dir.scale(r.speed()));
        r.orient(r.getDeltaMovement());
        r.yRotO = r.getYRot(); r.xRotO = r.getXRot();
        sl.addFreshEntity(r);
    }

    private double speed() { return gun == Gun.RECOILLESS ? 3.5 : gun == Gun.TOW ? 2.0 : 2.2; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 256 * 256; }

    private void orient(Vec3 v) {
        setYRot((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
        setXRot((float) -Math.toDegrees(Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z))));
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) {
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY(), getZ(), 0, 0, 0);
            level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        if (from == null || ++life > 200) { discard(); return; }
        Vec3 v = getDeltaMovement();
        if (gun == Gun.RECOILLESS) v = v.add(0, -0.012, 0);
        else {
            Vec3 aim = aimPoint();
            if (aim != null && life > 3) v = v.normalize().scale(0.65).add(aim.subtract(position()).normalize().scale(0.35)).normalize().scale(speed());
        }
        setDeltaMovement(v);
        orient(v);
        Vec3 a = position(), b = a.add(v);
        HitResult bh = sl.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (bh.getType() != HitResult.Type.MISS) b = bh.getLocation();
        Entity hit = null; Vec3 at = null; double best = 1e18;
        for (Entity e : sl.getEntities(this, getBoundingBox().expandTowards(v).inflate(2.0), x -> x.isPickable() && !x.isSpectator() && x != shooter && !from.friendly(x))) {
            Optional<Vec3> c = e.getBoundingBox().inflate(0.3).clip(a, b);
            if (e.getBoundingBox().inflate(0.3).contains(a)) c = Optional.of(a);
            if (c.isPresent() && a.distanceToSqr(c.get()) < best) { best = a.distanceToSqr(c.get()); hit = e; at = c.get(); }
        }
        if (hit == null && target != null && target.isAlive() && Emplaced.center(target).distanceToSqr(a) < 4) { hit = target; at = a; }
        if (hit != null) { boom(sl, hit, at); return; }
        if (bh.getType() != HitResult.Type.MISS) { boom(sl, null, Dmg.off(bh, 0.4)); return; }
        setPos(b.x, b.y, b.z);
    }

    /** TOW with a player follows the sight line; otherwise home on the target (Spike climbs and dives on top). */
    @Nullable private Vec3 aimPoint() {
        if (gun == Gun.TOW && guide != null) {
            if (!guide.isAlive() || guide.getVehicle() != from) return null;        // wire cut: flies straight on
            Vec3 eye = guide.getEyePosition();
            return eye.add(guide.getLookAngle().scale(eye.distanceTo(position()) + 12));
        }
        if (target == null || !target.isAlive() || target.isRemoved()) return null;
        Vec3 c = Emplaced.center(target);
        if (gun == Gun.SPIKE) {
            double h = Math.hypot(c.x - getX(), c.z - getZ());
            if (h > 14) c = c.add(0, Math.min(22, h * 0.35), 0);
        }
        return c;
    }

    private void boom(ServerLevel sl, @Nullable Entity hit, Vec3 at) {
        Entity cause = shooter;
        DamageSource src = sl.damageSources().explosion(this, cause);
        Entity root = hit == null ? null : Dmg.root(hit);
        if (root != null) {
            float hp = health(root);
            float eff = gun.damage;
            if (root instanceof VehicleBase v) v.hurt(src, eff / Math.max(0.1f, v.armor()));
            else root.hurt(src, eff * 0.3f);
            Fortify.log("hit {} -> {} hp {} -> {}", gun.kind, EntityType.getKey(root.getType()), hp, health(root));
        } else Fortify.log("miss {} impact at {}", gun.kind, net.minecraft.core.BlockPos.containing(at).toShortString());
        final Emplaced gunEnt = from;
        final Dmg.Tracker dt = new Dmg.Tracker(guide != null, shooter);
        ExplosionDamageCalculator calc = new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion ex, Entity e) {
                return Dmg.root(e) != root && !gunEnt.friendly(e) && dt.once(e);       // the struck vehicle already took the jet
            }
            @Override public float getEntityDamageAmount(Explosion ex, Entity e) { return dt.amount(ex, e, super.getEntityDamageAmount(ex, e)); }
        };
        sl.explode(this, src, calc, at.x, at.y, at.z, gun == Gun.RECOILLESS ? 2.8f : 2.4f, false, Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 16, 1.0, 0.7, 1.0, 0.05);
        sl.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.NEUTRAL, 2.0f, 1.1f);
        discard();
    }

    private static float health(Entity e) {
        return e instanceof VehicleBase v ? v.health() : e instanceof LivingEntity l ? l.getHealth() : 0;
    }
}
