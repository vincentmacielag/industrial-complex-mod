/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles2;

import net.indcomplex.core.Hooks;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/** Pump state. Server pumps; the client only reads the synced display fields. */
public class FuelPumpBlockEntity extends BlockEntity {
    public long lastPump = -1000;      // game time of the last fill step
    public float session;             // litres in the current fill
    public float sessionCost;
    public float aimYaw;              // world yaw (deg) from pump to the vehicle being filled
    public float aimDist = 1.5f;      // blocks the nozzle reaches out
    public boolean placedByPlayer;    // only player-placed pumps next to a player barrel/tank dispense free
    private float price = 1f;

    public FuelPumpBlockEntity(BlockPos p, BlockState s) { super(Vehicles2.PUMP_BE.get(), p, s); }
    public boolean aviation() { return getBlockState().getValue(FuelPumpBlock.AVIATION); }
    public float price() { return price; }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putBoolean("Placed", placedByPlayer); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); placedByPlayer = t.getBoolean("Placed"); if (t.contains("L")) handleUpdateTag(t, r); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        t.putLong("L", lastPump); t.putFloat("S", session); t.putFloat("C", sessionCost); t.putFloat("Y", aimYaw); t.putFloat("D", aimDist); t.putFloat("P", price);
        return t;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) {
        lastPump = t.getLong("L"); session = t.getFloat("S"); sessionCost = t.getFloat("C"); aimYaw = t.getFloat("Y"); aimDist = t.getFloat("D"); price = t.getFloat("P");
    }
    private void sync() { setChanged(); level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    private boolean ownFuelNearby() {
        if (!placedByPlayer) return false;
        for (BlockPos q : BlockPos.betweenClosed(worldPosition.offset(-3, -1, -3), worldPosition.offset(3, 2, 3))) {
            var id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock());
            if (id.getNamespace().equals("indcomplex") && (id.getPath().equals("fuel_barrel") || id.getPath().contains("fuel_tank"))) return true;
        }
        return false;
    }
    private VehicleBase nearest() {
        Vec3 c = Vec3.atCenterOf(worldPosition);
        boolean av = aviation();
        return level.getEntitiesOfClass(VehicleBase.class, new AABB(worldPosition).inflate(6.0, 3.0, 6.0),
                        v -> !v.isRemoved() && !v.burning() && v.takesFuel() && V2.aircraft(v) == av && v.distanceToSqr(c) < 6.5 * 6.5)
                .stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(c))).orElse(null);
    }

    /** one fill step (called about every 4 ticks while the player holds right-click) */
    void pump(ServerPlayer p) {
        long now = level.getGameTime();
        if (now - lastPump < 3) return;
        VehicleBase v = nearest();
        if (v == null) {
            p.displayClientMessage(Component.literal(aviation() ? "Park an aircraft within a few blocks of the pump" : "Park a vehicle within a few blocks of the pump"), true);
            return;
        }
        float need = v.fuelCap() - v.fuel();
        if (need < 0.5f) { p.displayClientMessage(Component.literal("Tank full  " + (int) v.fuel() + " L"), true); if (now - lastPump < 40) { lastPump = now - 39; } return; }
        if (now - lastPump > 40) { session = 0; sessionCost = 0; }
        float step = Math.min(need, Mth.clamp(v.fuelCap() / 50f, 4f, 40f));
        price = (float) FuelPrice.price(level, aviation());
        boolean free = p.getAbilities().instabuild || ownFuelNearby();
        long cost = free ? 0 : Math.max(1, Math.round(step * price));
        if (cost > 0 && !Hooks.charge.charge(p, cost, aviation() ? "Aviation fuel" : "Fuel")) {
            p.displayClientMessage(Component.literal("Not enough money: " + cost + " per fill step").withStyle(net.minecraft.ChatFormatting.RED), true);
            return;
        }
        v.setFuel(v.fuel() + step);
        session += step; sessionCost += cost;
        lastPump = now;
        Vec3 d = v.position().subtract(Vec3.atCenterOf(worldPosition));
        aimYaw = (float) (Math.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        aimDist = (float) Mth.clamp(Math.hypot(d.x, d.z) - 1.0, 0.7, 2.6);
        sync();
        level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.35f, 0.5f + 0.2f * (v.fuel() / v.fuelCap()));
        p.displayClientMessage(Component.literal(String.format("Fuelling  %d/%d L   %s", (int) v.fuel(), (int) v.fuelCap(), free ? "free" : "$" + (long) sessionCost)), true);
        if (v.fuelCap() - v.fuel() < 0.5f) level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.6f, 1.6f);
    }

    /** fill a jerrycan from the pump (paid) */
    void fillCan(ServerPlayer p, ItemStack can) {
        long now = level.getGameTime();
        if (now - lastPump < 6) return;
        int have = JerrycanItem.litres(can), add = JerrycanItem.CAP - have;
        if (add <= 0) { p.displayClientMessage(Component.literal("Jerrycan is full"), true); return; }
        price = (float) FuelPrice.price(level, false);
        boolean free = p.getAbilities().instabuild || ownFuelNearby();
        long cost = free ? 0 : Math.max(1, Math.round(add * price));
        if (cost > 0 && !Hooks.charge.charge(p, cost, "Jerrycan fuel")) { p.displayClientMessage(Component.literal("Not enough money: " + cost).withStyle(net.minecraft.ChatFormatting.RED), true); return; }
        JerrycanItem.set(can, JerrycanItem.CAP);
        if (now - lastPump > 40) { session = 0; sessionCost = 0; }
        session += add; sessionCost += cost; lastPump = now; aimYaw = p.getYRot() + 180; aimDist = 1.3f;
        sync();
        level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.7f, 0.7f);
        p.displayClientMessage(Component.literal("Jerrycan filled: 20 L   " + (free ? "free" : "$" + cost)), true);
    }
}
