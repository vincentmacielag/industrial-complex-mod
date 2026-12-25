/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.vehicles.LandVehicle;
import net.indcomplex.vehicles.VehicleContainer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Planetary rover: six wheels, two seats, 27 cargo slots at the back, air while you sit in it. No fuel. */
public class Rover extends LandVehicle {
    public final VehicleContainer hold = new VehicleContainer(this, 27);
    private UUID placer;

    public Rover(EntityType<?> type, Level level) { super(type, level); }

    public static final int BATTERY = 12000, REACH = 8;
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> CHARGE =
            net.minecraft.network.syncher.SynchedEntityData.defineId(Rover.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    private int charge = BATTERY;
    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CHARGE, BATTERY);
        b.define(RIG, false);
    }
    // 040 moonsci: a Rover Science Rig in the locker folds out on the roof and surveys new ground while you drive
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> RIG =
            net.minecraft.network.syncher.SynchedEntityData.defineId(Rover.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    public boolean rig() { return entityData.get(RIG); }
    private boolean flat() { return net.indcomplex.moon2.Moon2.on() && entityData.get(CHARGE) <= 0; }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !net.indcomplex.moon2.Moon2.on()) return;
        var driver = getControllingPassenger();
        if (driver != null && getDeltaMovement().horizontalDistanceSqr() > 1.0e-4) charge = Math.max(0, charge - 1);
        if (tickCount % 20 != 0) return;
        boolean plugged = charge < BATTERY && plugged();
        if (plugged) charge = Math.min(BATTERY, charge + BATTERY / 40);
        entityData.set(CHARGE, charge);
        // 040 moonsci: below
        boolean rig = net.indcomplex.space.lab.Survey.fitted(this);
        if (rig != rig()) entityData.set(RIG, rig);
        String survey = rig && driver instanceof net.minecraft.server.level.ServerPlayer sp ? net.indcomplex.space.lab.Survey.drive(this, sp) : "";
        if (driver instanceof Player p) p.displayClientMessage(Component.literal("Rover battery " + (charge * 100 + BATTERY - 1) / BATTERY + "%"
                + (plugged ? ", charging" : charge <= 0 ? ": flat, it only crawls. Park by a Rover Charger." : "") + (survey.isEmpty() ? "" : "   " + survey)), true);
    }
    private boolean plugged() {
        var at = blockPosition();
        for (var p : net.minecraft.core.BlockPos.betweenClosed(at.offset(-REACH, -2, -REACH), at.offset(REACH, 2, REACH)))
            if (level().getBlockState(p).is(net.indcomplex.moon2.Moon2.CHARGER.get())) return true;
        return level() instanceof net.minecraft.server.level.ServerLevel lv && Base.inGarage(lv, at);
    }

    @Override public float maxHealth() { return 60; }
    @Override public double maxSpeed() { return flat() ? 0.06 : 0.40; }
    @Override public double accel() { return 0.020; }
    @Override public double turnRate() { return 5.0; }
    @Override public float stepHeight() { return 1.1f; }
    @Override public String fuelName() { return "CHARGE"; }
    @Override public float wheelRadiusPx() { return 5f; }
    @Override public int maxSeats() { return 2; }
    @Override public Item vehicleItem() { return Moonbase.ROVER_ITEM.get(); }
    @Override public boolean ownsStorage() { return true; }
    @Override public Container storage() { return hold; }
    @Override public boolean takesFuel() { return false; }
    @Override public boolean needsFuel() { return false; }
    @Override public float engineSoundPitch() { return 1.3f; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(i == 0 ? 0.35 : -0.35, 0.2, 0.1); }
    @Override public double cullRadius() { return 3.0; }
    @Override public boolean cockpitFrame() { return false; }

    @Override public void onPlaced(Player p) { placer = p.getUUID(); }

    @Override protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        if (!Moonbase.on() && !player.isSecondaryUseActive()) {   // sneak pick up still works
            if (!level().isClientSide) player.displayClientMessage(Component.literal(Moonbase.OFF), true);
            return InteractionResult.CONSUME;
        }
        if (player.isSecondaryUseActive() && placer != null && !placer.equals(player.getUUID()) && !player.hasPermissions(2)) {
            if (!level().isClientSide) player.displayClientMessage(Component.literal("Only whoever set it down can pick it up."), true);
            return InteractionResult.CONSUME;
        }
        if (!player.isSecondaryUseActive() && local.z < -0.8) {
            if (!level().isClientSide) player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, hold), Component.literal("Rover cargo")));
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.useVehicle(player, hand, local);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.put("Hold", hold.createTag(registryAccess()));
        t.putInt("Battery", charge);
        if (placer != null) t.putUUID("Placer", placer);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Hold")) hold.fromTag(t.getList("Hold", 10), registryAccess());
        if (t.hasUUID("Placer")) placer = t.getUUID("Placer");
        if (t.contains("Battery")) { charge = t.getInt("Battery"); entityData.set(CHARGE, charge); }
    }
}
