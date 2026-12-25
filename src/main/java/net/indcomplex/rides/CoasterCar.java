/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One coaster car, one rider. It runs on coaster track (and on rails), falls down slopes harder than a minecart and
 * loses less speed. At a station it stops; anyone riding holds forward to set off. Cars linked behind it form a train:
 * only the front car runs on physics, the others follow the line it took. Loops carry the front car round by path.
 */
public class CoasterCar extends Minecart {
    static final double LIFT = 0.30, LAUNCH = 0.40, BRAKED = 0.12;
    public static final int MAX_CARS = 6;
    public static final double SPACING = 1.25;

    private static final EntityDataAccessor<Integer> LEADER = SynchedEntityData.defineId(CoasterCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(CoasterCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<BlockPos>> LOOP = SynchedEntityData.defineId(CoasterCar.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Float> LOOP_T = SynchedEntityData.defineId(CoasterCar.class, EntityDataSerializers.FLOAT);

    private UUID owner, leaderId;
    private int loopSign = 1;
    private double loopSpeed;
    private BlockPos doneLoop;
    public final CoasterTrail trail = new CoasterTrail();
    /** drawn orientation while following or looping */
    public float ridePitch, prevRidePitch, rideYaw;
    public float bank, prevBank;

    public CoasterCar(EntityType<?> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LEADER, -1).define(SLOT, 0).define(LOOP, Optional.empty()).define(LOOP_T, 0f);
    }

    @Override protected Item getDropItem() { return Rides.COASTER_CAR.get(); }
    @Override public ItemStack getPickResult() { return new ItemStack(Rides.COASTER_CAR.get()); }
    @Override public double getSlopeAdjustment() { return 0.020; }

    public UUID owner() { return owner; }
    public void setOwner(UUID id) { owner = id; }
    public boolean mine(Player p) { return owner == null || owner.equals(p.getUUID()) || p.hasPermissions(2); }
    public int slot() { return entityData.get(SLOT); }
    public boolean following() { return entityData.get(LEADER) >= 0 || leaderId != null; }
    public boolean looping() { return entityData.get(LOOP).isPresent(); }

    public CoasterCar leader() {
        if (!level().isClientSide) return leaderId != null && level() instanceof ServerLevel sl && sl.getEntity(leaderId) instanceof CoasterCar c ? c : null;
        return level().getEntity(entityData.get(LEADER)) instanceof CoasterCar c ? c : null;
    }

    /** the front car of this car's train (itself when alone) */
    public CoasterCar front() { CoasterCar l = leader(); return l == null ? this : l; }

    /** the cars behind a front car, in order */
    public List<CoasterCar> followers() {
        List<CoasterCar> out = new ArrayList<>(level().getEntitiesOfClass(CoasterCar.class, getBoundingBox().inflate(MAX_CARS * SPACING + 8),
                c -> c != this && c.leader() == this));
        out.sort(java.util.Comparator.comparingInt(CoasterCar::slot));
        return out;
    }

    void follow(CoasterCar front, int slot) {
        leaderId = front == null ? null : front.getUUID();
        entityData.set(LEADER, front == null ? -1 : front.getId());
        entityData.set(SLOT, front == null ? 0 : slot);
    }

    @Override protected void applyNaturalSlowdown() {
        double k = isVehicle() ? 0.997 : 0.995;
        setDeltaMovement(getDeltaMovement().multiply(k, 0.0, k));
    }

    @Override public void push(Entity e) {
        if (e instanceof CoasterCar c && c.front() == front()) return;   // a train does not shove itself apart
        if (following() || looping()) return;
        super.push(e);
    }

    @Override public InteractionResult interact(Player p, InteractionHand hand) {
        if (!Rides.on() && !p.isSecondaryUseActive()) {
            if (!level().isClientSide) p.displayClientMessage(Component.literal(Rides.OFF), true);
            return InteractionResult.CONSUME;
        }
        ItemStack held = p.getItemInHand(hand);
        if (held.is(Rides.COASTER_CAR.get())) {
            if (!level().isClientSide) p.displayClientMessage(Component.literal(couple(p, held)), true);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.interact(p, hand);
    }

    /** puts the car in the hand onto the back of this train */
    String couple(Player p, ItemStack held) {
        CoasterCar front = front();
        if (!front.mine(p)) return "This coaster belongs to someone else.";
        if (front.looping()) return "Wait for the train to leave the loop.";
        if (front.getDeltaMovement().horizontalDistance() > 0.05) return "Wait for the train to stop.";
        int slot = front.followers().size() + 1;
        if (slot >= MAX_CARS) return "A train is " + MAX_CARS + " cars at most.";
        double back = slot * SPACING;
        if (front.trail.length() < back && !front.layBack(p.getLookAngle(), back + 0.5)) return "Not enough straight track behind the train.";
        CoasterTrail.Node n = front.trail.at(back);
        if (n == null || !(level() instanceof ServerLevel sl)) return "Not enough track behind the train.";
        CoasterCar car = Rides.CAR.get().create(sl);
        if (car == null) return "";
        car.setPos(n.at().x, n.at().y, n.at().z);
        car.setYRot(n.yaw());
        car.rideYaw = n.yaw();
        car.owner = front.owner;
        car.follow(front, slot);
        sl.addFreshEntity(car);
        if (!p.getAbilities().instabuild) held.shrink(1);
        return "Car added: " + (slot + 1) + " in the train. You face the way it will go.";
    }

    /** seeds the trail backwards along the rails, away from where the builder is looking */
    boolean layBack(Vec3 look, double length) {
        BlockPos at = getCurrentRailPosition();
        BlockState s = level().getBlockState(at);
        if (!(s.getBlock() instanceof BaseRailBlock rail)) return false;
        RailShape shape = rail.getRailDirection(s, level(), at, this);
        Direction[] ends = ends(shape);
        Direction go = ends[0].getStepX() * look.x + ends[0].getStepZ() * look.z < ends[1].getStepX() * look.x + ends[1].getStepZ() * look.z ? ends[0] : ends[1];
        float yaw = yawOf(-go.getStepX(), -go.getStepZ());
        List<Vec3> pts = new ArrayList<>();
        pts.add(position());
        double got = 0;
        BlockPos from = at;
        while (got < length) {
            BlockPos next = from.relative(go);
            if (!BaseRailBlock.isRail(level(), next)) next = BaseRailBlock.isRail(level(), next.above()) ? next.above() : next.below();
            BlockState n = level().getBlockState(next);
            if (!(n.getBlock() instanceof BaseRailBlock r)) return false;
            RailShape ns = r.getRailDirection(n, level(), next, this);
            Direction[] e = ends(ns);
            Direction in = go.getOpposite(), out = e[0] == in ? e[1] : e[1] == in ? e[0] : null;
            if (out == null) return false;
            Vec3 p = new Vec3(next.getX() + 0.5, next.getY() + 0.0625 + (ns.isAscending() ? 0.5 : 0), next.getZ() + 0.5);
            got += p.distanceTo(pts.get(pts.size() - 1));
            pts.add(p);
            from = next;
            go = out;
        }
        CoasterTrail fresh = trail;
        fresh.clear();
        for (int i = pts.size() - 1; i >= 0; i--) fresh.add(pts.get(i), yaw, 0);
        return fresh.length() >= length - 0.5;
    }

    private static Direction[] ends(RailShape s) {
        return switch (s) {
            case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH -> new Direction[]{Direction.NORTH, Direction.SOUTH};
            case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> new Direction[]{Direction.EAST, Direction.WEST};
            case SOUTH_EAST -> new Direction[]{Direction.SOUTH, Direction.EAST};
            case SOUTH_WEST -> new Direction[]{Direction.SOUTH, Direction.WEST};
            case NORTH_WEST -> new Direction[]{Direction.NORTH, Direction.WEST};
            case NORTH_EAST -> new Direction[]{Direction.NORTH, Direction.EAST};
        };
    }

    static float yawOf(double x, double z) { return (float) (Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90; }

    @Override public boolean hurt(DamageSource s, float amount) {
        if (!level().isClientSide && Rides.on() && owner != null) {
            // only its owner takes it apart: not other players, their arrows, or a blast
            if (!(s.getEntity() instanceof Player p)) return false;
            if (!mine(p)) { p.displayClientMessage(Component.literal("This coaster belongs to someone else."), true); return false; }
        }
        return super.hurt(s, amount);
    }

    @Override public void remove(RemovalReason why) {
        if (!level().isClientSide && why.shouldDestroy() && !isRemoved()) {
            CoasterCar front = leader();
            if (front == null) for (CoasterCar c : followers()) c.follow(null, 0);
            else for (CoasterCar c : front.followers()) if (c != this && c.slot() > slot()) c.follow(front, c.slot() - 1);
        }
        super.remove(why);
    }

    @Override public void tick() {
        prevRidePitch = ridePitch;
        prevBank = bank;
        if (following() && followTick()) { bankTick(); return; }
        if (looping() && loopTick()) return;
        ridePitch = prevRidePitch = 0;
        super.tick();
        if (isRemoved()) return;
        if (!level().isClientSide && Rides.on()) trackWork();
        Vec3 m = position().subtract(xOld, yOld, zOld);
        if (m.horizontalDistanceSqr() > 1e-4) rideYaw = yawOf(m.x, m.z);
        trail.add(position(), rideYaw, (float) Math.toDegrees(Mth.atan2(m.y, Math.max(1e-4, m.horizontalDistance()))));
        bankTick();
    }

    /** a car behind the front one: it stands on the front car's trail. False = run this tick as an ordinary car */
    private boolean followTick() {
        CoasterCar front = leader();
        if (front == null || front.isRemoved()) {
            if (level().isClientSide) return false;
            baseTick();
            return true;   // the front car is not loaded yet: wait where it is
        }
        if (!level().isClientSide && entityData.get(LEADER) != front.getId()) entityData.set(LEADER, front.getId());
        xo = getX(); yo = getY(); zo = getZ(); xOld = xo; yOld = yo; zOld = zo; yRotO = getYRot(); xRotO = getXRot();
        baseTick();
        CoasterTrail.Node n = front.trail.at(slot() * SPACING);
        if (n == null) return true;
        setDeltaMovement(n.at().subtract(position()));
        setPos(n.at().x, n.at().y, n.at().z);
        rideYaw = n.yaw();
        setYRot(n.yaw());
        ridePitch = prevRidePitch + Mth.wrapDegrees(n.pitch() - prevRidePitch);
        return true;
    }

    private boolean loopTick() {
        BlockPos at = entityData.get(LOOP).orElse(null);
        BlockState s = at == null ? null : level().getBlockState(at);
        if (s == null || !(s.getBlock() instanceof CoasterLoopBlock)) {
            if (!level().isClientSide) entityData.set(LOOP, Optional.empty());
            return false;
        }
        Direction d = s.getValue(CoasterLoopBlock.FACING);
        xo = getX(); yo = getY(); zo = getZ(); xOld = xo; yOld = yo; zOld = zo; yRotO = getYRot(); xRotO = getXRot();
        baseTick();
        float t = entityData.get(LOOP_T);
        if (!level().isClientSide) {
            // slower over the top, as a real one is
            double v = Math.max(0.2, loopSpeed - 0.14 * (1 - Math.cos(2 * Math.PI * t)) / 2);
            t += (float) (loopSign * v / CoasterLoopBlock.LENGTH);
            if (t >= 1 || t <= 0) {
                Direction out = loopSign > 0 ? d : d.getOpposite();
                double speed = loopSpeed * 0.95;
                entityData.set(LOOP, Optional.empty());
                setPos(at.getX() + 0.5 + out.getStepX() * 0.5, at.getY() + 0.0625, at.getZ() + 0.5 + out.getStepZ() * 0.5);
                setDeltaMovement(out.getStepX() * speed, 0, out.getStepZ() * speed);
                doneLoop = at;
                ridePitch = prevRidePitch = 0;
                return true;
            }
            entityData.set(LOOP_T, t);
        }
        Vec3 p = CoasterLoopBlock.point(d, t).add(at.getX(), at.getY(), at.getZ());
        setDeltaMovement(p.subtract(position()));
        setPos(p.x, p.y, p.z);
        rideYaw = d.toYRot();
        setYRot(rideYaw);
        ridePitch = prevRidePitch + Mth.wrapDegrees(CoasterLoopBlock.pitch(t) - prevRidePitch);
        trail.add(p, rideYaw, ridePitch);
        return true;
    }

    /** turns are banked: the car rolls toward the inside of the curve it is on */
    private void bankTick() {
        float want = 0;
        BlockPos at = getCurrentRailPosition();
        BlockState s = level().getBlockState(at);
        if (s.getBlock() instanceof BaseRailBlock rail) {
            RailShape shape = rail.getRailDirection(s, level(), at, this);
            double cx = shape == RailShape.SOUTH_EAST || shape == RailShape.NORTH_EAST ? 1 : 0, cz = shape == RailShape.SOUTH_EAST || shape == RailShape.SOUTH_WEST ? 1 : 0;
            if (shape.ordinal() >= RailShape.SOUTH_EAST.ordinal()) {
                double rx = -Math.cos(rideYaw * Mth.DEG_TO_RAD), rz = -Math.sin(rideYaw * Mth.DEG_TO_RAD);   // the rider's right
                want = (at.getX() + cx - getX()) * rx + (at.getZ() + cz - getZ()) * rz > 0 ? 25 : -25;
            }
        }
        bank += (want - bank) * 0.35f;
    }

    private void trackWork() {
        BlockPos at = getCurrentRailPosition();
        BlockState s = level().getBlockState(at);
        if (doneLoop != null && !doneLoop.equals(at)) doneLoop = null;
        if (!(s.getBlock() instanceof CoasterPartBlock part)) return;
        RailShape shape = s.getValue(CoasterPartBlock.SHAPE);
        Vec3 v = getDeltaMovement();
        double speed = v.horizontalDistance();
        boolean alongX = shape == RailShape.EAST_WEST || shape == RailShape.ASCENDING_EAST || shape == RailShape.ASCENDING_WEST;
        Entity rider = getFirstPassenger();
        boolean go = rider instanceof Player p && p.zza > 0;
        if (part.role == CoasterPartBlock.Role.STATION) for (CoasterCar c : followers()) {
            if (c.getFirstPassenger() instanceof Player p && p.zza > 0) { go = true; if (rider == null) rider = p; }
        }
        // which way along the piece: the way it is going, or the way the rider looks
        double way = alongX ? v.x : v.z;
        if (speed < 0.02) way = rider == null ? 0 : alongX ? rider.getLookAngle().x : rider.getLookAngle().z;
        double dir = way < 0 ? -1 : 1;
        switch (part.role) {
            case LIFT -> {
                if (shape.isAscending()) dir = shape == RailShape.ASCENDING_EAST || shape == RailShape.ASCENDING_SOUTH ? 1 : -1;
                else if (speed < 0.02 && rider == null) return;   // an empty car left on a flat piece of chain stays there
                double along = (alongX ? v.x : v.z) * dir;
                if (along < LIFT) set(alongX, dir * LIFT, v.y);
            }
            case STATION -> {
                if (go) { if (speed < LAUNCH) set(alongX, dir * LAUNCH, v.y); }
                else if (speed > 0.03) setDeltaMovement(v.x * 0.55, v.y, v.z * 0.55);
                else setDeltaMovement(0, v.y, 0);
            }
            case BRAKE -> { if (speed > BRAKED) setDeltaMovement(v.x * BRAKED / speed, v.y, v.z * BRAKED / speed); }
            case LOOP -> {
                if (at.equals(doneLoop) || speed < 0.02) return;
                if (speed < CoasterLoopBlock.MIN_SPEED) {
                    setDeltaMovement(-v.x, v.y, -v.z);
                    doneLoop = at;
                    if (rider instanceof Player p) p.displayClientMessage(Component.literal("Too slow for the loop: add a station or a drop before it."), true);
                    return;
                }
                Direction d = s.getValue(CoasterLoopBlock.FACING);
                loopSign = v.x * d.getStepX() + v.z * d.getStepZ() >= 0 ? 1 : -1;
                loopSpeed = Math.min(speed, 0.6);
                entityData.set(LOOP_T, loopSign > 0 ? 0.001f : 0.999f);
                entityData.set(LOOP, Optional.of(at.immutable()));
            }
        }
    }

    private void set(boolean alongX, double speed, double y) { setDeltaMovement(alongX ? speed : 0, y, alongX ? 0 : speed); }

    /** upside down at the top of a loop the rider hangs under the car */
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions dims, float scale) {
        Vec3 o = super.getPassengerAttachmentPoint(e, dims, scale);
        if (!looping()) return o;
        double c = Math.cos(ridePitch * Mth.DEG_TO_RAD);
        return o.add(0, -(1 - c) * 0.7, 0);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (owner != null) t.putUUID("Owner", owner);
        if (leaderId != null) { t.putUUID("Leader", leaderId); t.putInt("Slot", slot()); }
        entityData.get(LOOP).ifPresent(p -> {
            t.putLong("Loop", p.asLong()); t.putFloat("LoopT", entityData.get(LOOP_T)); t.putDouble("LoopV", loopSpeed); t.putInt("LoopSign", loopSign);
        });
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        leaderId = t.hasUUID("Leader") ? t.getUUID("Leader") : null;
        entityData.set(SLOT, t.getInt("Slot"));
        if (t.contains("Loop")) {
            entityData.set(LOOP, Optional.of(BlockPos.of(t.getLong("Loop"))));
            entityData.set(LOOP_T, t.getFloat("LoopT")); loopSpeed = t.getDouble("LoopV"); loopSign = t.getInt("LoopSign");
        }
    }
}
