/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The salvage submarine: two seats, air for both, R/F dive and climb, G works the arm on a wreck. Unarmed. */
public class SubEntity extends VehicleBase {
    public static final int DEPTH_LIMIT = 30, GRAB_TICKS = 40;
    private Vec3 lastSpot;
    private int grab;
    private boolean offered;

    public SubEntity(EntityType<?> type, Level level) { super(type, level); }

    @Override public float maxHealth() { return 80; }
    @Override public double maxSpeed() { return 0.25; }
    @Override public int maxSeats() { return 2; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(i == 0 ? 0.35 : -0.35, 0.9 - 0.6875, 0.55); }
    @Override public Item vehicleItem() { return BigridesSea.SUB_ITEM.get(); }
    @Override public boolean takesFuel() { return false; }
    @Override public String fuelName() { return "CHARGE"; }
    @Override public double cullRadius() { return 3.0; }
    @Override public float cameraDistance() { return 6f; }
    @Override public float chaseDistance() { return cameraDistance(); }
    @Override public boolean cockpitFrame() { return false; }
    @Override public float engineSoundPitch() { return 1.0f; }
    @Override public net.minecraft.sounds.SoundEvent engineSound() { return BigridesSea.SUB_SOUND.get(); }
    @Override public float hornPitch() { return 0.5f; }
    @Override public boolean canBeRiddenUnderFluidType(net.neoforged.neoforge.fluids.FluidType type, Entity rider) { return true; }

    /** y of the water surface over the sub, NaN when it is not in water */
    public double surface() {
        BlockPos.MutableBlockPos p = blockPosition().mutable();
        if (!level().getFluidState(p).is(FluidTags.WATER)) return Double.NaN;
        for (int i = 0; i < 64 && level().getFluidState(p.above()).is(FluidTags.WATER); i++) p.move(0, 1, 0);
        return p.getY() + 0.9;
    }

    @Override protected void physics() {
        Vec3 v = getDeltaMovement();
        float yaw = getYRot();
        double s = -v.x * Math.sin(yaw * Mth.DEG_TO_RAD) + v.z * Math.cos(yaw * Mth.DEG_TO_RAD);
        double surf = surface(), vy;
        if (!Double.isNaN(surf)) {
            boolean power = fuel() > 0.01f && !engineOut() && Bigrides.on();
            float fwd = power ? curFwd : 0;
            if (power) yaw -= curSteer * 3f;
            s += fwd > 0 ? 0.008 : fwd < 0 ? -0.006 : 0;
            s *= fwd == 0 ? 0.94 : 0.985;
            s = Mth.clamp(s, -0.1, maxSpeed());
            if (!power) vy = 0.05;                                          // flat battery: it floats up
            else if ((inFlags & IN_UP) != 0) vy = 0.10;
            else if ((inFlags & IN_DOWN) != 0) vy = -0.10;
            else vy = v.y * 0.7;
            if (vy > 0 && getY() + 1.4 >= surf) vy = Math.max(0, Math.min(vy, surf - 1.4 - getY()));   // the dome stays just out of the water
            setYRot(yaw);
        } else {
            s *= onGround() ? 0.5 : 0.98;                                    // out of the water it goes nowhere
            vy = (v.y - 0.06) * 0.98;
        }
        setDeltaMovement(-Math.sin(yaw * Mth.DEG_TO_RAD) * s, vy, Math.cos(yaw * Mth.DEG_TO_RAD) * s);
        move(MoverType.SELF, getDeltaMovement());
    }

