/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Shop forklift: raise/lower the forks, pick a crate block (chest, barrel, any loose block) up and carry it. */
public class Forklift extends LandVehicle {
    protected static final EntityDataAccessor<Float> FORK = SynchedEntityData.defineId(Forklift.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<BlockState> CARGO = SynchedEntityData.defineId(Forklift.class, EntityDataSerializers.BLOCK_STATE);
    public static final double MAX_FORK = 2.6; // blocks
    private CompoundTag cargoTag;
    public float visFork, prevVisFork;

    public Forklift(EntityType<?> type, Level level) { super(type, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(FORK, 0f); b.define(CARGO, Blocks.AIR.defaultBlockState()); }
    public float fork() { return entityData.get(FORK); }
    public BlockState cargo() { return entityData.get(CARGO); }
    /** dev/test only: set the fork height and carried block */
    public void devSet(float fork, BlockState cargo) { entityData.set(FORK, fork); entityData.set(CARGO, cargo); }

    @Override public float maxHealth() { return 50; }
    @Override public double maxSpeed() { return 0.33; }
    @Override public double accel() { return 0.016; }
    @Override public double turnRate() { return 5.5; }
    @Override public float wheelRadiusPx() { return 5.5f; }
    @Override public int maxSeats() { return 1; }
    @Override public Item vehicleItem() { return Vehicles.FORKLIFT_ITEM.get(); }
    @Override public float engineSoundPitch() { return 0.95f; }
    @Override public float hornPitch() { return 2.2f; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.34, -0.38); }
    @Override public float modelScale() { return 1.2f; }
    @Override public double cullRadius() { return 3.0; }

    /** world cell the forks hold a block in */
    private BlockPos cargoCell() {
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        Vec3 p = position().add(new Vec3(0, fork() * MAX_FORK + 0.52, 2.0).scale(modelScale()).yRot((float) yr));
        return BlockPos.containing(p);
    }

    @Override protected void serverTick() {
        super.serverTick();
        if (getControllingPassenger() != null) {
            float f = fork();
            if ((inFlags & IN_UP) != 0) f += 0.012f;
            if ((inFlags & IN_DOWN) != 0) f -= 0.012f;
            f = Mth.clamp(f, 0, 1);
            if (f != fork()) entityData.set(FORK, f);
        }
    }
    @Override protected void aiUpdate() {
        float t = aiPitch; // dev: fork target 0..1
        if (aiPitch != 0) entityData.set(FORK, Mth.clamp(fork() + Math.signum(t - fork()) * 0.01f, 0, 1));
    }

    @Override protected void onInputEdges(ServerPlayer p, int edges) {
        if ((edges & IN_ACTION) == 0) return;
        if (cargo().isAir()) pickUp(p); else drop(p);
    }

    private boolean allowed(ServerPlayer p, BlockPos pos, BlockState st) {
        if (st.isAir() || st.getDestroySpeed(level(), pos) < 0 || st.getDestroySpeed(level(), pos) > 12) return false;
        if (!st.getFluidState().isEmpty()) return false;
        if (BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("indcomplex") && !(st.getBlock() instanceof net.indcomplex.satellite.SatelliteBlock) && level().getBlockEntity(pos) != null) return false;
        return Hooks.canBuild.can(p, pos);
    }

    private void pickUp(ServerPlayer p) {
        BlockPos pos = net.indcomplex.satellite.SatelliteBlock.base(level(), cargoCell());   // 043: a satellite by either half
        BlockState st = level().getBlockState(pos);
        if (!allowed(p, pos, st)) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.forklift_nothing", "Line the forks up with a crate and press the action key"), true); return; }
        BlockEntity be = level().getBlockEntity(pos);
        cargoTag = null;
        if (be != null) {
            cargoTag = be.saveWithFullMetadata(registryAccess());
            if (be instanceof Clearable c) c.clearContent();
        }
        level().removeBlock(pos, false);
        entityData.set(CARGO, st);
        playSound(SoundEvents.ITEM_PICKUP, 0.8f, 0.6f);
    }
    private void drop(ServerPlayer p) {
        BlockPos pos = cargoCell();
        BlockState here = level().getBlockState(pos);
        if (!here.canBeReplaced() || !Hooks.canBuild.can(p, pos)) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.forklift_blocked", "No room to set the crate down here"), true); return; }
        if (cargo().getBlock() instanceof net.indcomplex.satellite.SatelliteBlock) {   // 043: two cells high
            if (!Hooks.canBuild.can(p, pos.above()) || !net.indcomplex.satellite.SatelliteBlock.setDown(level(), pos, cargo(), cargoTag)) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.forklift_blocked", "No room to set the crate down here"), true); return; }
        } else level().setBlock(pos, cargo(), 3);
        if (cargoTag != null && level().getBlockEntity(pos) != null) level().getBlockEntity(pos).loadWithComponents(cargoTag, registryAccess());
        cargoTag = null;
        entityData.set(CARGO, Blocks.AIR.defaultBlockState());
        playSound(SoundEvents.ANVIL_PLACE, 0.4f, 1.3f);
    }

    @Override protected void dropContents(net.minecraft.server.level.ServerLevel sl) {
        if (!cargo().isAir()) {
            BlockPos pos = blockPosition().above();
            if (cargo().getBlock() instanceof net.indcomplex.satellite.SatelliteBlock sat) {   // 043: set down whole, or dropped as its item
                if (!net.indcomplex.satellite.SatelliteBlock.setDown(sl, pos, cargo(), cargoTag)) net.minecraft.world.level.block.Block.popResource(sl, pos, cargoTag == null || !cargoTag.contains("item") ? new ItemStack(sat) : ItemStack.parseOptional(registryAccess(), cargoTag.getCompound("item")));
                entityData.set(CARGO, Blocks.AIR.defaultBlockState());
                cargoTag = null;
                return;
            }
            if (sl.getBlockState(pos).canBeReplaced()) { sl.setBlock(pos, cargo(), 3); if (cargoTag != null && sl.getBlockEntity(pos) != null) sl.getBlockEntity(pos).loadWithComponents(cargoTag, registryAccess()); }
            entityData.set(CARGO, Blocks.AIR.defaultBlockState());
        }
    }
    @Override protected boolean packUp(net.minecraft.world.entity.player.Player player) {
        if (!cargo().isAir()) { player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.vehicle_not_empty", "Set the crate down first"), true); return true; }
        return super.packUp(player);
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putFloat("Fork", fork());
        if (!cargo().isAir()) { t.put("Cargo", NbtUtils.writeBlockState(cargo())); if (cargoTag != null) t.put("CargoTag", cargoTag); }
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(FORK, t.getFloat("Fork"));
        if (t.contains("Cargo")) { entityData.set(CARGO, NbtUtils.readBlockState(level().holderLookup(net.minecraft.core.registries.Registries.BLOCK), t.getCompound("Cargo"))); if (t.contains("CargoTag")) cargoTag = t.getCompound("CargoTag"); }
    }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        prevVisFork = visFork;
        visFork += (fork() - visFork) * 0.25f;
    }
}
