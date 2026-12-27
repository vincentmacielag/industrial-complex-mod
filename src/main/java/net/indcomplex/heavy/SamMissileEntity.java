/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.heavy;

import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.defense.DefConfig;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public class SamMissileEntity extends Entity {
    public static final float POWER = 1.8f, AIR_DAMAGE = 300f;
    private UUID owner;
    private int target = -1, age;
    private net.indcomplex.aircombat.AirRules.Guide guide;

    private int lostFor;
    /** The entity it hit, for checks. */
    public Entity struck;

    public SamMissileEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }

    public void launch(Vec3 pos, Vec3 dir, UUID owner, int target) {
        this.owner = owner; this.target = target;
        setPos(pos);
        setDeltaMovement(dir.normalize().scale(0.6));
        face(getDeltaMovement());
    }
    private void face(Vec3 d) {
        if (d.lengthSqr() < 1e-6) return;
        setYRot((float) (Mth.atan2(-d.x, d.z) * 180 / Math.PI));
        setXRot((float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * 180 / Math.PI));
        yRotO = getYRot(); xRotO = getXRot();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override public void tick() {
        super.tick();
        age++;
        Vec3 old = position();
        if (level().isClientSide) {
            Vec3 moved = old.subtract(xo, yo, zo);
            if (moved.lengthSqr() > 0.01) face(moved);
            Vec3 d = moved.lengthSqr() > 0.01 ? moved.normalize() : getDeltaMovement().normalize();
            for (int i = 0; i < 3; i++) level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, old.x - d.x * (0.5 + i * 0.7), old.y - d.y * (0.5 + i * 0.7), old.z - d.z * (0.5 + i * 0.7), 0, 0.005, 0);
            level().addParticle(ParticleTypes.FLAME, true, old.x - d.x, old.y - d.y, old.z - d.z, -d.x * 0.1, -d.y * 0.1, -d.z * 0.1);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        Vec3 vel = getDeltaMovement();
        Vec3 dir = vel.normalize();
        Entity tgt = target >= 0 ? sl.getEntity(target) : null;
        if (tgt != null && !tgt.isAlive()) tgt = null;
        double speed = Math.min(4.8, 0.6 + age * 0.12);
        if (tgt != null && age >= 5) {
            if (guide == null) guide = net.indcomplex.aircombat.AirRules.guide(this, tgt, dir);   // 043 jets: the same rules as a jet's missile
            Vec3 want = tgt.getBoundingBox().getCenter().subtract(old).normalize();
            dir = guide != null ? guide.steer(dir, speed, 9) : dir.scale(0.72).add(want.scale(0.28)).normalize();
        }
        vel = dir.scale(speed);
        setDeltaMovement(vel);
        Vec3 next = old.add(vel);
        face(vel);
        if (tgt != null && age >= 5 && (guide != null ? guide.caught(old, next, 2.5) != null : tgt.getBoundingBox().inflate(2.5).contains(next))) { detonate(tgt.getBoundingBox().getCenter(), tgt); return; }   // proximity fuze
        HitResult hit = sl.clip(new ClipContext(old, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation();
        UUID own = owner;
        for (Entity e : sl.getEntities(this, new AABB(old, end).inflate(0.8), x -> x.isAlive() && x.isPickable() && !(age < 12 && x.getUUID().equals(own)) && !(x instanceof SamMissileEntity) && !(guide != null && (guide.dud || guide.fooled()) && Dmg.root(x).getId() == target))) {
            detonate(e.position().add(0, e.getBbHeight() / 2, 0), e); return;
        }
        if (hit.getType() != HitResult.Type.MISS) { detonate(Dmg.off(hit, 0.4), null); return; }
        if (!sl.isPositionEntityTicking(BlockPos.containing(next))) { discard(); return; }   // 043 jets: it would hang there
        if (age > 220 || guide != null && guide.lost() && ++lostFor > 40 || next.y < sl.getMinBuildHeight()) { detonate(next, null); return; }
        setPos(next);
    }

    private void detonate(Vec3 at, Entity hit) {
        struck = hit;
        ServerLevel sl = (ServerLevel) level();
        UUID own = owner;
        net.minecraft.world.entity.player.Player shooter = own == null ? null : sl.getPlayerByUUID(own);
        if (hit != null && Dmg.root(hit) instanceof VehicleBase vb) vb.hurt(sl.damageSources().explosion(this, shooter), AIR_DAMAGE);
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(sl, BlockPos.containing(at));
        sl.explode(this, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, this), Dmg.calc(this, shooter),
                at.x, at.y, at.z, POWER, false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 16, 1.0, 0.8, 1.0, 0.04);
        sl.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.BLOCKS, 4f, 1.3f);
        discard();
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) { age = t.getInt("age"); target = -1;   /* 043 jets: entity numbers are new after a restart */ if (t.hasUUID("owner")) owner = t.getUUID("owner"); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putInt("age", age); t.putInt("target", target); if (owner != null) t.putUUID("owner", owner); }
}
