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
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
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

import java.util.UUID;

/** Air defence missile of a big ship: up out of its cell or off the launcher, then after its target. Never touches blocks, never hits anything but its target, not saved. */
public class FleetMissile extends Entity {
    private int target = -1, life;
    private boolean cells;
    private UUID shooter, ship;
    private double maxSpeed = 3.3, turnDeg = 11.0;
    private float hitChance = 0.72f, hitDmg = 160f;

    public FleetMissile(EntityType<? extends FleetMissile> t, Level l) { super(t, l); noPhysics = true; }
    void launch(Vec3 pos, Vec3 dir, int target, boolean cells, UUID shooter, UUID ship) {
        launch(pos, dir, target, cells, shooter, ship, null);
    }
    void launch(Vec3 pos, Vec3 dir, int target, boolean cells, UUID shooter, UUID ship, WarClass cls) {
        this.target = target; this.cells = cells; this.shooter = shooter; this.ship = ship;
        if (cls != null) {
            this.maxSpeed = cells ? cls.vlsSpeed() : cls.ramSpeed();
            this.turnDeg = cells ? cls.vlsTurn() : (cls.isUS() ? 16.0 : cls.isEurope() ? 14.0 : 12.0);
            this.hitChance = cells ? cls.vlsHit() : cls.ramHit();
            this.hitDmg = cells ? cls.vlsDmg() : cls.ramDmg();
        } else {
            this.maxSpeed = cells ? 3.3 : 3.0;
            this.turnDeg = cells ? 11.0 : 14.0;
            this.hitChance = cells ? 0.72f : 0.62f;
            this.hitDmg = cells ? 160f : 90f;
        }
        setPos(pos); face(dir.scale(cells ? 0.8 : 1.2)); yRotO = getYRot(); xRotO = getXRot();
    }
    private void face(Vec3 v) {
        setDeltaMovement(v);
        if (v.horizontalDistanceSqr() > 1e-6) setYRot((float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Mth.atan2(-v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG));
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 900 * 900; }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) {
            Vec3 d = Vec3.directionFromRotation(getXRot(), getYRot());
            for (int i = 0; i < 4; i++) level().addParticle(i == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.CLOUD, true, getX() - d.x * (1.6 + i * 0.7), getY() - d.y * (1.6 + i * 0.7), getZ() - d.z * (1.6 + i * 0.7), 0, 0.01, 0);
            level().addParticle(ParticleTypes.FLAME, true, getX() - d.x * 1.4, getY() - d.y * 1.4, getZ() - d.z * 1.4, 0, 0, 0);
            return;
        }
        Entity t = sl.getEntity(target);
        if (t != null && t.isRemoved()) t = null;
        if (++life > 400 || t == null && life > 12) { pop(sl, position(), false); discard(); return; }
        Vec3 v = getDeltaMovement(), dir = v.normalize(), pos = position();
        double speed = Math.min(maxSpeed, v.length() + 0.18);
        if (t != null && life > (cells ? 8 : 2)) {
            Vec3 c = t.getBoundingBox().getCenter(), tv = t.getDeltaMovement();
            double eta = c.distanceTo(pos) / speed;
            Vec3 want = c.add(tv.scale(Math.min(60, eta))).subtract(pos).normalize();
            double turn = turnDeg * Mth.DEG_TO_RAD, ang = Math.acos(Mth.clamp(dir.dot(want), -1, 1));
            dir = ang <= turn ? want : dir.scale(Math.sin(ang - turn)).add(want.scale(Math.sin(turn))).normalize();
        }
        v = dir.scale(speed);
        Vec3 to = pos.add(v);
        if (!ChunkGate.hasBlock(sl, Mth.floor(to.x), Mth.floor(to.z)) || !sl.isPositionEntityTicking(BlockPos.containing(to))) { discard(); return; }
        if (t != null && life > 3) {
            Vec3 c = t.getBoundingBox().getCenter(), rel = v.subtract(t.getDeltaMovement());
            double k = Mth.clamp(c.subtract(pos).dot(rel) / Math.max(1e-6, rel.lengthSqr()), 0, 1);
            if (c.distanceTo(pos.add(rel.scale(k))) < 2.6 + t.getBbWidth() / 2) {
                Vec3 p = pos.add(v.scale(k));
                boolean hit = random.nextFloat() < hitChance;
                pop(sl, p, true);
                if (hit) kill(sl, t, hitDmg, shooter);
                discard(); return;
            }
        }
        if (life > 14 && !sl.getBlockState(BlockPos.containing(to)).isAir()) { pop(sl, pos, false); discard(); return; }
        face(v); setPos(to);
    }
    private static void pop(ServerLevel sl, Vec3 p, boolean big) {
        NavalWar.fx(sl, big ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 14, 0.7, 0.7, 0.7, 0.04);
        sl.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, big ? 4f : 1.5f, 1.2f);
    }
    /** A missile or drone breaks up, an aircraft is hurt. */
    static void kill(ServerLevel sl, Entity t, float dmg, UUID shooter) {
        if (t instanceof ShipMissileEntity m) m.shotDown(sl);
        else if (t instanceof TargetDrone d) d.hit(sl, dmg);
        else if (ShipOps.missile(t)) { pop(sl, t.position(), true); t.discard(); }
        else if (t instanceof VehicleBase v) v.hurt(sl.damageSources().explosion(null, shooter == null ? null : sl.getPlayerByUUID(shooter)), dmg);
        else if (t instanceof net.minecraft.world.entity.LivingEntity le) { le.invulnerableTime = 0; le.hurt(sl.damageSources().explosion(null, shooter == null ? null : sl.getPlayerByUUID(shooter)), Math.max(6f, dmg * 1.4f)); }
        else if (t instanceof FleetShip fs) fs.takeHitAt(Math.max(35f, dmg * 0.45f), fs.getBoundingBox().getCenter(), "player", shooter);
        else if (t instanceof WarShip w) w.takeShellHit(Math.max(35f, dmg * 0.45f), "player", shooter);
    }
}
