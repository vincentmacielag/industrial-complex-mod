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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.joml.Vector3f;

import java.util.UUID;

public class PoliceHeli extends Entity {
    private static final EntityDataAccessor<Vector3f> BEAM = SynchedEntityData.defineId(PoliceHeli.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> BEAM_ON = SynchedEntityData.defineId(PoliceHeli.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> HP = SynchedEntityData.defineId(PoliceHeli.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(PoliceHeli.class, EntityDataSerializers.BOOLEAN);

    public final HeliPart[] parts;
    UUID target; public int stationId = -1; long expire; BlockPos lightPos; double orbit; long nextBurst; boolean discardOnLoad;
    public float rotor, rotorO, tilt, tiltO, beamX, beamY, beamZ;   // client animation
    public int rotorSpool;

    public PoliceHeli(EntityType<?> t, Level l) {
        super(t, l);
        addTag(Law.POLICE_TAG); noCulling = true; noPhysics = false;
        parts = new HeliPart[]{new HeliPart(this, -3.4f, 1.7f, 1.8f), new HeliPart(this, -5.4f, 1.2f, 1.9f)};
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(BEAM, new Vector3f()); b.define(BEAM_ON, false); b.define(HP, 120f); b.define(FLYING, false);
    }
    public Vector3f beam() { return entityData.get(BEAM); }
    public boolean beamOn() { return entityData.get(BEAM_ON); }
    public boolean flying() { return entityData.get(FLYING); }
    public float hp() { return entityData.get(HP); }

    public static PoliceHeli spawn(ServerLevel l, double x, double y, double z, float yaw, boolean flying) {
        PoliceHeli h = LawEntities.HELI.get().create(l);
        if (h == null) return null;
        h.moveTo(x, y, z, yaw, 0);
        h.entityData.set(FLYING, flying);
        l.addFreshEntity(h);
        return h;
    }
    public void dispatch(ServerPlayer p, long now) { target = p.getUUID(); entityData.set(FLYING, true); expire = now + 20 * 60 * 8; }
    public void retire() { target = null; expire = level().getGameTime() + 300; }

    @Override public boolean isMultipartEntity() { return true; }
    @Override public PartEntity<?>[] getParts() { return parts; }
    @Override public void setId(int id) { super.setId(id); for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1); }
    @Override public void onAddedToLevel() { super.onAddedToLevel(); Law.UNITS.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); Law.UNITS.remove(this); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(7.0, 3.0, 7.0); }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean displayFireAnimation() { return false; }
    @Override public void remove(RemovalReason r) { clearLight(); super.remove(r); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { if (t.getBoolean("fly")) discardOnLoad = true; entityData.set(HP, t.contains("hp") ? t.getFloat("hp") : 120f); stationId = t.getInt("station"); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putBoolean("fly", flying()); t.putFloat("hp", hp()); t.putInt("station", stationId); }

    @Override public boolean hurt(DamageSource src, float amt) {
        if (level().isClientSide || isRemoved()) return false;
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) return false;
        if (src.getEntity() instanceof ServerPlayer p) { if (Wanted.level(p) < 3) Wanted.raise(p, 3, 0, "you shot at a police helicopter"); if (target == null && !flying()) dispatch(p, level().getGameTime()); }
        float h = hp() - amt; entityData.set(HP, h);
        if (h <= 0 && level() instanceof ServerLevel sl) {
            sl.explode(null, getX(), getY(), getZ(), 0f, Level.ExplosionInteraction.NONE);
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 40, 2, 1, 2, 0.05);
            if (src.getEntity() instanceof ServerPlayer p) Wanted.raise(p, 5, 0, "you shot down a police helicopter");
            discard();
        }
        return true;
    }

