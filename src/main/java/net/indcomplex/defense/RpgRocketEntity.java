/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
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
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/** Shoulder-fired rocket: flies fast and nearly straight, smoke trail, explodes on contact. */
public class RpgRocketEntity extends Entity {
    public static final float SPEED = 2.2f, POWER = 3.6f;
    private UUID owner;
    public UUID owner() { return owner; }
    private int age;

    public RpgRocketEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }

    public void launch(Vec3 pos, Vec3 dir, UUID owner) {
        this.owner = owner;
        setPos(pos);
        setDeltaMovement(dir.normalize().scale(SPEED));
        face(getDeltaMovement());
    }
    private void face(Vec3 d) {
        setYRot((float) (Mth.atan2(-d.x, d.z) * 180 / Math.PI));
        setXRot((float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * 180 / Math.PI));
        yRotO = getYRot(); xRotO = getXRot();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    public void tick() {
        super.tick();
        age++;
        Vec3 old = position();
        Vec3 vel = getDeltaMovement().add(0, -0.004, 0);
        if (age < 6) vel = vel.scale(0.55 + age * 0.075);     // ignition ramp
        else vel = vel.normalize().scale(SPEED);
        setDeltaMovement(vel);
        Vec3 next = old.add(vel);
        face(vel);
        if (level().isClientSide) {
            Vec3 d = vel.normalize();
            for (int i = 0; i < 3; i++) {
                Vec3 p = old.subtract(d.scale(0.6 + i * 0.7));
                level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, p.x, p.y, p.z, 0, 0.005, 0);
            }
            level().addParticle(ParticleTypes.FLAME, true, old.x - d.x, old.y - d.y, old.z - d.z, -d.x * 0.1, -d.y * 0.1, -d.z * 0.1);
            setPos(next);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        HitResult hit = level().clip(new ClipContext(old, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation();
        for (Entity e : sl.getEntities(this, new AABB(old, end).inflate(0.6), x -> x.isAlive() && x.isPickable() && !x.getUUID().equals(age < 8 ? owner : null))) {
            detonate(e.position().add(0, e.getBbHeight() / 2, 0));
            return;
        }
        if (hit.getType() != HitResult.Type.MISS) { detonate(net.indcomplex.core.Dmg.off(hit, 0.4)); return; }
        if (age > 160 || next.y < sl.getMinBuildHeight()) { detonate(next); return; }
        setPos(next);
    }

    private void detonate(Vec3 at) {
        ServerLevel sl = (ServerLevel) level();
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(sl, BlockPos.containing(at));
        sl.explode(this, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, this), net.indcomplex.core.Dmg.calc(this, owner == null ? null : sl.getPlayerByUUID(owner)),
                at.x, at.y, at.z, POWER, false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 20, 1.2, 0.8, 1.2, 0.04);
        sl.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.BLOCKS, 4f, 1.15f);
        discard();
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) { age = t.getInt("age"); if (t.hasUUID("owner")) owner = t.getUUID("owner"); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putInt("age", age); if (owner != null) t.putUUID("owner", owner); }
}
