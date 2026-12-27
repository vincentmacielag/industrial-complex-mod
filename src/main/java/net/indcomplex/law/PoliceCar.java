/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.law;

import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public class PoliceCar extends Entity {
    public static final int PARKED = 0, RESPOND = 1, BLOCK = 2, LEAVE = 3;
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(PoliceCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(PoliceCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SIREN = SynchedEntityData.defineId(PoliceCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(PoliceCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HP = SynchedEntityData.defineId(PoliceCar.class, EntityDataSerializers.FLOAT);

    UUID target; public int stationId = -1; public long expire;      // roadblock/response lifetime (game time), 0 = none
    boolean deployed; long deployedAt; Vec3 lastKnown, searchGoal; long lastSearch;
    long stuckSince, lastRepos, reverseUntil; Vec3 lastPos = Vec3.ZERO; int stuckCount; float steerSign = 1;
    long windowAt; Vec3 windowPos = Vec3.ZERO;
    float steerClient, wheelRot;  // client-side animation
    public float prevSteer, prevWheel;
    boolean discardOnLoad;

    public PoliceCar(EntityType<?> t, Level l) { super(t, l); addTag(Law.POLICE_TAG); this.noCulling = true; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(MODE, PARKED); b.define(VARIANT, 0); b.define(SIREN, false); b.define(SPEED, 0f); b.define(HP, 80f);
    }
    public int mode() { return entityData.get(MODE); }
    public float wheelRotation() { return wheelRot; }
    public float steerAngle() { return steerClient; }
    public int variant() { return entityData.get(VARIANT); }
    public boolean siren() { return entityData.get(SIREN); }
    public float speed() { return entityData.get(SPEED); }
    public float hp() { return entityData.get(HP); }
    public boolean isVan() { return variant() == 1; }
    public void setMode(int m) { entityData.set(MODE, m); entityData.set(SIREN, m != PARKED); }

    public static PoliceCar spawn(ServerLevel l, double x, double y, double z, float yaw, int variant, int mode) {
        PoliceCar c = LawEntities.CAR.get().create(l);
        if (c == null) return null;
        c.moveTo(x, y, z, yaw, 0);
        c.entityData.set(VARIANT, variant);
        c.setMode(mode);
        c.entityData.set(HP, variant == 1 ? 140f : 90f);
        l.addFreshEntity(c);
        return c;
    }
    /** Send a parked car (or a fresh one) after a player. */
    public void dispatch(ServerPlayer p, long now) { target = p.getUUID(); deployed = false; deployedAt = 0; lastKnown = null; searchGoal = null; setMode(RESPOND); expire = now + 20 * 60 * 6; stuckSince = now; windowAt = 0; lastPos = position(); }
    public void retire() { if (mode() == PARKED) return; target = null; setMode(LEAVE); expire = level().getGameTime() + 400; }

    @Override public void onAddedToLevel() { super.onAddedToLevel(); Law.UNITS.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); Law.UNITS.remove(this); }
    @Override public boolean isPickable() { return true; }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public float maxUpStep() { return 1.05f; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(3.2, 1.0, 3.2); }
    @Override public boolean displayFireAnimation() { return false; }

    @Override public boolean hurt(DamageSource src, float amt) {
        if (level().isClientSide || isRemoved()) return false;
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) return false;
        if (src.getEntity() instanceof ServerPlayer p && (Wanted.level(p) >= 2 || !net.indcomplex.security.CrimeVictim.stray(this, p))) {
            if (Wanted.level(p) < 2) Wanted.raise(p, 2, 0, "you hit a police car");
            if (target == null && mode() == PARKED) dispatch(p, level().getGameTime());
        }
        float h = hp() - amt;
        entityData.set(HP, h);
        level().playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.4f, 1.6f);
        if (h <= 0 && level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 1, getZ(), 2, 0.8, 0.4, 0.8, 0);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 24, 1, 0.6, 1, 0.05);
            sl.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0f, 1.0f);
            if (src.getEntity() instanceof ServerPlayer p) Wanted.raise(p, 4, 0, "you destroyed a police car");
            discard();
        }
        return true;
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        entityData.set(VARIANT, t.getInt("variant")); entityData.set(HP, t.contains("hp") ? t.getFloat("hp") : 90f);
        stationId = t.getInt("station");
        if (t.getInt("mode") != PARKED) discardOnLoad = true; else setMode(PARKED);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putInt("variant", variant()); t.putFloat("hp", hp()); t.putInt("mode", mode()); t.putInt("station", stationId); }

    // ------------------------------------------------------------------ driving
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { clientTick(); return; }
        if (discardOnLoad) { discard(); return; }
        ServerLevel sl = (ServerLevel) level();
        long gt = sl.getGameTime();
        int mode = mode();
        float v = speed();
        ServerPlayer tp = null;
        if (target != null) tp = sl.getServer().getPlayerList().getPlayer(target);
        if (expire > 0 && gt > expire) { discard(); return; }
        if (mode == RESPOND) {
            if (tp == null || tp.level() != sl || !tp.isAlive() || Arrest.isJailed(tp) || Wanted.level(tp) < 3) { retire(); mode = LEAVE; tp = null; }
        }
        if (mode == LEAVE && tickCount % 40 == 0 && sl.getNearestPlayer(this, 70) == null) { discard(); return; }
        double desiredSpeed = 0;
        float desiredYaw = getYRot();
        if (mode == RESPOND && tp != null) {
            long seenAt = Law.SEEN.getOrDefault(tp.getUUID(), 0L);
            boolean fresh = gt - seenAt < 60;
            if (fresh || lastKnown == null) lastKnown = tp.position();
            Vec3 goal = lastKnown;
            if (!fresh && position().distanceToSqr(goal.x, getY(), goal.z) < 10 * 10) {
                if (searchGoal == null || gt - lastSearch > 160 || position().distanceToSqr(searchGoal.x, getY(), searchGoal.z) < 6 * 6) {
                    lastSearch = gt; double a = sl.random.nextDouble() * Math.PI * 2, r = 12 + sl.random.nextDouble() * 18;
                    searchGoal = lastKnown.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                }
                goal = searchGoal;
            }
            double dx = goal.x - getX(), dz = goal.z - getZ(), d = Math.sqrt(dx * dx + dz * dz);
            double px = tp.getX() - getX(), pz = tp.getZ() - getZ(), dp = Math.sqrt(px * px + pz * pz);
            float want = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
            boolean inCar = tp.getVehicle() != null;
            boolean justOut = deployedAt > 0 && gt - deployedAt < 300;
            boolean canDeploy = deployedAt == 0 || gt - deployedAt > 600;
            boolean close = fresh && dp <= (inCar ? 7 : 16);
            if (!inCar && (justOut || (fresh && !canDeploy && dp <= 40))) {
                desiredYaw = (float) (Mth.atan2(-px, pz) * Mth.RAD_TO_DEG); desiredSpeed = 0;
            } else if (close) {
                desiredYaw = (float) (Mth.atan2(-px, pz) * Mth.RAD_TO_DEG); desiredSpeed = 0;
                if (!inCar && canDeploy && v < 0.2 && hasLosTo(tp)) deploy(sl, tp);
            } else {
                if (tickCount % 5 == 0) pickHeading(sl, want);
                desiredYaw = steerYaw;
                desiredSpeed = d > 30 ? cruise(sl) : inCar ? 0.7 : fresh ? 0.5 : 0.35;
                if (clearAhead < 4) desiredSpeed = Math.min(desiredSpeed, 0.25);
            }
            if (dp < 45 && hasLosTo(tp)) Law.SEEN.put(tp.getUUID(), gt);
            ramCheck(sl, tp, gt);
            stuckCheck(sl, tp, d, gt);
        } else if (mode == LEAVE) {
            if (tickCount % 10 == 0) { Entity n = sl.getNearestPlayer(this, 80); float away = n == null ? getYRot() : (float) (Mth.atan2(n.getX() - getX(), -(n.getZ() - getZ())) * Mth.RAD_TO_DEG); pickHeading(sl, away); }
            desiredYaw = steerYaw; desiredSpeed = 0.5;
        }
        if (reverseUntil > gt) { desiredSpeed = -0.28; desiredYaw = getYRot() + steerSign * 40; }
        // speed + yaw
        v += Mth.clamp((float) desiredSpeed - v, -0.07f, 0.035f);
        float dy = Mth.wrapDegrees(desiredYaw - getYRot());
        float maxTurn = 2.0f + 5.5f * Math.min(1f, Math.abs(v) / 0.4f);
        setYRot(getYRot() + Mth.clamp(dy, -maxTurn, maxTurn) * (v < -0.01f ? -1 : 1));
        setXRot(0);
        Vec3 f = Vec3.directionFromRotation(0, getYRot());
        double vy = onGround() ? -0.05 : getDeltaMovement().y - 0.08;
        setDeltaMovement(f.x * v, vy, f.z * v);
        if (Math.abs(v) > 0.001 || !onGround()) {
            move(MoverType.SELF, getDeltaMovement());
            if (horizontalCollision && Math.abs(v) > 0.15f) v *= 0.4f;
        }
        entityData.set(SPEED, v);
    }

    private float steerYaw; private float clearAhead = 12;
    private double cruise(ServerLevel sl) {
        BlockState s = sl.getBlockState(blockPosition().below());
        return Law.isRoad(s) ? 1.0 : 0.75;
    }

    private void pickHeading(ServerLevel sl, float want) {
        float best = want; double bestScore = -1e9; float bestClear = 0;
        int[] offs = {0, 20, -20, 45, -45, 75, -75, 110, -110, 150};
        for (int o : offs) {
            float yaw = want + o;
            Vec3 dir = Vec3.directionFromRotation(0, yaw);
            double[] r = probe(sl, dir);
            double score = r[0] * 1.0 + r[1] * 1.5 - Math.abs(o) * 0.06 - Math.abs(Mth.wrapDegrees(yaw - getYRot())) * 0.02;
            if (score > bestScore) { bestScore = score; best = yaw; bestClear = (float) r[0]; }
        }
        steerYaw = best; clearAhead = bestClear;
    }
    /** {clear distance 0..14, road bonus 0..?}: walk forward in 1.5-block steps while ground stays within +-1 block and is free for the body. */
    private double[] probe(ServerLevel sl, Vec3 dir) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int y = Mth.floor(getY() - 0.05);
        double d = 0, road = 0;
        for (double s = 2.5; s <= 14; s += 1.5) {
            int x = Mth.floor(getX() + dir.x * s), z = Mth.floor(getZ() + dir.z * s);
            if (!net.indcomplex.core.ChunkGate.hasChunk(sl, x >> 4, z >> 4)) break;
            int gy = Integer.MIN_VALUE;
            for (int yy = y + 2; yy >= y - 2; yy--) {
                m.set(x, yy, z);
                BlockState st = sl.getBlockState(m);
                if (!st.getCollisionShape(sl, m).isEmpty() || !st.getFluidState().isEmpty()) { gy = yy; break; }
            }
            if (gy == Integer.MIN_VALUE) break;
            m.set(x, gy, z);
            BlockState gs = sl.getBlockState(m);
            if (!gs.getFluidState().isEmpty()) break;
            // body clearance (2 blocks above ground, plus side blocks to be fair to a 2 m wide car)
            boolean free = true;
            for (int h = 1; h <= 2 && free; h++) { m.set(x, gy + h, z); BlockState b = sl.getBlockState(m); if (!b.getCollisionShape(sl, m).isEmpty()) free = false; }
            if (!free) break;
            if (Math.abs(gy - y) > 1) break;
            y = gy; d = s;
            if (Law.isRoad(gs)) road += 0.4;
        }
        return new double[]{d, road};
    }
    private boolean hasLosTo(ServerPlayer p) { return Law.hasLos(this, position().add(0, 1.3, 0), p); }

    private void ramCheck(ServerLevel sl, ServerPlayer p, long gt) {
        if (speed() > 0.3f && gt % 10 == 0 && p.getBoundingBox().intersects(getBoundingBox().inflate(0.4))) {
            Vec3 k = Vec3.directionFromRotation(0, getYRot()).scale(0.9);
            p.push(k.x, 0.35, k.z); p.hurtMarked = true;
            Law.hit(p, null, 4f, false);
        }
    }
    private void stuckCheck(ServerLevel sl, ServerPlayer tp, double dist, long gt) {
        if (gt % 20 != 0) return;
        if (dist > 12 && position().distanceToSqr(lastPos) < 2.0 && reverseUntil <= gt) {
            if (++stuckCount >= 1) { reverseUntil = gt + 28; steerSign = sl.random.nextBoolean() ? 1 : -1; }
            if (stuckCount >= 3 && gt - lastRepos > 100 && sl.getNearestPlayer(this, 36) == null) reposition(sl, tp, gt);
            if (stuckCount >= 6 && gt - lastRepos > 100) reposition(sl, tp, gt);
        } else if (position().distanceToSqr(lastPos) > 6) stuckCount = 0;
        lastPos = position();
        if (gt - windowAt >= 160) {
            boolean lost = windowAt > 0 && position().distanceToSqr(windowPos) < 14 * 14 && lastKnown != null && position().distanceToSqr(lastKnown.x, getY(), lastKnown.z) > 28 * 28;
            if (lost && deployedAt == 0 && gt - lastRepos > 100 && !hasLosTo(tp)) reposition(sl, tp, gt);
            windowAt = gt; windowPos = position();
        }
    }
    /** Stuck and unseen: hop to loaded ground ~40 blocks nearer the target (never into view of a player). */
    private void reposition(ServerLevel sl, ServerPlayer tp, long gt) {
        lastRepos = gt; stuckCount = 0;
        Vec3 dir = (lastKnown != null ? lastKnown : tp.position()).subtract(position()).multiply(1, 0, 1).normalize();
        for (int k = 0; k < 8; k++) {
            double s = 38 - k * 4 + (sl.random.nextDouble() - .5) * 8;
            int x = Mth.floor(getX() + dir.x * s + (sl.random.nextDouble() - .5) * 12), z = Mth.floor(getZ() + dir.z * s + (sl.random.nextDouble() - .5) * 12);
            int gy = Law.groundY(sl, x, z, Mth.floor(getY()) + 20);
            if (gy == Integer.MIN_VALUE) continue;
            BlockPos g = new BlockPos(x, gy, z);
            if (!sl.getFluidState(g).isEmpty() || !sl.getBlockState(g.above()).getCollisionShape(sl, g.above()).isEmpty() || !sl.getBlockState(g.above(2)).getCollisionShape(sl, g.above(2)).isEmpty()) continue;
            if (tp.position().distanceToSqr(x, gy, z) < 20 * 20) continue;
            teleportTo(x + 0.5, gy + 1.0, z + 0.5);
            return;
        }
    }
    private void deploy(ServerLevel sl, ServerPlayer tp) {
        net.indcomplex.IndComplex.LOG.info("police car {} deploys at {} blocks from {}", getId(), String.format("%.1f", distanceTo(tp)), tp.getGameProfile().getName());
        deployed = true; deployedAt = sl.getGameTime();
        int n = isVan() ? 3 : 2;
        Vec3 side = Vec3.directionFromRotation(0, getYRot() + 90);
        for (int i = 0; i < n; i++) {
            double sgn = i % 2 == 0 ? 1 : -1, back = -1.2 - 0.7 * (i / 2);
            Vec3 f = Vec3.directionFromRotation(0, getYRot());
            double x = getX() + side.x * 1.9 * sgn + f.x * back, z = getZ() + side.z * 1.9 * sgn + f.z * back;
            int gy = Law.groundY(sl, Mth.floor(x), Mth.floor(z), Mth.floor(getY()) + 2);
            double y = gy == Integer.MIN_VALUE ? getY() : gy + 1;
            PoliceOfficer o = PoliceOfficer.spawn(sl, x, y, z, isVan() && Wanted.level(tp) >= 5 ? PoliceOfficer.SWAT : PoliceOfficer.PATROL);
            if (o != null) o.carId = getId();
        }
        sl.playSound(null, blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 0.9f, 1.0f);
        sl.playSound(null, blockPosition(), LawSounds.RADIO.get(), SoundSource.HOSTILE, 0.8f, 1.0f);
    }

    // ------------------------------------------------------------------ client
    private void clientTick() {
        prevSteer = steerClient; prevWheel = wheelRot;
        float v = speed();
        wheelRot += v * 22f;
        float dyaw = Mth.wrapDegrees(getYRot() - yRotO);
        steerClient += (Mth.clamp(dyaw * 4f, -28f, 28f) * (v >= 0 ? 1 : -1) - steerClient) * 0.3f;
        if (hp() < 45f && random.nextInt(3) == 0) level().addParticle(ParticleTypes.SMOKE, getX() + (random.nextDouble() - .5), getY() + 1.4, getZ() + (random.nextDouble() - .5), 0, 0.05, 0);
        if (hp() < 22f && random.nextInt(2) == 0) level().addParticle(ParticleTypes.FLAME, getX() + (random.nextDouble() - .5), getY() + 1.2, getZ() + (random.nextDouble() - .5), 0, 0.03, 0);
    }
}
