/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.nbt.CompoundTag;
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

/** Pickup truck: two seats and an 18-slot bed you load from the back. */
public class Pickup extends LandVehicle {
    protected static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(Pickup.class, EntityDataSerializers.INT);
    public static final int SLOTS = 18;
    public final VehicleContainer bed = new VehicleContainer(this, SLOTS);

    public Pickup(EntityType<?> type, Level level) {
        super(type, level);
        bed.addListener(c -> { if (!level().isClientSide) entityData.set(LOAD, bed.usedSlots()); });
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(LOAD, 0); }
    public int load() { return entityData.get(LOAD); }

    @Override public float maxHealth() { return 60; }
    @Override public double maxSpeed() { return 0.62; }
    @Override public double accel() { return 0.022; }
    @Override public double turnRate() { return 4.2; }
    @Override public int maxSeats() { return 2; }
    @Override public Item vehicleItem() { return Vehicles.PICKUP_ITEM.get(); }
    @Override public boolean ownsStorage() { return true; }
    @Override public Container storage() { return bed; }
    @Override public float engineSoundPitch() { return 0.75f; }
    @Override protected Vec3 seatOffset(int i) { return i == 0 ? new Vec3(0.38, 0.04, -0.12) : new Vec3(-0.38, 0.04, -0.12); }
    @Override public float modelScale() { return 1.1f; }
    @Override public double cullRadius() { return 4.0; }

    @Override protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        if (!player.isSecondaryUseActive() && local.z < -0.75) { // clicked on the bed
            if (!level().isClientSide) player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x2, id, inv, bed, 2),
                    Component.translatableWithFallback("container.indcomplex.truck_bed", "Truck Bed")));
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.useVehicle(player, hand, local);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.put("Bed", bed.createTag(registryAccess())); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Bed")) bed.fromTag(t.getList("Bed", 10), registryAccess());
    }
}