    @Override protected void serverTick() {
        super.serverTick();
        if (isRemoved() || !(level() instanceof ServerLevel sl)) return;
        double surf = surface();
        for (Entity e : getPassengers()) if (e instanceof LivingEntity l) {
            l.setAirSupply(l.getMaxAirSupply());
            if (tickCount % 40 == 0) l.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false, false));
        }
        if (tickCount % 20 == 0) {
            if (!Double.isNaN(surf) && surf - getY() > DEPTH_LIMIT + 1) {
                setHealth(health() - 3);
                tell(Component.literal("TOO DEEP: the hull is taking damage. Climb with R."));
            }
            charge();
        }
        if (getControllingPassenger() instanceof ServerPlayer p && Bigrides.on()) arm(sl, p, surf);
    }

    private void tell(Component c) { for (Entity e : getPassengers()) if (e instanceof ServerPlayer p) p.displayClientMessage(c, true); }

    /** the arm and the sonar */
    void arm(ServerLevel sl, ServerPlayer p, double surf) {
        WreckData.Spot s = Wrecks.near(sl, getX(), getZ(), 100_000);
        boolean reach = s != null && Math.hypot(s.x() + 0.5 - getX(), s.z() + 0.5 - getZ()) < 7 && getY() - floorUnder(s) < 8;
        if (reach && (inFlags & IN_ACTION) != 0) {
            if (++grab % 5 == 0) {
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 1f, 0.8f);
                p.displayClientMessage(Component.literal("Arm working " + Math.min(100, grab * 100 / GRAB_TICKS) + "%"), true);
            }
            if (grab >= GRAB_TICKS) { Wrecks.salvage(sl, p, s.id()); grab = -20; }
            return;
        }
        grab = 0;
        if ((inFlags & IN_ACTION) != 0 && !reach) {
            String msg = Survey.active(p) ? Survey.sample(sl, p, getX(), getZ(), Double.isNaN(surf) ? 0 : surf - getY())
                    : (prevInFlags & IN_ACTION) == 0 && !offered ? Survey.take(sl, p, getX(), getZ()) : null;
            offered = true;
            if (msg != null) { p.displayClientMessage(Component.literal(msg), true); return; }
        } else offered = false;
        if (tickCount % 20 != 0 || (!Double.isNaN(surf) && surf - getY() > DEPTH_LIMIT + 1)) return;
        String out;
        if (s == null) out = "Sonar: no wreck on the charts yet";
        else {
            double d = Math.hypot(s.x() - getX(), s.z() - getZ());
            out = reach ? "Wreck under you: hold G" : "Sonar: wreck " + Math.round(d) + " m " + Wrecks.compass(s.x() - getX(), s.z() - getZ()) + ", " + s.depth() + " m deep";
            if (d < 120) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.5f, 1.8f);
        }
        String survey = Survey.sonar(p, getX(), getZ());
        if (survey != null && !reach) out = survey;
        else if (survey == null && !reach) out += "   G: survey work";
        p.displayClientMessage(Component.literal(out + "   charge " + Math.round(100 * fuel() / Math.max(1, fuelCap())) + "%"), true);
    }

    private double floorUnder(WreckData.Spot s) {
        return level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, s.x(), s.z());
    }

    /** standing still within six blocks of a Charging Station; a full charge takes two minutes */
    private void charge() {
        boolean still = lastSpot != null && lastSpot.distanceToSqr(position()) < 0.04;
        lastSpot = position();
        if (!still || !Bigrides.on() || burning() || fuel() >= fuelCap() - 0.01f) return;
        BlockPos at = blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-6, -2, -6), at.offset(6, 4, 6))) {
            if (!level().getBlockState(q).is(net.indcomplex.armor.Armor.STATION.get())) continue;
            setFuel(fuel() + fuelCap() / 120f);
            tell(Component.literal("Charging " + Math.round(100 * fuel() / fuelCap()) + "%"));
            return;
        }
    }

    /** getting off under water puts you on top of it, so nobody drowns by pressing sneak */
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) {
        BlockPos.MutableBlockPos p = blockPosition().above().mutable();
        if (!level().getFluidState(p).is(FluidTags.WATER)) return super.getDismountLocationForPassenger(l);
        for (int i = 0; i < 80 && level().getFluidState(p).is(FluidTags.WATER); i++) p.move(0, 1, 0);
        return new Vec3(getX(), p.getY() + 0.05, getZ());
    }

    @Override protected InteractionResult useVehicle(Player p, InteractionHand hand, Vec3 local) {
        if (!level().isClientSide && !p.isSecondaryUseActive() && !Bigrides.on()) {   // sneak pick up still works
            p.displayClientMessage(Component.literal(Bigrides.OFF), true);
            return InteractionResult.CONSUME;
        }
        return super.useVehicle(p, hand, local);
    }

    @Override public void stampHealth(ItemStack st, float hp) {
        CompoundTag t = new CompoundTag();
        t.putFloat("Health", hp);
        t.putFloat("Fuel", fuel());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    @Override public void onPlaced(Player p) {
        ItemStack st = p.getMainHandItem().is(vehicleItem()) ? p.getMainHandItem() : p.getOffhandItem();
        CustomData cd = st.is(vehicleItem()) ? st.get(DataComponents.CUSTOM_DATA) : null;
        if (cd != null && cd.copyTag().contains("Fuel")) setFuel(cd.copyTag().getFloat("Fuel"));
    }
}
