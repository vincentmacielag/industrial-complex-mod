/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.economy.Bank;
import net.indcomplex.karts.Karts;
import net.indcomplex.vehicles.LandVehicle;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The open-wheel race car: much the fastest thing on wheels, grips harder the faster it goes, useless off the road.
 * Its tyres wear out; four Kart Tires clicked onto it are a pit stop. Its owner can offer it for hire.
 */
public class RaceCar extends LandVehicle implements Ride {
    public static final double TOP = 1.25, OFF_ROAD_TOP = 0.55;
    /** blocks a set of tyres lasts, and how long the change takes */
    public static final double TYRE_LIFE = 9000;
    public static final int PIT_TICKS = 60, TYRES = 4;
    /** one hire: five minutes */
    public static final int HIRE_TICKS = 6000;
    public static final int[] PRICES = {0, 50, 100, 250, 500};
    private static final EntityDataAccessor<Float> WEAR = SynchedEntityData.defineId(RaceCar.class, EntityDataSerializers.FLOAT);
    /** true while it must not drive: tyres off, or the hire is over */
    private static final EntityDataAccessor<Boolean> HELD = SynchedEntityData.defineId(RaceCar.class, EntityDataSerializers.BOOLEAN);

    private Vec3 tickSpot;
    private double driven;
    private int pit;
    private UUID owner, renter, asked;
    private int price;
    private long hireEnds, askedAt;

    public RaceCar(EntityType<?> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(WEAR, 0f).define(HELD, false);
    }

    private boolean offRoad() { return onGround() && RideBike.soft(getBlockStateOn()); }
    /** 0 new, 1 bald */
    public float wear() { return entityData.get(WEAR); }
    public void setWear(float w) { entityData.set(WEAR, Math.max(0, Math.min(1, w))); }
    public UUID owner() { return owner; }
    public void setOwner(UUID id) { owner = id; }
    public int price() { return price; }
    public void setPrice(int p) { price = p; }
    private boolean mine(Player p) { return owner == null || owner.equals(p.getUUID()) || p.hasPermissions(2); }

    @Override public float tank() { return 40f; }
    @Override public float runMinutes() { return 15f; }
    @Override public double serverSpeed() { return driven; }
    @Override public double topSpeed() { return TOP; }