    private void movePartsToPos() {
        for (HeliPart p : parts) {
            Vec3 w = position().add(new Vec3(0, 0.3, p.off).yRot(-getYRot() * Mth.DEG_TO_RAD));
            p.setPos(w.x, w.y, w.z); p.xo = p.xOld = w.x; p.yo = p.yOld = w.y; p.zo = p.zOld = w.z;
        }
    }
    private void clearLight() {
        if (lightPos != null && level() instanceof ServerLevel sl) {
            if (sl.getBlockState(lightPos).is(Blocks.LIGHT)) sl.setBlock(lightPos, Blocks.AIR.defaultBlockState(), 3);
            LawData d = LawData.get(sl.getServer()); if (d.barriers.remove(lightPos.asLong())) d.setDirty();
        }
        lightPos = null;
    }
    private void placeLight(ServerLevel sl, BlockPos p) {
        if (p.equals(lightPos)) return;
        clearLight();
        if (!net.indcomplex.core.ChunkGate.has(sl, p) || !sl.getBlockState(p).isAir()) return;
        sl.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 13), 3);
        lightPos = p;
        LawData d = LawData.get(sl.getServer()); d.barriers.add(p.asLong()); d.setDirty();
    }

    @Override public void tick() {
        super.tick();
        movePartsToPos();
        if (level().isClientSide) { clientTick(); return; }
        if (discardOnLoad) { discard(); return; }
        ServerLevel sl = (ServerLevel) level();
        long gt = sl.getGameTime();
        if (expire > 0 && gt > expire) { discard(); return; }
        ServerPlayer tp = target == null ? null : sl.getServer().getPlayerList().getPlayer(target);
        if (flying() && target != null && (tp == null || tp.level() != sl || !tp.isAlive() || Arrest.isJailed(tp) || Wanted.level(tp) < 4)) retire();
        if (!flying()) { entityData.set(BEAM_ON, false); setDeltaMovement(Vec3.ZERO); return; }
        Vec3 goal; boolean beam = false;
        if (tp != null) {
            orbit += 0.012;
            double ang = orbit * 1;
            double dist = Wanted.level(tp) >= 5 ? 16 : 20;
            int gx = Mth.floor(tp.getX() + Math.cos(ang) * dist), gz = Mth.floor(tp.getZ() + Math.sin(ang) * dist);
            int surf = net.indcomplex.core.ChunkGate.hasChunk(sl, gx >> 4, gz >> 4) ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz) : (int) tp.getY();
            double alt = Math.max(tp.getY() + 21, surf + 14);
            goal = new Vec3(tp.getX() + Math.cos(ang) * dist, alt, tp.getZ() + Math.sin(ang) * dist);
            beam = true;
            boolean los = Law.hasLos(this, position().add(0, -1, 0), tp);
            if (los) Law.SEEN.put(tp.getUUID(), gt);
            if (tickCount % 3 == 0) {
                Vec3 bt = tp.position().add(0, 0.5, 0);
                entityData.set(BEAM, new Vector3f((float) bt.x, (float) bt.y, (float) bt.z));
                if (sl.getBrightness(net.minecraft.world.level.LightLayer.SKY, tp.blockPosition()) < 15 || sl.getDayTime() % 24000 > 12500 && sl.getDayTime() % 24000 < 23500) {
                    BlockPos lp = BlockPos.containing(bt.x, bt.y + 1, bt.z);
                    if (!sl.getBlockState(lp).isAir()) lp = lp.above();
                    if (tickCount % 6 == 0) placeLight(sl, lp);
                }
            }
            if (los && Wanted.level(tp) >= 5 && gt >= nextBurst && position().distanceToSqr(tp.position()) < 55 * 55) {
                nextBurst = gt + 7 + random.nextInt(6);
                Vec3 from = position().add(0, -0.8, 0), to = tp.position().add(0, 1.0, 0).add((random.nextDouble() - .5) * 2.2, (random.nextDouble() - .5) * 1.2, (random.nextDouble() - .5) * 2.2);
                PoliceOfficer.beam(sl, from, to, new Vector3f(1f, 0.8f, 0.2f));
                sl.playSound(null, tp.blockPosition(), SoundEvents.DISPENSER_LAUNCH, SoundSource.HOSTILE, 1.2f, 1.7f);
                if (to.distanceTo(tp.position().add(0, 1, 0)) < 0.85) Law.hit(tp, this, 4f, true);
            }
        } else {
            // retiring: climb away
            Entity n = sl.getNearestPlayer(this, 150);
            Vec3 away = n == null ? new Vec3(1, 0, 0) : position().subtract(n.position()).multiply(1, 0, 1).normalize();
            goal = position().add(away.scale(60)).add(0, 15, 0);
            if (n == null && tickCount % 40 == 0) { discard(); return; }
        }
        entityData.set(BEAM_ON, beam);
        Vec3 d = goal.subtract(position()); double len = d.length();
        Vec3 want = len < 0.01 ? Vec3.ZERO : d.scale(Math.min(1.0, len / 14.0) * 1.05 / len);
        Vec3 v = getDeltaMovement().add(want.subtract(getDeltaMovement()).scale(0.07));
        setDeltaMovement(v);
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        float face = tp != null ? (float) (Mth.atan2(-(tp.getX() - getX()), tp.getZ() - getZ()) * Mth.RAD_TO_DEG) : (float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG);
        setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(face - getYRot()), -3f, 3f));
        movePartsToPos();
    }

    private void clientTick() {
        rotorO = rotor; tiltO = tilt;
        if (flying()) rotorSpool = Math.min(40, rotorSpool + 1); else rotorSpool = Math.max(0, rotorSpool - 1);
        rotor += rotorSpool * 1.1f;
        Vec3 v = getDeltaMovement();
        double fwd = v.x * -Math.sin(getYRot() * Mth.DEG_TO_RAD) + v.z * Math.cos(getYRot() * Mth.DEG_TO_RAD);
        tilt += (Mth.clamp((float) fwd * 18f, -12f, 12f) - tilt) * 0.15f;
        Vector3f b = beam(); beamX = b.x; beamY = b.y; beamZ = b.z;
        if (hp() < 60f && random.nextInt(3) == 0) level().addParticle(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.2, getZ(), 0, 0.02, 0);
    }

    /** Tail-boom hit segment. */
    public static class HeliPart extends PartEntity<PoliceHeli> {
        public final float off; private final EntityDimensions size;
        public HeliPart(PoliceHeli parent, float off, float w, float h) { super(parent); this.off = off; size = EntityDimensions.scalable(w, h); refreshDimensions(); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
        @Override protected void readAdditionalSaveData(CompoundTag t) {}
        @Override protected void addAdditionalSaveData(CompoundTag t) {}
        @Override public boolean isPickable() { return !getParent().isRemoved(); }
        @Override public boolean hurt(DamageSource s, float a) { return !isInvulnerableTo(s) && getParent().hurt(s, a); }
        @Override public boolean is(Entity e) { return this == e || getParent() == e; }
        @Override public boolean canBeCollidedWith() { return false; }
        @Override public EntityDimensions getDimensions(Pose p) { return size; }
        @Override public boolean shouldBeSaved() { return false; }
    }
}
