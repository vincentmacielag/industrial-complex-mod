/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Wheeled arcade driving: acceleration, speed-sensitive steering, grip, step-ups, brake. */
public abstract class LandVehicle extends VehicleBase {
    protected LandVehicle(EntityType<?> type, Level level) { super(type, level); }

    public abstract double accel();
    public abstract double turnRate();
    /** wheel radius in pixels for spin maths */
    public float wheelRadiusPx() { return 6.5f; }
    public float stepHeight() { return 1.1f; }
    @Override public float maxUpStep() { return stepHeight(); }

    @Override protected void physics() {
        drive(curFwd, curSteer, (inFlags & IN_BRAKE) != 0);
        move(MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) { Vec3 d = getDeltaMovement(); setDeltaMovement(d.x * 0.5, d.y, d.z * 0.5); }
    }

    protected void drive(float fwd, float steer, boolean brake) {
        Vec3 v = getDeltaMovement();
        float yaw = getYRot();
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double s = v.x * hx + v.z * hz;
        double lx = v.x - hx * s, lz = v.z - hz * s;
        double max = maxSpeed();
        boolean grounded = onGround();
        double g = grounded ? 1 : 0.1;
        if (brake) s *= grounded ? 0.8 : 0.99;
        else if (fwd > 0) s += accel() * g * (s < 0 ? 2.2 : 1.0 - Math.max(0, s / max) * 0.65);
        else if (fwd < 0) s -= accel() * g * (s > 0 ? 2.0 : 0.75);
        else s *= grounded ? 0.965 : 0.995;
        if (Math.abs(s) < 0.003 && fwd == 0) s = 0;
        s *= 0.997;
        s = Mth.clamp(s, -max * 0.4, max);
        double grip = grounded ? grip() : 0.97;
        lx *= grip; lz *= grip;
        double spd = Math.abs(s) / max;
        float turn = (float) (-steer * turnRate() * Math.min(1.0, 0.18 + spd * 5.0) * (0.55 + 0.45 * Math.min(1.0, (1.0 - spd) + 0.3)) * (s < -0.01 ? -1 : 1));
        if (grounded) { yaw += turn; setYRot(yaw); }
        steerTarget = Mth.clamp(-steer, -1, 1);
        hx = -Math.sin(yaw * Mth.DEG_TO_RAD); hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double vy = grounded ? Math.min(v.y, 0) - 0.04 : (v.y - 0.06) * 0.98;
        if (isInWater()) vy = Math.max(v.y, -0.05) * 0.8 + 0.02;
        setDeltaMovement(hx * s + lx, vy, hz * s + lz);
    }
    protected float steerTarget;
    /** share of the sideways speed kept each tick on the ground (lower grips harder) */
    protected double grip() { return 0.55; }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
        float r = wheelRadiusPx() / 16f;
        wheelAngle += (float) (signed / r) * Mth.RAD_TO_DEG;
        // steering wheels: use yaw rate (works for remote clients too); local driver also uses key input
        float want = Mth.clamp(-yawRate * 6f * (signed >= -0.001 ? 1 : -1), -32, 32);
        if (isControlledByLocalInstance()) want = Mth.clamp(steerTarget * 30f, -32, 32);
        steerVis += (want - steerVis) * 0.35f;
        // pitch to the slope
        double hd = Math.sqrt(mv.x * mv.x + mv.z * mv.z);
        if (hd > 0.02) { float slope = (float) Math.toDegrees(Math.atan2(mv.y, hd)); pitchVel += (-Mth.clamp(slope, -25, 25) * 0.3f - pitchVis) * 0.03f; }
    }
}
