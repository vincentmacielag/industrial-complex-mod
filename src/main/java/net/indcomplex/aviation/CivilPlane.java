/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.indcomplex.vehicles.Fighter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Civil aircraft: the fighter's flight model without weapons, with gentle linear acceleration, a lower stall speed and no fuel use. */
public abstract class CivilPlane extends Fighter {
    protected CivilPlane(EntityType<?> type, Level level) { super(type, level); }

    /** top speed in blocks per tick */
    protected abstract double cruise();
    /** speed gained per tick at full throttle */
    protected abstract double accel();
    /** speed at which the nose may come up */
    protected abstract double rotateAt();
    protected abstract double stall();
    protected abstract float yawRate();
    protected abstract float pitchRate();
    protected abstract float pitchLimit();

    @Override public int maxMissiles() { return 0; }
    @Override public void fireCannon(LivingEntity pilot) { }
    @Override public void launchMissile(LivingEntity pilot) { }
    @Override public void devFire() { }
    @Override protected void onInputEdges(ServerPlayer p, int edges) { }
    @Override public boolean gunnerSeat(int seat) { return false; }
    @Override public boolean needsFuel() { return false; }
    @Override public double maxSpeed() { return cruise(); }
    @Override protected double[][] partSpec() { return null; }
    @Override public Item vehicleItem() { return AirCraft.itemOf(this); }

