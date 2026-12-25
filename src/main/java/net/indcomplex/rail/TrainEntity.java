/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** The visible, hittable shell of a TrainRec. All train state lives in RailNet.TrainRec; this entity mirrors it and carries the hitboxes. */
public class TrainEntity extends Entity {
    public static final EntityDataAccessor<Integer> TRAIN = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Integer> LINE = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Float> S = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> V = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Integer> PAINT = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Integer> DIR = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<String> CARS = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Integer> LOOTED = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    /** 1 = loco disabled (smoking), 2 = headlights, 4 = braking hard, 8 = brake pulled */
    public static final EntityDataAccessor<Integer> FLAGS = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);

    public static final EntityDataAccessor<Integer> DRIVER = SynchedEntityData.defineId(TrainEntity.class, EntityDataSerializers.INT);
    public static final int MAXP = 72;
    public final TrainPart[] parts = new TrainPart[MAXP];
    public int activeParts;
    public double cs, csO, cv;           // client-smoothed centre s, previous, speed
    public String[] cars = new String[0];
    private String carsKey = "";
    public Track track;                  // server: from RailNet; client: from ClientRail
    public TrainPose.Car[] pose = new TrainPose.Car[0];
    public double wheel;                 // wheel spin phase (rad)

    public TrainEntity(EntityType<?> t, Level l) {
        super(t, l);
        noPhysics = true;
        for (int i = 0; i < MAXP; i++) parts[i] = new TrainPart(this, i);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(TRAIN, -1).define(LINE, -1).define(S, 0f).define(V, 0f).define(DIR, 1).define(CARS, "").define(LOOTED, 0).define(FLAGS, 0);
        b.define(DRIVER, -1);
        b.define(PAINT, -1).define(TITLE, "");
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean hurt(DamageSource s, float a) { return false; }
    @Override public boolean isMultipartEntity() { return true; }
    @Override public PartEntity<?>[] getParts() { return parts; }
    @Override public void setId(int id) { super.setId(id); for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(95, 12, 95); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 260 * 260; }
    @Override public boolean displayFireAnimation() { return false; }
    @Override public boolean isIgnoringBlockTriggers() { return true; }
    @Override public boolean canAddPassenger(Entity p) { return getPassengers().size() < 8; }
    @Override protected boolean canRide(Entity e) { return true; }
    public boolean looted(int car) { return (entityData.get(LOOTED) >> car & 1) != 0; }
    public int flags() { return entityData.get(FLAGS); }

    /** car index for a seat number: first coach, then any other car */
    int seatCar() { for (int i = 0; i < cars.length; i++) if (cars[i].equals("COACH")) return i; for (int i = 0; i < cars.length; i++) if (!Cars.loco(cars[i])) return i; return 0; }

    @Override
    protected void positionRider(Entity p, MoveFunction mf) {
        int idx = getPassengers().indexOf(p);
        if (idx < 0 || pose.length == 0) return;
        if (p.getId() == entityData.get(DRIVER)) {
            int dir = entityData.get(DIR);
            TrainPose.Car cab = pose[dir > 0 ? 0 : pose.length - 1];
            double y = Math.toRadians(cab.yaw), fx = -Math.sin(y), fz = Math.cos(y);
            mf.accept(p, cab.x + fx * 4.4 * dir + Math.cos(y) * 0.6, cab.y + 1.9, cab.z + fz * 4.4 * dir + Math.sin(y) * 0.6);
            return;
        }
        int ci = Math.min(seatCar(), pose.length - 1);
        TrainPose.Car c = pose[ci];
        double fwd = -7.5 + (idx / 2) * 3.0, side = (idx % 2 == 0 ? -0.95 : 0.95);
        double yawR = Math.toRadians(c.yaw);
        double fx = -Math.sin(yawR), fz = Math.cos(yawR), sx = Math.cos(yawR), sz = Math.sin(yawR);
        mf.accept(p, c.x + fx * fwd + sx * side, c.y + 0.55, c.z + fz * fwd + sz * side);
    }

    /** common per-tick pose + hitbox update; data must already be in the synched values */
    void updatePose(double sc) {
        if (track == null) return;
        String key = entityData.get(CARS);
        if (!key.equals(carsKey)) { carsKey = key; cars = key.isEmpty() ? new String[0] : key.split(","); }
        pose = TrainPose.compute(track, sc, cars);
        int pi = 0;
        for (int k = 0; k < pose.length && pi < MAXP; k++) {
            TrainPose.Car c = pose[k];
            int cnt = (int) Math.ceil(c.len / 3.0);
            double yawR = Math.toRadians(c.yaw), fx = -Math.sin(yawR), fz = Math.cos(yawR);
            for (int j = 0; j < cnt && pi < MAXP; j++) {
                double off = (j + 0.5) * c.len / cnt - c.len / 2;
                TrainPart p = parts[pi++];
                p.car = k; p.active = true;
                double px = c.x + fx * off, py = c.y + (off * Math.tan(Math.toRadians(c.pitch))), pz = c.z + fz * off;
                p.setPos(px, py, pz); p.xo = p.xOld = px; p.yo = p.yOld = py; p.zo = p.zOld = pz;
            }
        }
        activeParts = pi;
        for (int i = pi; i < MAXP; i++) { parts[i].active = false; parts[i].setPos(getX(), getY() - 200, getZ()); }
        // the entity itself sits at the centre of the train (tracking + culling origin)
        double total = TrainPose.totalLength(cars);
        double[] o = new double[5]; track.at(sc, o);
        if (Math.abs(getX() - o[0]) > 0.01 || Math.abs(getZ() - o[2]) > 0.01) setPos(o[0], o[1], o[2]);
    }

    @Override
    public void tick() {
        if (level().isClientSide) clientTick(); else serverTick();
    }

    private void serverTick() {
        TrainManager.syncEntity(this);
        if (track != null) updatePose(entityData.get(S));
        TrainManager.entityTick(this);
    }

    private void clientTick() {
        if (track == null || track.n < 2 || entityData.get(LINE) != lastLine) { lastLine = entityData.get(LINE); track = net.indcomplex.rail.RailSide.track(lastLine); }
        if (track == null) return;
        double s = entityData.get(S), v = entityData.get(V) * entityData.get(DIR);
        csO = cs;
        if (!seen || Math.abs(s - cs) > 6) { cs = s; csO = s; seen = true; }
        else cs += entityData.get(V) * entityData.get(DIR) * 0.05 * 0 + (v * 0.05) + (s - cs) * 0.25;
        cv = entityData.get(V);
        wheel += cv * 0.05 / 0.46;
        updatePose(cs);
    }
    private int lastLine = -2; private boolean seen;

    @Override public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity l) {
        if (l.getId() != entityData.get(DRIVER) || pose.length == 0) return super.getDismountLocationForPassenger(l);
        double y = Math.toRadians(pose[entityData.get(DIR) > 0 ? 0 : pose.length - 1].yaw);
        return new Vec3(l.getX() + Math.cos(y) * 3.0, l.getY() - 1.5, l.getZ() + Math.sin(y) * 3.0);
    }

    /** part interaction (right click) */
    InteractionResult interactPart(TrainPart part, Player p, InteractionHand h) { return TrainManager.interactPart(this, part, p, h); }
    boolean hurtPart(TrainPart part, DamageSource s, float a) { return TrainManager.hurtPart(this, part, s, a); }
    public Vec3 centre() { return position(); }
}
