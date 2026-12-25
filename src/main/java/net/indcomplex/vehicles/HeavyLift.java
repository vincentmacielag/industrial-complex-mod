/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Tandem-rotor heavy lifter: 2 pilots + 12 seats, rear ramp, winch sling (G) that hooks a vehicle or crate underneath and carries it. */
public class HeavyLift extends Helicopter {
    protected static final EntityDataAccessor<Integer> HOOKED = SynchedEntityData.defineId(HeavyLift.class, EntityDataSerializers.INT);
    public static final double CABLE = 3.0;
    private float yawOff;
    public HeavyLift(EntityType<?> type, Level level) { super(type, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(HOOKED, -1); }
    public int hookedId() { return entityData.get(HOOKED); }

    @Override public int variant() { return 3; }
    @Override public float maxHealth() { return 200; }
    @Override public float armor() { return 0.5f; }
    @Override protected double speedMul() { return hookedId() >= 0 ? 0.5 : 0.8; }
    @Override public int maxSeats() { return 14; }
    @Override public Item vehicleItem() { return Vehicles.HEAVY_HELI_ITEM.get(); }
    @Override public float modelScale() { return 1.5f; }
    @Override protected double[][] partSpec() { return new double[][]{{6.5, 3.4, 3.4}, {-6.5, 3.4, 3.4}, {-3.2, 3.2, 3.6}}; }
    @Override public double cullRadius() { return 20.0; }
    @Override protected double patrolAltitude() { return 30; }
    @Override protected Vec3 seatOffset(int i) {
        return switch (i) {
            case 0 -> new Vec3(0.5, 0.906, 4.3);
            case 1 -> new Vec3(-0.5, 0.906, 4.3);
            default -> { int k = i - 2; yield new Vec3(k % 2 == 0 ? 0.6 : -0.6, 0.0, 2.2 - (k / 2) * 1.1); }
        };
    }

    @Override protected void onInputEdges(ServerPlayer p, int edges) { if ((edges & IN_ACTION) != 0) toggleSling(p); }

    private boolean slingable(Entity e) {
        if (e == this || e.isRemoved() || !e.getPassengers().isEmpty()) return false;
        if (e instanceof VehicleBase vb) return !(vb instanceof Helicopter) && !(vb instanceof Fighter) && vb.slungBy == 0;
        String path = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        return path.contains("crate") || path.contains("cargo_box");
    }
    private void toggleSling(ServerPlayer p) {
        if (hookedId() >= 0) { release(); p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.sling_release", "Load released"), true); return; }
        Entity best = null; double bd = Double.MAX_VALUE;
        for (Entity e : level().getEntities(this, new AABB(getX() - 4.5, getY() - 18, getZ() - 4.5, getX() + 4.5, getY() - 0.5, getZ() + 4.5), this::slingable)) {
            double d = e.distanceToSqr(getX(), e.getY(), getZ());
            if (d < bd) { bd = d; best = e; }
        }
        if (best == null) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.sling_none", "Nothing under the hook - hover above a vehicle or crate"), true); return; }
        yawOff = Mth.wrapDegrees(best.getYRot() - getYRot());
        if (best instanceof VehicleBase vb) vb.slungBy = getId();
        entityData.set(HOOKED, best.getId());
        p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.sling_hook", "Load hooked"), true);
    }
    public void devSling() {
        if (hookedId() >= 0) { release(); return; }
        for (Entity e : level().getEntities(this, new AABB(getX() - 4.5, getY() - 18, getZ() - 4.5, getX() + 4.5, getY() - 0.5, getZ() + 4.5), this::slingable)) {
            yawOff = Mth.wrapDegrees(e.getYRot() - getYRot());
            if (e instanceof VehicleBase vb) vb.slungBy = getId();
            entityData.set(HOOKED, e.getId()); return;
        }
    }
    private void release() {
        Entity e = hookedId() >= 0 ? level().getEntity(hookedId()) : null;
        if (e instanceof VehicleBase vb) vb.slungBy = 0;
        if (e != null) e.setDeltaMovement(Vec3.ZERO);
        entityData.set(HOOKED, -1);
    }
    @Override public void remove(RemovalReason r) { if (!level().isClientSide && hookedId() >= 0) release(); super.remove(r); }

    @Override protected void serverTick() {
        super.serverTick();
        setFlag(F_DOORS, onGround() && getDeltaMovement().horizontalDistanceSqr() < 0.0004);
        if (hookedId() >= 0) {
            Entity e = level().getEntity(hookedId());
            if (e == null || e.isRemoved() || (e instanceof VehicleBase vb && vb.slungBy != getId() && vb.slungBy != 0)) { entityData.set(HOOKED, -1); return; }
            if (e instanceof VehicleBase vb) vb.slungBy = getId();
            e.setYRot(getYRot() + yawOff);
            e.setPos(getX(), getY() - 0.3 - CABLE - e.getBbHeight(), getZ());
            e.setDeltaMovement(Vec3.ZERO);
            e.fallDistance = 0;
        }
    }
}
