/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.ChunkGate;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Target drone for gun and missile practice (/indc ship drone): flies at the ship, turns away and comes again. Harmless, not saved, gone after 10 minutes. */
public class TargetDrone extends Entity {
    private Entity ship;
    private int life; private float hp = 60; private boolean out;
    public TargetDrone(EntityType<? extends TargetDrone> t, Level l) { super(t, l); noPhysics = true; }
    void at(Entity ship) { this.ship = ship; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 380 * 380; }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float a) { if (level() instanceof ServerLevel l && !isRemoved()) hit(l, a); return true; }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) { if (tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, true, getX(), getY(), getZ(), 0, 0, 0); return; }
        if (++life > 12000 || ship == null || ship.isRemoved()) { discard(); return; }
        Vec3 d = ship.position().add(0, 45, 0).subtract(position());
        double h = d.horizontalDistance();
        if (h < 25) out = true; else if (h > 130) out = false;
        double want = out ? Mth.atan2(-d.x, -d.z) : Mth.atan2(d.x, d.z), now = Mth.atan2(getDeltaMovement().x, getDeltaMovement().z), t = Mth.wrapDegrees((want - now) * Mth.RAD_TO_DEG);
        now += Mth.clamp(t, -3, 3) * Mth.DEG_TO_RAD;
        Vec3 v = new Vec3(Math.sin(now) * 0.8, Mth.clamp(d.y * 0.02, -0.2, 0.2), Math.cos(now) * 0.8), to = position().add(v);
        if (!ChunkGate.hasBlock(sl, Mth.floor(to.x), Mth.floor(to.z))) { out = false; to = position().add(0, 0.1, 0); v = new Vec3(-v.x, v.y, -v.z); }
        setDeltaMovement(v); setPos(to);
        setYRot((float) (-now * Mth.RAD_TO_DEG));
    }
    void hit(ServerLevel sl, float dmg) {
        hp -= dmg;
        if (hp > 0) { NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 4, 0.3, 0.3, 0.3, 0.02); return; }
        NavalWar.fx(sl, ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        NavalWar.fx(sl, ParticleTypes.FLAME, getX(), getY(), getZ(), 20, 0.6, 0.6, 0.6, 0.12);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 4f, 1.1f);
        discard();
    }
}
