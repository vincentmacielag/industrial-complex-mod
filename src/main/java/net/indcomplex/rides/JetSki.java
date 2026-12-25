/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Two-seat jet ski: quick on the water, slides through its turns, goes nowhere on land. It never changes a block. */
public class JetSki extends VehicleBase implements Ride {
    public static final double TOP = 0.80;
    private Vec3 tickSpot;
    private double driven;

    public JetSki(EntityType<?> type, Level level) { super(type, level); }

    @Override public float tank() { return 30f; }
    @Override public float runMinutes() { return 20f; }
    @Override public double serverSpeed() { return driven; }
    @Override public double topSpeed() { return TOP; }

    @Override public float maxHealth() { return 30; }
    @Override public double maxSpeed() { return TOP; }
    @Override public int maxSeats() { return 2; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.72 - 0.6875, i == 0 ? -0.05 : -0.60); }
    @Override public double cullRadius() { return 2.0; }
    @Override public float cameraDistance() { return 4.0f; }
    @Override public float chaseDistance() { return cameraDistance(); }
    @Override public boolean cockpitFrame() { return false; }

    /** top of the water at this spot, NaN on land or in a chunk that is not loaded */
    private double surface() {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(getX()), Mth.floor(getY() + 1.0), Mth.floor(getZ()));
        if (!level().hasChunk(p.getX() >> 4, p.getZ() >> 4)) return Double.NaN;
        for (int i = 0; i < 4; i++) {
            if (level().getFluidState(p).is(FluidTags.WATER)) {
                for (int up = 0; up < 6 && level().getFluidState(p.above()).is(FluidTags.WATER); up++) p.move(0, 1, 0);
                return p.getY() + level().getFluidState(p).getHeight(level(), p);
            }
            if (!level().getBlockState(p).getCollisionShape(level(), p).isEmpty()) break;
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }

    @Override protected void physics() {
        Vec3 v = getDeltaMovement();
        float yaw = getYRot();
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double s = v.x * hx + v.z * hz;
        double lx = v.x - hx * s, lz = v.z - hz * s;
        double water = surface();
        boolean afloat = !Double.isNaN(water) && getY() < water + 0.35;
        double vy;
        if (afloat) {
            float fwd = curFwd * enginePower();
            if (fwd > 0) s += 0.030 * (1.0 - Math.max(0, s / TOP) * 0.6);
            else if (fwd < 0) s -= 0.020;
            else s *= 0.97;
            s = Mth.clamp(s, -TOP * 0.25, TOP);
            double spd = Math.abs(s) / TOP;
            yaw += (float) (-curSteer * 5.0 * Math.min(1.0, 0.25 + spd * 3.0) * (s < -0.01 ? -1 : 1));
            setYRot(yaw);
            lx *= 0.90; lz *= 0.90;                                        // it slides
            vy = Mth.clamp((water - 0.30 - getY()) * 0.35, -0.25, 0.25);
        } else {
            double k = onGround() ? 0.6 : 0.99;
            s *= k; lx *= k; lz *= k;
            vy = (v.y - 0.06) * 0.98;
        }
        hx = -Math.sin(yaw * Mth.DEG_TO_RAD); hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        setDeltaMovement(hx * s + lx, vy, hz * s + lz);
        move(MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) { Vec3 d = getDeltaMovement(); setDeltaMovement(d.x * 0.4, d.y, d.z * 0.4); }
    }

    @Override protected InteractionResult useVehicle(Player p, InteractionHand hand, Vec3 local) {
        if (!level().isClientSide && !p.isSecondaryUseActive() && !Rides.on()) {
            p.displayClientMessage(Component.literal(Rides.OFF), true);
            return InteractionResult.CONSUME;
        }
        if (Rides.on() && !p.isSecondaryUseActive() && getPassengers().isEmpty() && beached()) {
            if (!level().isClientSide)
                p.displayClientMessage(Component.literal(pushOff() ? "Pushed back into the water." : "Beached, and no water within 4 blocks. Sneak and right-click to pick it up."), true);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.useVehicle(p, hand, local);
    }

    public boolean beached() {
        double w = surface();
        return Double.isNaN(w) || getY() >= w + 0.35;
    }

    /** slides it to the nearest open water within 4 blocks, level with it or a little below */
    boolean pushOff() {
        BlockPos from = blockPosition();
        Vec3 best = null;
        for (BlockPos q : BlockPos.betweenClosed(from.offset(-4, -3, -4), from.offset(4, 0, 4))) {
            if (!level().hasChunk(q.getX() >> 4, q.getZ() >> 4) || !level().getFluidState(q).is(FluidTags.WATER)) continue;
            if (level().getFluidState(q.above()).is(FluidTags.WATER) || !level().getBlockState(q.above()).getCollisionShape(level(), q.above()).isEmpty()) continue;
            Vec3 to = new Vec3(q.getX() + 0.5, q.getY() + level().getFluidState(q).getHeight(level(), q) - 0.30, q.getZ() + 0.5);
            if (best != null && to.distanceToSqr(position()) >= best.distanceToSqr(position())) continue;
            if (level().noCollision(this, getBoundingBox().move(to.subtract(position())).deflate(0.1))) best = to;
        }
        if (best == null) return false;
        setPos(best.x, best.y, best.z);
        setDeltaMovement(Vec3.ZERO);
        playSound(net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, 0.8f, 1f);
        return true;
    }
    @Override public Item vehicleItem() { return Rides.JET_SKI_ITEM.get(); }
    @Override public float engineSoundPitch() { return 1.0f; }
    @Override public float hornPitch() { return 1.6f; }
    @Override public SoundEvent engineSound() { return Rides.JET_SKI_SOUND.get(); }
    @Override public void stampHealth(ItemStack st, float hp) { Ride.stamp(this, st, hp); }
    @Override public void onPlaced(Player p) { Ride.restore(this, p); }

    @Override protected void serverTick() {
        Vec3 here = position();
        if (tickSpot != null) driven = driven * 0.9 + Math.min(Math.hypot(here.x - tickSpot.x, here.z - tickSpot.z), 3 * TOP) * 0.1;
        tickSpot = here;
        super.serverTick();
    }

    /** spray behind it */
    @Override protected void clientVisuals() {
        super.clientVisuals();
        if (visSpeed < 0.15f || !isInWater()) return;
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        for (int i = 0; i < 1 + (int) (visSpeed * 6); i++)
            level().addParticle(ParticleTypes.SPLASH, getX() - hx * 1.3 + (random.nextDouble() - 0.5) * 0.6, getY() + 0.45,
                    getZ() - hz * 1.3 + (random.nextDouble() - 0.5) * 0.6, -hx * 0.2, 0.2, -hz * 0.2);
    }
}
