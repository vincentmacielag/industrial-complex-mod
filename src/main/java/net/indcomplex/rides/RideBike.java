/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.vehicles.LandVehicle;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Motorcycle and dirt bike, two seats or one. The motorcycle is fast on hard ground, the dirt bike climbs and does not care. */
public class RideBike extends LandVehicle implements Ride {
    /** hitting something solid faster than this throws the riders off (blocks per tick; lower while on one wheel) */
    public static final double CRASH = 0.50, CRASH_WHEELIE = 0.38;
    private static final EntityDataAccessor<Integer> PAINT = SynchedEntityData.defineId(RideBike.class, EntityDataSerializers.INT);
    private Vec3 tickSpot;
    private double driven;
    private final double[] raw = new double[4];
    private Vec3 heading = Vec3.ZERO;
    /** degrees the front is up, drawn only */
    public float wheelie, prevWheelie;

    public RideBike(EntityType<?> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PAINT, -1);
    }

    public boolean dirt() { return getType() == Rides.DIRT_BIKE.get(); }
    /** dirt, grass, sand, gravel, snow: anything soft under the wheels */
    static boolean soft(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.SNOW) || s.is(net.minecraft.world.level.block.Blocks.GRAVEL);
    }

    /** the dye it was painted with, or -1 for the maker's colour */
    public int paintDye() { return entityData.get(PAINT); }
    public void paint(int dye) { entityData.set(PAINT, dye); }
    public int paintColor(int factory) {
        int d = paintDye();
        return d < 0 ? factory : 0xFF000000 | DyeColor.byId(d).getTextureDiffuseColor();
    }

    /** boost held while moving: on the back wheel */
    private boolean upOnOne() { return (inFlags & IN_BOOST) != 0; }

    @Override public float tank() { return dirt() ? 8f : 15f; }
    @Override public float runMinutes() { return dirt() ? 25f : 30f; }
    @Override public double serverSpeed() { return driven; }
    @Override public double topSpeed() { return dirt() ? 0.75 : 1.10; }
    @Override public String fuelName() { return "FUEL"; }

    @Override public float maxHealth() { return dirt() ? 30 : 25; }
    @Override public double maxSpeed() { return dirt() ? 0.75 : onGround() && soft(getBlockStateOn()) ? 0.70 : 1.10; }
    @Override public double accel() { return (dirt() ? 0.040 : 0.045) * (upOnOne() ? 1.25 : 1); }
    @Override public double turnRate() { return (dirt() ? 6.0 : 5.5) * (upOnOne() ? 0.35 : 1); }
    @Override protected double grip() { return dirt() ? 0.50 : soft(getBlockStateOn()) ? 0.75 : 0.45; }
    @Override public float stepHeight() { return dirt() ? 1.1f : 0.6f; }
    @Override public float wheelRadiusPx() { return 5.5f; }
    @Override public int maxSeats() { return dirt() ? 1 : 2; }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, (dirt() ? 0.82 : 0.70) - 0.6875, i == 0 ? -0.10 : -0.55); }
    @Override public double cullRadius() { return 2.0; }
    @Override public float cameraDistance() { return 3.5f; }
    @Override public float chaseDistance() { return cameraDistance(); }
    @Override public boolean cockpitFrame() { return false; }

    @Override protected InteractionResult useVehicle(Player p, InteractionHand hand, Vec3 local) {
        if (!level().isClientSide && !p.isSecondaryUseActive() && !Rides.on()) {
            p.displayClientMessage(Component.literal(Rides.OFF), true);
            return InteractionResult.CONSUME;
        }
        ItemStack held = p.getItemInHand(hand);
        if (held.getItem() instanceof DyeItem dye && Rides.on()) {
            if (!level().isClientSide && dye.getDyeColor().getId() != paintDye()) {
                paint(dye.getDyeColor().getId());
                if (!p.getAbilities().instabuild) held.shrink(1);
                playSound(SoundEvents.BRUSH_GENERIC, 1f, 1f);
                p.displayClientMessage(Component.literal("Painted " + dye.getDyeColor().getName().replace('_', ' ') + "."), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.useVehicle(p, hand, local);
    }
    @Override public Item vehicleItem() { return dirt() ? Rides.DIRT_BIKE_ITEM.get() : Rides.MOTORCYCLE_ITEM.get(); }
    @Override public float engineSoundPitch() { return 1.0f; }
    @Override public float hornPitch() { return 1.9f; }
    @Override public SoundEvent engineSound() { return dirt() ? Rides.DIRT_BIKE_SOUND.get() : Rides.MOTORCYCLE_SOUND.get(); }
    @Override public void stampHealth(ItemStack st, float hp) {
        Ride.stamp(this, st, hp);
        if (paintDye() >= 0) CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putInt("Paint", paintDye()));
    }
    @Override public void onPlaced(Player p) {
        Ride.restore(this, p);
        ItemStack st = p.getMainHandItem().is(vehicleItem()) ? p.getMainHandItem() : p.getOffhandItem();
        CustomData cd = st.is(vehicleItem()) ? st.get(DataComponents.CUSTOM_DATA) : null;
        if (cd != null && cd.copyTag().contains("Paint")) paint(cd.copyTag().getInt("Paint"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Paint", paintDye());
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Paint")) paint(t.getInt("Paint"));
    }

    /** a bike leans into its turns, and lifts its front when boosted: drawn only, the hit box stays upright */
    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        float lean = Mth.clamp(yawRate * (float) Math.abs(signed) * 7f, -35, 35);
        rollVis = prevRollVis + (lean - prevRollVis) * 0.25f;
        rollVel = 0;
        prevWheelie = wheelie;
        boolean up = flag(F_AB) && signed > 0.15 && !getPassengers().isEmpty();
        wheelie += ((up ? 32f : 0f) - wheelie) * (up ? 0.18f : 0.35f);
    }

    /** did it just run into something solid at speed? was/now = blocks per tick a few ticks ago and now */
    boolean crashed(double was, double now, Vec3 dir) {
        if (was < (flag(F_AB) ? CRASH_WHEELIE : CRASH) || now > was * 0.35 || dir.lengthSqr() < 0.5) return false;
        // something in the way above what it can climb
        AABB b = getBoundingBox();
        AABB ahead = new AABB(b.minX, b.minY + stepHeight() + 0.05, b.minZ, b.maxX, b.minY + stepHeight() + 1.0, b.maxZ).move(dir.scale(0.7));
        AABB low = b.move(dir.scale(0.7)).setMinY(b.minY + stepHeight() + 0.05);
        return !level().noBlockCollision(this, ahead) || !level().noBlockCollision(this, low);
    }

    /** riders go over backwards off the wall. They are hurt, never killed, so nothing is ever dropped. */
    void crash(Vec3 dir) {
        for (Entity e : java.util.List.copyOf(getPassengers())) {
            e.stopRiding();
            e.setDeltaMovement(-dir.x * 0.45, 0.45, -dir.z * 0.45);
            e.hurtMarked = true;
            e.fallDistance = 0;
            if (e instanceof LivingEntity l) {
                float harm = Math.min(8f, l.getHealth() - 2f);
                if (harm > 0) l.hurt(level().damageSources().flyIntoWall(), harm);
            }
            if (e instanceof Player p) p.displayClientMessage(Component.literal("Crash! You came off the bike."), true);
        }
        if (health() > 5) crashDamage(4);
    }

    @Override protected void serverTick() {
        Vec3 here = position();
        if (tickSpot != null) {
            double moved = Math.hypot(here.x - tickSpot.x, here.z - tickSpot.z);
            driven = driven * 0.9 + Math.min(moved, 3 * topSpeed()) * 0.1;
            System.arraycopy(raw, 1, raw, 0, raw.length - 1);
            raw[raw.length - 1] = moved;
            double was = Math.min(raw[0], raw[1]);
            if (Rides.on() && !getPassengers().isEmpty() && crashed(was, moved, heading)) {
                crash(heading);
                java.util.Arrays.fill(raw, 0);
            }
            if (moved > 0.2) heading = new Vec3((here.x - tickSpot.x) / moved, 0, (here.z - tickSpot.z) / moved);
        }
        tickSpot = here;
        super.serverTick();
    }

    /** the self check's way to the shift + right-click pick up */
    void pickUp(Player p) { packUp(p); }
}
