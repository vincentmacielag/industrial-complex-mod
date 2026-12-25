/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.indcomplex.core.ModSounds;
import net.indcomplex.vehicles.LandVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Go-kart. One class for the gas and the electric kind; the entity type says which. Fuel (or charge) stays in the item. */
public class KartEntity extends LandVehicle {
    private Vec3 lastSpot, tickSpot;
    private double driven;

    public KartEntity(EntityType<?> type, Level level) { super(type, level); }

    public boolean electric() { return getType() == Karts.ELECTRIC.get(); }
    /** litres of fuel, or percent of charge */
    public float tank() { return electric() ? 100f : 8f; }
    /** minutes of running on a full tank or a full battery */
    public float runMinutes() { return electric() ? 15f : 20f; }
    @Override public boolean takesFuel() { return !electric(); }
    @Override public String fuelName() { return electric() ? "CHARGE" : "FUEL"; }

    @Override public float maxHealth() { return 25; }
    @Override public double maxSpeed() { return electric() ? 0.50 : 0.55; }
    @Override public double accel() { return electric() ? 0.040 : 0.030; }
    @Override public double turnRate() { return 7.0; }
    @Override protected double grip() { return 0.40; }
    @Override public float stepHeight() { return 0.6f; }
    @Override public float wheelRadiusPx() { return 3.2f; }
    @Override public int maxSeats() { return 1; }
    /** seat cushion 4 pixels above the ground (cushion top - 0.6875, the rider's feet) */
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.25 - 0.6875, -0.22); }
    @Override public double cullRadius() { return 2.0; }
    @Override public float cameraDistance() { return 3.5f; }
    /** low and close: the big-vehicle minimum would put the camera 9 blocks away */
    @Override public float chaseDistance() { return cameraDistance(); }
    /** first person shows the kart itself, a go-kart has no windscreen */
    @Override public boolean cockpitFrame() { return false; }
    /** blocks per tick as the server sees it, smoothed: a driven kart moves by packets between ticks */
    public double serverSpeed() { return driven; }

    private boolean rental() { return getTags().contains("indc_rental"); }
    public java.util.UUID renter() { return getPersistentData().hasUUID("indc_renter") ? getPersistentData().getUUID("indc_renter") : null; }
    public void rentOut(java.util.UUID who, long until, net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        addTag("indc_rental");
        getPersistentData().putUUID("indc_renter", who);
        getPersistentData().putLong("indc_until", until);
        getPersistentData().putIntArray("indc_box", new int[]{box.minX(), box.minZ(), box.maxX(), box.maxZ()});
        setFuel(tank());
    }
    public boolean rentalDropsNothing() { return rental() && wreckStack().isEmpty(); }
    @Override protected ItemStack wreckStack() { return rental() ? ItemStack.EMPTY : super.wreckStack(); }
    @Override protected boolean packUp(Player p) {
        if (!rental()) return super.packUp(p);
        if (!level().isClientSide) p.displayClientMessage(Component.literal("That is a rental kart."), true);
        return true;
    }
    private boolean rentalOver() {
        int[] b = getPersistentData().getIntArray("indc_box");
        boolean out = b.length == 4 && (getX() < b[0] - 8 || getZ() < b[1] - 8 || getX() > b[2] + 9 || getZ() > b[3] + 9);
        if (!out && level().getGameTime() < getPersistentData().getLong("indc_until")) return false;
        for (var rider : getPassengers()) if (rider instanceof Player p) p.displayClientMessage(Component.literal(out ? "You left the track: the rental is over." : "Your five minutes are up."), false);
        ejectPassengers();
        discard();
        return true;
    }

    // a rental takes no plates, fuel or parts (they would go with it) and cannot be shot out from under its renter
    @Override public InteractionResult interactAt(Player p, Vec3 vec, InteractionHand hand) {
        return rental() ? useVehicle(p, hand, Vec3.ZERO) : super.interactAt(p, vec, hand);
    }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float amount) {
        return !rental() && super.hurt(s, amount);
    }

    @Override protected InteractionResult useVehicle(Player p, InteractionHand hand, Vec3 local) {
        if (!level().isClientSide && rental() && !p.getUUID().equals(renter())) {
            p.displayClientMessage(Component.literal("That kart is rented to someone else."), true);
            return InteractionResult.CONSUME;
        }
        if (!level().isClientSide && !p.isSecondaryUseActive() && !Karts.on()) {   // sneak pick up still works
            p.displayClientMessage(Component.literal(Karts.OFF), true);
            return InteractionResult.CONSUME;
        }
        return super.useVehicle(p, hand, local);
    }
    @Override public Item vehicleItem() { return electric() ? Karts.ELECTRIC_ITEM.get() : Karts.GAS_ITEM.get(); }
    @Override public float engineSoundPitch() { return electric() ? 1.0f : 1.2f; }
    @Override public float hornPitch() { return 2.0f; }
    @Override public SoundEvent engineSound() { return electric() ? Karts.ELECTRIC_SOUND.get() : Karts.GAS_SOUND.get(); }

    @Override public void stampHealth(ItemStack st, float hp) {
        CompoundTag t = new CompoundTag();
        t.putFloat("Health", hp);
        t.putFloat("Fuel", fuel());
        t.putInt("Dmg", dmg());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    /** the item still holds the stack at this point, so its fuel and damage go back into the kart */
    @Override public void onPlaced(Player p) {
        ItemStack st = p.getMainHandItem().is(vehicleItem()) ? p.getMainHandItem() : p.getOffhandItem();
        if (!st.is(vehicleItem())) return;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return;
        CompoundTag t = cd.copyTag();
        if (t.contains("Fuel")) setFuel(t.getFloat("Fuel"));
        if (t.contains("Dmg")) setDmg(t.getInt("Dmg"));
    }

    @Override protected void serverTick() {
        Vec3 here = position();
        if (tickSpot != null) driven = driven * 0.9 + Math.min(Math.hypot(here.x - tickSpot.x, here.z - tickSpot.z), 3 * maxSpeed()) * 0.1;
        tickSpot = here;
        super.serverTick();
        if (rental() && !isRemoved()) {
            if (rentalOver()) return;
            if (tickCount % 20 == 0) setFuel(tank());
        }
        if (electric() && Karts.on() && !isRemoved() && tickCount % 20 == 0) {
            boolean still = lastSpot != null && lastSpot.distanceToSqr(position()) < 0.01;
            lastSpot = position();
            if (still) chargeStep();
        }
    }

    /** the self check's way to the shift + right-click pick up */
    void pickUp(Player p) { packUp(p); }

    /** one second of charging next to a charging station; a full charge takes one minute */
    boolean chargeStep() {
        if (fuel() >= tank() - 0.01f || burning()) return false;
        BlockPos at = blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 1, 2))) {
            if (!level().getBlockState(q).is(net.indcomplex.armor.Armor.STATION.get())) continue;
            setFuel(fuel() + tank() / 60f);
            if (getControllingPassenger() instanceof Player p)
                p.displayClientMessage(Component.literal("Charging " + Math.round(100 * fuel() / tank()) + "%"), true);
            return true;
        }
        return false;
    }
}
