/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Missile and rocket of jets and attack helicopters: flies straight with a rocket motor, or follows a locked aircraft (AirRules.Guide), explodes on contact. Never saved: after a restart it is gone. */
public class JetMissile extends Entity {
    private UUID owner;
    private int life;
    private float power = 3.6f;
    private int homingId = -1;
    public void setPower(float p) { power = p; }
    private double top = 3.2;
    /** Without a lock it still has to be faster than the jet it leaves. */
    public void fast(double speed) { top = Math.max(top, speed); }
    private net.indcomplex.aircombat.AirRules.Guide guide;   // 043 jets
    private int lostFor;
    /** Call after shoot: an aircraft is followed by the shared air rules, anything else as before. */
    public void setHoming(Entity e) {
        guide = net.indcomplex.aircombat.AirRules.guide(this, e, getDeltaMovement().lengthSqr() < 1e-6 ? getLookAngle() : getDeltaMovement());
        homingId = e == null || guide != null ? -1 : e.getId();
    }
    public net.indcomplex.aircombat.AirRules.Guide guide() { return guide; }
    @Override public boolean shouldBeSaved() { return false; }
    public JetMissile(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    public UUID owner() { return owner; }
    public void setOwner(LivingEntity e) { owner = e == null ? null : e.getUUID(); }
    public void shoot(Vec3 dir, double speed) {
        setDeltaMovement(dir.normalize().scale(speed));
        setYRot((float) (Math.atan2(-dir.x, dir.z) * 57.2958)); setXRot((float) -(Math.asin(dir.normalize().y) * 57.2958));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }

    @Override public void tick() {
        super.tick();
        life++;
        Vec3 v = getDeltaMovement();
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
            v = (life > 4 ? guide.steer(d, sp, net.indcomplex.aircombat.AirRules.TURN) : d).scale(sp);
            if (guide.lost() && ++lostFor > 40) { explode(shooter()); return; }   // flown past: it blows itself up
            Entity hit = life > 4 ? guide.caught(position(), position().add(v), net.indcomplex.aircombat.AirRules.FUZE) : null;
            if (hit != null) {
                Vec3 at = hit.getBoundingBox().getCenter();
                setPos(at.x, at.y, at.z);
                struck = hit;
                net.indcomplex.aircombat.AirRules.strike((ServerLevel) level(), this, owner, hit);
                explode(shooter());
                return;
            }
        } else if (!level().isClientSide && v.length() > top) v = v.normalize().scale(top);
        setDeltaMovement(v);
        setYRot((float) (Math.atan2(-v.x, v.z) * 57.2958));
        setXRot((float) -(Math.asin(v.normalize().y) * 57.2958));
        if (!level().isClientSide) {
            Entity own = shooter();
            if (!((ServerLevel) level()).isPositionEntityTicking(net.minecraft.core.BlockPos.containing(getX() + v.x, getY(), getZ() + v.z))) { discard(); return; }   // it would hang there
            HitResult hr = ProjectileUtil.getHitResultOnMoveVector(this, e -> e.isPickable() && !e.isSpectator() && e != own
                    && !mine(own, e) && life > 3);
            if (hr.getType() != HitResult.Type.MISS) { Vec3 p = net.indcomplex.core.Dmg.off(hr, 0.4); setPos(p.x, p.y, p.z);
                if (guide != null && hr instanceof net.minecraft.world.phys.EntityHitResult eh && net.indcomplex.core.Dmg.root(eh.getEntity()).getId() == guide.target) {   // nose, tail or wing of the target: a full hit too
                    struck = net.indcomplex.core.Dmg.root(eh.getEntity());
                    net.indcomplex.aircombat.AirRules.strike((ServerLevel) level(), this, owner, struck);
                }
                explode(own); return; }
            if (life > 160) { explode(own); return; }
        } else {
            for (int i = 0; i < 2; i++) level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.5 * i, getY() - v.y * 0.5 * i, getZ() - v.z * 0.5 * i, 0, 0.01, 0);
            level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.2, getY() - v.y * 0.2, getZ() - v.z * 0.2, 0, 0, 0);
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
        Entity r = net.indcomplex.core.Dmg.root(e);
        return r == carrier || r instanceof net.indcomplex.aircombat.FlareEntity || own != null && r.getRootVehicle() == own.getRootVehicle() || net.indcomplex.aircombat.AirRules.friend(own, r)
                || guide != null && (guide.dud || guide.fooled()) && r.getId() == guide.target;
    }

    private void explode(Entity own) {
        if (!(level() instanceof ServerLevel sl)) return;
        boolean blocks = Vehicles.blockDamage() && !Hooks.protectedArea.is(sl, blockPosition());
        sl.explode(own, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, own), net.indcomplex.aircombat.AirRules.safe(sl, own, struck),
                getX(), getY(), getZ(), guide != null ? Math.min(power, 2.4f) : power, false, blocks ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        discard();
    }
}