    // ------------------------------------------------------------------------------------------------ the airport's display planes
    /** An airport's own plane on its mark, like the dealer's display cars: no boarding, no packing, no damage. Known on the server only. */
    public boolean display() {
        return !level().isClientSide && !owned && faction().isEmpty() && !isStolen() && getPassengers().isEmpty() && onMark();
    }
    /** Exactly as the airport put it there: on a plane mark, facing the mark's way. A plane somebody flew or set down never matches this closely. */
    private boolean onMark() {
        for (var a : Airports.all()) for (var s : Airports.lay(a).sp)
            if (s.k().equals("plane") && Math.abs(getX() - s.p().getX() - 0.5) < 0.05 && Math.abs(getZ() - s.p().getZ() - 0.5) < 0.05
                    && Math.abs(net.minecraft.util.Mth.wrapDegrees(getYRot() - s.f().toYRot())) < 0.5f) return true;
        return false;
    }
    /** a plane a player sets down is theirs, also when it stands on an airport's mark */
    @Override public void onPlaced(net.minecraft.world.entity.player.Player p) { owned = true; }
    @Override public boolean boardable() { return !display() && super.boardable(); }
    @Override protected boolean packUp(net.minecraft.world.entity.player.Player p) { return !display() && super.packUp(p); }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float amount) { return !display() && super.hurt(s, amount); }
    @Override protected net.minecraft.world.InteractionResult useVehicle(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, Vec3 local) {
        if (display()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("That plane is on display. Buy your own from Skyway Aircraft Sales."), true);
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        return super.useVehicle(player, hand, local);
    }

    @Override protected void physics() {
        LivingEntity d = getControllingPassenger();
        double throttle = d != null ? inThrottle : 0;
        boolean brake = d != null && (inFlags & IN_BRAKE) != 0;
        boolean grounded = onGround();
        double target = throttle * cruise();
        if (d != null && enginePower() <= 0f) speed *= 0.9988;
        else if (target > speed) speed = Math.min(target, speed + accel() * enginePower());
        else speed = Math.max(target, speed - accel() * 1.6);
        if (brake) speed *= grounded ? 0.94 : 0.985;
        if (!grounded) speed += Mth.sin(getXRot() * Mth.DEG_TO_RAD) * 0.004;
        if (grounded) speed *= (throttle > 0.05 ? 0.9995 : 0.992);
        speed = Mth.clamp(speed, 0, cruise() * 1.12);

        float dy, dp;
        if (d != null) { dy = Mth.wrapDegrees(d.getYRot() - getYRot()); dp = Mth.wrapDegrees(d.getXRot() - getXRot()); }
        else { dy = aiSteer * 3f; dp = aiPitch - getXRot(); }
        float f = (float) Mth.clamp(speed / (cruise() * 0.7), 0.3, 1.0);
        boolean flying = !grounded || speed > rotateAt();
        if (grounded && speed < rotateAt() * 0.9) {
            float steer = d != null ? curSteer : aiSteer;
            setYRot(getYRot() - steer * 2.2f * (float) Mth.clamp(speed * 8, 0.25, 1.0));
            setXRot(getXRot() * 0.8f);
            if (d != null && Math.abs(curSteer) < 0.01 && speed > 0.1) setYRot(getYRot() + Mth.clamp(dy, -0.9f, 0.9f));
        } else {
            setYRot(getYRot() + Mth.clamp(dy, -yawRate() * f, yawRate() * f));
            float np = getXRot() + Mth.clamp(dp, -pitchRate() * f, pitchRate() * f);
            if (speed < rotateAt() && grounded) np = Math.max(np, 0);
            if (!grounded && speed < stall()) np += (45 - np) * 0.04f;
            setXRot(Mth.clamp(np, -pitchLimit(), pitchLimit()));
        }
        Vec3 nose = nose();
        double vy = nose.y * speed;
        if (!grounded) vy -= Math.max(0, stall() * 1.35 - speed) * 0.3;
        else if (!flying) vy = Math.min(vy, 0) - 0.05;
        Vec3 delta = new Vec3(nose.x * speed, vy, nose.z * speed);
        if (grounded && !flying) delta = new Vec3(-Mth.sin(getYRot() * Mth.DEG_TO_RAD) * speed, vy, Mth.cos(getYRot() * Mth.DEG_TO_RAD) * speed);
        double impact = delta.length();
        setDeltaMovement(delta);
        move(MoverType.SELF, delta);
        if (!level().isClientSide && horizontalCollision && impact > 0.45) { crashDamage((float) (impact * 55)); speed *= 0.3; }
        else if (horizontalCollision) speed *= 0.6;
        if (!level().isClientSide && verticalCollision && delta.y < -0.45 && !(getXRot() < 25 && delta.y > -0.9 && flag(F_GEAR))) { crashDamage((float) (-delta.y * 50)); speed *= 0.6; }
    }

    // ------------------------------------------------------------------------------------------------ the three types
    /** 4 seats, slow, short take-off */
    public static final class Small extends CivilPlane {
        public Small(EntityType<?> t, Level l) { super(t, l); }
        @Override protected double cruise() { return 0.85; }
        @Override protected double accel() { return 0.0026; }
        @Override protected double rotateAt() { return 0.28; }
        @Override protected double stall() { return 0.24; }
        @Override protected float yawRate() { return 3.0f; }
        @Override protected float pitchRate() { return 2.4f; }
        @Override protected float pitchLimit() { return 50; }
        @Override public float maxHealth() { return 80; }
        @Override public int maxSeats() { return 4; }
        @Override public float modelScale() { return 2.0f; }
        @Override public double cullRadius() { return 12; }
        @Override public float engineSoundPitch() { return 1.2f; }
        @Override protected Vec3 seatOffset(int i) {
            return switch (i) { case 0 -> new Vec3(0.17, 0.22, 0.55); case 1 -> new Vec3(-0.17, 0.22, 0.55); case 2 -> new Vec3(0.17, 0.22, -0.2); default -> new Vec3(-0.17, 0.22, -0.2); };
        }
    }

    /** 6 seats, fast, needs a medium runway */
    public static final class Biz extends CivilPlane {
        public Biz(EntityType<?> t, Level l) { super(t, l); }
        @Override protected double cruise() { return 1.5; }
        @Override protected double accel() { return 0.0034; }
        @Override protected double rotateAt() { return 0.42; }
        @Override protected double stall() { return 0.36; }
        @Override protected float yawRate() { return 2.6f; }
        @Override protected float pitchRate() { return 2.0f; }
        @Override protected float pitchLimit() { return 45; }
        @Override public float maxHealth() { return 150; }
        @Override public int maxSeats() { return 6; }
        @Override public float modelScale() { return 2.6f; }
        @Override public double cullRadius() { return 16; }
        @Override public float engineSoundPitch() { return 0.9f; }
        @Override protected Vec3 seatOffset(int i) {
            return switch (i) { case 0 -> new Vec3(0.17, 0.3, 1.25); case 1 -> new Vec3(-0.17, 0.3, 1.25); case 2 -> new Vec3(0.17, 0.3, 0.35);
                case 3 -> new Vec3(-0.17, 0.3, 0.35); case 4 -> new Vec3(0.17, 0.3, -0.35); default -> new Vec3(-0.17, 0.3, -0.35); };
        }
    }

    /** 2 pilots + 28 passengers, big and slow, needs the full runway */
    public static final class Liner extends CivilPlane {
        public Liner(EntityType<?> t, Level l) { super(t, l); }
        @Override protected double cruise() { return 1.3; }
        @Override protected double accel() { return 0.0011; }
        @Override protected double rotateAt() { return 0.5; }
        @Override protected double stall() { return 0.42; }
        @Override protected float yawRate() { return 1.6f; }
        @Override protected float pitchRate() { return 1.3f; }
        @Override protected float pitchLimit() { return 25; }
        @Override public float maxHealth() { return 450; }
        @Override public int maxSeats() { return 30; }
        @Override public float modelScale() { return 4.0f; }
        @Override public double cullRadius() { return 45; }
        @Override public float engineSoundPitch() { return 0.6f; }
        @Override public float cameraDistance() { return 24f; }
        @Override protected Vec3 seatOffset(int i) {
            if (i == 0) return new Vec3(0.14, 0.5, 3.7);
            if (i == 1) return new Vec3(-0.14, 0.5, 3.7);
            int k = i - 2, row = k / 4, col = k % 4;
            double x = switch (col) { case 0 -> 0.36; case 1 -> 0.16; case 2 -> -0.16; default -> -0.36; };
            return new Vec3(x, 0.44, 2.5 - row * 0.42);
        }
    }
}