    @Override public float maxHealth() { return 40; }
    @Override public double maxSpeed() {
        if (entityData.get(HELD)) return 0.0001;
        // tyres past half worn start to cost speed, a quarter of it when bald
        return (offRoad() ? OFF_ROAD_TOP : TOP) * (1 - 0.5 * Math.max(0, wear() - 0.5));
    }
    @Override public double accel() { return entityData.get(HELD) ? 0 : 0.040 * (1 - 0.3 * wear()); }
    @Override public double turnRate() { return 4.5 * (1 - 0.25 * wear()); }
    /** downforce: the share of sideways speed kept falls as it goes faster; worn tyres keep more of it */
    @Override protected double grip() {
        if (offRoad()) return 0.80;
        double fast = Math.min(1, getDeltaMovement().horizontalDistance() / TOP);
        return 0.40 - 0.20 * fast + 0.40 * wear();
    }
    @Override public float stepHeight() { return 0.6f; }
    @Override public float wheelRadiusPx() { return 6f; }
    @Override public int maxSeats() { return 1; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.28 - 0.6875, -0.25); }
    @Override public double cullRadius() { return 3.0; }
    @Override public float cameraDistance() { return 4.5f; }
    @Override public float chaseDistance() { return cameraDistance(); }
    @Override public boolean cockpitFrame() { return false; }

    static Item tyre() { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "kart_tire")); }

    @Override protected InteractionResult useVehicle(Player p, InteractionHand hand, Vec3 local) {
        if (!level().isClientSide && !p.isSecondaryUseActive() && !Rides.on()) {
            p.displayClientMessage(Component.literal(Rides.OFF), true);
            return InteractionResult.CONSUME;
        }
        ItemStack held = p.getItemInHand(hand);
        boolean tyres = held.is(tyre()), rentKey = p.isSecondaryUseActive() && held.is(Items.GOLD_INGOT);
        if (Rides.on() && (tyres || rentKey || !p.isSecondaryUseActive())) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (tyres) { say(p, startPit(p, held)); return InteractionResult.CONSUME; }
            if (rentKey) { say(p, nextPrice(p)); return InteractionResult.CONSUME; }
            if (price > 0 && !mine(p) && p instanceof ServerPlayer sp) {
                String no = hire(sp);
                if (no != null) { say(p, no); return InteractionResult.CONSUME; }
            }
        }
        return super.useVehicle(p, hand, local);
    }

    private static void say(Player p, String s) { p.displayClientMessage(Component.literal(s), true); }

    String startPit(Player p, ItemStack held) {
        if (pit > 0) return "The tyres are being changed.";
        if (driven > 0.03) return "Stop the car first.";
        if (wear() < 0.02f) return "These tyres are new.";
        if (!p.getAbilities().instabuild) {
            if (held.getCount() < TYRES) return "A pit stop takes " + TYRES + " Kart Tires in your hand.";
            held.shrink(TYRES);
        }
        pit = PIT_TICKS;
        entityData.set(HELD, true);
        playSound(SoundEvents.ANVIL_USE, 0.8f, 1.7f);
        return "Pit stop...";
    }

    String nextPrice(Player p) {
        if (owner == null) return "Pick this car up and set it down again to make it yours first.";
        if (!mine(p)) return "Only the owner sets the hire price.";
        int i = 0;
        while (i < PRICES.length - 1 && PRICES[i] != price) i++;
        price = PRICES[(i + 1) % PRICES.length];
        return price == 0 ? "Not for hire." : "For hire: $" + price + " for " + HIRE_TICKS / 1200 + " minutes. Others right-click it to pay.";
    }

    /** null = paid for, let them in; otherwise what to tell them */
    String hire(ServerPlayer p) {
        long now = level().getGameTime();
        if (renter != null && now < hireEnds) return renter.equals(p.getUUID()) ? null : "Someone else has hired this car.";
        if (!getPassengers().isEmpty()) return "Someone is in this car.";
        if (!p.getUUID().equals(asked) || now - askedAt > 200) {
            asked = p.getUUID(); askedAt = now;
            return "Hire this car: $" + price + " for " + HIRE_TICKS / 1200 + " minutes. Right-click again to pay.";
        }
        if (!Bank.charge(p, price, "Race car hire")) return "You need $" + price + " to hire this car.";
        Bank.pay(p.server, owner, price, "Your race car was hired");
        renter = p.getUUID(); hireEnds = now + HIRE_TICKS; asked = null;
        entityData.set(HELD, false);
        return null;
    }

    /** someone else has paid for it and their time is still running: the owner cannot take it from under them */
    private boolean paidFor() { return !level().isClientSide && renter != null && !renter.equals(owner) && level().getGameTime() < hireEnds; }

    @Override protected boolean packUp(Player p) {
        if (paidFor()) { say(p, "It is hired: you can take it when the time is up."); return false; }
        if (price > 0 && !mine(p)) {
            if (!level().isClientSide) say(p, "This car is its owner's hire car.");
            return true;
        }
        return super.packUp(p);
    }

    @Override public boolean hurt(DamageSource s, float amount) {
        if (!level().isClientSide && price > 0 && !(s.getEntity() instanceof Player p && mine(p))) return false;
        if (paidFor() && s.getEntity() instanceof Player) return false;
        return super.hurt(s, amount);
    }

    @Override public Item vehicleItem() { return Rides.RACE_CAR_ITEM.get(); }
    @Override public float engineSoundPitch() { return 1.1f; }
    @Override public float hornPitch() { return 1.8f; }
    @Override public SoundEvent engineSound() { return Rides.RACE_CAR_SOUND.get(); }
    @Override public void stampHealth(ItemStack st, float hp) {
        Ride.stamp(this, st, hp);
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putFloat("Tyres", wear()));
    }
    @Override public void onPlaced(Player p) {
        Ride.restore(this, p);
        ItemStack st = p.getMainHandItem().is(vehicleItem()) ? p.getMainHandItem() : p.getOffhandItem();
        CustomData cd = st.is(vehicleItem()) ? st.get(DataComponents.CUSTOM_DATA) : null;
        if (cd != null) setWear(cd.copyTag().getFloat("Tyres"));
        owner = p.getUUID();
    }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putFloat("Tyres", wear());
        if (owner != null) t.putUUID("CarOwner", owner);
        t.putInt("Hire", price);
        if (renter != null) { t.putUUID("Renter", renter); t.putLong("HireEnds", hireEnds); }
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        setWear(t.getFloat("Tyres"));
        owner = t.hasUUID("CarOwner") ? t.getUUID("CarOwner") : null;
        price = t.getInt("Hire");
        renter = t.hasUUID("Renter") ? t.getUUID("Renter") : null;
        hireEnds = t.getLong("HireEnds");
    }

    @Override protected void serverTick() {
        Vec3 here = position();
        double moved = tickSpot == null ? 0 : Math.min(Math.hypot(here.x - tickSpot.x, here.z - tickSpot.z), 3 * TOP);
        if (tickSpot != null) driven = driven * 0.9 + moved * 0.1;
        tickSpot = here;
        super.serverTick();
        if (moved > 0.05 && !getPassengers().isEmpty()) wearBy(moved);
        if (pit > 0 && --pit == 0) {
            setWear(0);
            entityData.set(HELD, false);
            playSound(SoundEvents.ANVIL_USE, 0.8f, 2.0f);
            for (Player p : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(6))) say(p, "New tyres on. Go!");
        }
        if (renter != null) hireTick();
    }

    private void hireTick() {
        long left = hireEnds - level().getGameTime();
        Entity in = getFirstPassenger();
        if (in instanceof Player p && p.getUUID().equals(renter)) {
            if (left > 0 && left <= 600 && left % 200 == 0) say(p, "Hire ends in " + left / 20 + " seconds.");
            if (left <= 0) {
                if (pit == 0) entityData.set(HELD, true);
                if (driven < 0.08) { say(p, "Your hire is over."); p.stopRiding(); renter = null; entityData.set(HELD, pit > 0); }
            }
        } else if (left <= 0) { renter = null; entityData.set(HELD, pit > 0); }
    }

    void wearBy(double blocks) {
        float before = wear();
        setWear(before + (float) (blocks / TYRE_LIFE));
        float now = wear();
        if (getFirstPassenger() instanceof Player p) {
            if (before < 0.75f && now >= 0.75f) say(p, "Tyres are three quarters worn: pit soon (4 Kart Tires).");
            else if (before < 1f && now >= 1f) say(p, "The tyres are gone: pit now.");
            else if (tickCount % 100 == 0 && now >= 0.5f) say(p, "Tyres " + Math.round((1 - now) * 100) + "%");
        }
    }
}
