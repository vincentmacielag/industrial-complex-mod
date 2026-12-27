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
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

/** A launched tactical missile: flies an arc from the launcher to the target and explodes on impact. */
public class TacticalMissileEntity extends Entity {
    public static final TicketType<ChunkPos> TICKET = TicketType.create("indc_flight", Comparator.comparingLong(ChunkPos::toLong), 20);

    private Vec3 start = Vec3.ZERO, target = Vec3.ZERO;
    private int total = 100, age;
    private double apex = 40;
    private UUID owner;
    public UUID owner() { return owner; }

    public TacticalMissileEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(Vec3 from, Vec3 to, UUID owner) {
        this.start = from; this.target = to; this.owner = owner;
        double dist = Math.hypot(to.x - from.x, to.z - from.z);
        total = (int) Mth.clamp(dist / 1.5, 50, 420);
        apex = Mth.clamp(dist * 0.30, 28, 150);
        age = 0;
        setPos(from);
    }

    public Vec3 pathAt(double s) {
        Vec3 lin = start.add(target.subtract(start).scale(s));
        return lin.add(0, apex * 4 * s * (1 - s), 0);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 1200 * 1200; }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(7); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) { clientParticles(); return; }
        ServerLevel sl = (ServerLevel) level();
        age++;
        sl.getChunkSource().addRegionTicket(TICKET, new ChunkPos(blockPosition()), 2, new ChunkPos(blockPosition()));
        double s = (double) age / total;
        Vec3 old = position();
        Vec3 next = pathAt(s);
        if (s > 1.0) next = pathAt(1.0).add(0, -(age - total) * 1.2, 0);
        Vec3 d = next.subtract(old);
        if (d.lengthSqr() > 1e-6) {
            setYRot((float) (Mth.atan2(-d.x, d.z) * 180 / Math.PI));
            setXRot((float) (Mth.atan2(-d.y, Math.hypot(d.x, d.z)) * 180 / Math.PI));
            setDeltaMovement(d);
        }
        BlockHitResult hit = sl.clip(new ClipContext(old, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.BLOCK) { detonate(net.indcomplex.core.Dmg.off(hit, 0.4)); return; }
        if (next.y < sl.getMinBuildHeight() || age > total + 200) { detonate(next); return; }
        setPos(next);
        if (age == 1) sl.playSound(null, old.x, old.y, old.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.AMBIENT, 6f, 1f);
        if (age % 12 == 0) sl.playSound(null, next.x, next.y, next.z, net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.AMBIENT, 2f, 0.6f);
    }

    private void clientParticles() {
        Vec3 dir = getDeltaMovement();
        if (dir.lengthSqr() < 1e-6) dir = Vec3.directionFromRotation(getXRot(), getYRot());
        Vec3 d = dir.normalize();
        // big smoke trail + flame behind the tail (tail is ~5.5 m behind the centre)
        for (int i = 0; i < 6; i++) {
            double k = -5.8 - i * 1.1;
            double px = getX() + d.x * k, py = getY() + d.y * k, pz = getZ() + d.z * k;
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, px + random.nextGaussian() * 0.3, py + random.nextGaussian() * 0.3, pz + random.nextGaussian() * 0.3, (random.nextDouble() - .5) * 0.03, 0.02, (random.nextDouble() - .5) * 0.03);
            if (i % 2 == 0) level().addParticle(ParticleTypes.LARGE_SMOKE, true, px, py, pz, (random.nextDouble() - .5) * 0.08, 0.03, (random.nextDouble() - .5) * 0.08);
            if (i % 3 == 0) level().addParticle(ParticleTypes.CLOUD, true, px, py, pz, (random.nextDouble() - .5) * 0.05, 0.02, (random.nextDouble() - .5) * 0.05);
        }
        for (int i = 0; i < 3; i++) level().addParticle(ParticleTypes.FLAME, true, getX() - d.x * (5.8 + i), getY() - d.y * (5.8 + i), getZ() - d.z * (5.8 + i), -d.x * 0.15, -d.y * 0.15, -d.z * 0.15);
    }

    private void detonate(Vec3 at) {
        ServerLevel sl = (ServerLevel) level();
        BlockPos bp = BlockPos.containing(at);
        Range.onImpact(sl, at, owner);   // score first: the blast must not remove the target before it is judged
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(sl, bp);
        sl.explode(this, net.minecraft.world.level.Explosion.getDefaultDamageSource(sl, this), net.indcomplex.core.Dmg.calc(this, owner == null ? null : sl.getPlayerByUUID(owner)),
                at.x, at.y, at.z, DefConfig.MISSILE_POWER.get().floatValue(), false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 3, 1.5, 1.0, 1.5, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1, at.z, 40, 2.5, 1.5, 2.5, 0.05);
        sl.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.BLOCKS, 8f, 1f);
        discard();
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        start = new Vec3(t.getDouble("sx"), t.getDouble("sy"), t.getDouble("sz"));
        target = new Vec3(t.getDouble("tx"), t.getDouble("ty"), t.getDouble("tz"));
        total = Math.max(1, t.getInt("total")); age = t.getInt("age"); apex = t.getDouble("apex");
        if (t.hasUUID("owner")) owner = t.getUUID("owner");
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        t.putDouble("sx", start.x); t.putDouble("sy", start.y); t.putDouble("sz", start.z);
        t.putDouble("tx", target.x); t.putDouble("ty", target.y); t.putDouble("tz", target.z);
        t.putInt("total", total); t.putInt("age", age); t.putDouble("apex", apex);
        if (owner != null) t.putUUID("owner", owner);
    }
}
