/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo.show;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * The way of a shown cargo plane: down the runway, a round turn and nose in to its stand; later pushed back in the same round turn and
 * off down the runway. A function of time only, so it cannot get stuck, slide sideways or turn on the spot. Used by the server for the
 * times and the check, by the client for the picture.
 */
public final class PlaneWay {
    /** Turn radius, blocks flown before touching down, blocks flown after lifting off. */
    public static final double TURN = 14, FINAL = 170, CLIMB = 280;
    private static final double LAND = 1.9, TAXI = 0.45, PUSH = 0.26, LIFT = 1.5, FLARE = 25, ARC = Math.PI / 2 * TURN;
    private static final int HOLD = 50, HOOK = 25;

    /** x y z of the wheels' middle, yaw as entities have it, pitch in degrees (+ = nose up), gear 1 = down, flap 0..1, power 0..1, rolled = blocks on the ground (less when pushed back), tug = pushed by the tractor. */
    public record Pose(double x, double y, double z, float yaw, float pitch, float gear, float flap, float power, double rolled, boolean tug) {}

    private final double sx, sy, sz, cx, cz, ax, az, nx, nz, in, run;

    /** Points: stand, runway middle abreast of the stand, runway end. */
    public PlaneWay(List<BlockPos> p) {
        sx = p.get(0).getX() + 0.5; sy = p.get(0).getY(); sz = p.get(0).getZ() + 0.5;
        cx = p.get(1).getX() + 0.5; cz = p.get(1).getZ() + 0.5;
        double fx = p.get(2).getX() + 0.5 - cx, fz = p.get(2).getZ() + 0.5 - cz;
        run = Math.max(60, Math.hypot(fx, fz));
        in = Math.max(TURN + 2, Math.hypot(sx - cx, sz - cz));
        ax = fx / run; az = fz / run; nx = (sx - cx) / in; nz = (sz - cz) / in;
    }

    private double touch() { return run - 30; }
    private double lift() { return Math.min(190, 0.62 * (run + TURN)); }
    private double accel() { return LIFT * LIFT / 2 / lift(); }

    // times of the parts: {final, roll out, turn, last bit} and {push straight, push round, stand still, run}
    private double[] in() { return new double[]{FINAL / LAND, 2 * (touch() - TURN) / (LAND + TAXI), ARC / TAXI, 2 * (in - TURN) / TAXI}; }
    private double[] out() { return new double[]{HOOK + (in - TURN + PUSH * 15) / PUSH, (ARC + PUSH * 15) / PUSH, HOLD, Math.sqrt(2 * (lift() + CLIMB) / accel())}; }
    private static int sum(double[] a) { double n = 0; for (double x : a) n += x; return (int) Math.ceil(n); }
    public int arriveTicks() { return sum(in()); }
    public int leaveTicks() { return sum(out()); }

    /** Height over the runway at d blocks before touching down (or after lifting off) on a slope that eases in. */
    static double height(double d, double slope) { return d <= 0 ? 0 : slope * (d - FLARE * (1 - Math.exp(-d / FLARE))); }

    public Pose parked() { return pose(0, in, nx, nz, 0, 0, 1, 0, 0, 0, false); }

    private Pose pose(double a, double c, double hx, double hz, double up, double pitch, double gear, double flap, double power, double rolled, boolean tug) {
        return new Pose(cx + ax * a + nx * c, sy + up, cz + az * a + nz * c, (float) (Mth.atan2(-hx, hz) * Mth.RAD_TO_DEG), (float) pitch,
                (float) Mth.clamp(gear, 0, 1), (float) Mth.clamp(flap, 0, 1), (float) Mth.clamp(power, 0, 1), rolled, tug);
    }

    /** u = 0..1 through the arrival; slope = how steep it comes down. */
    public Pose arrive(double u, double slope) {
        double[] t = in();
        double x = Mth.clamp(u, 0, 1) * (t[0] + t[1] + t[2] + t[3]);
        if (x < t[0]) {
            double d = FINAL - LAND * x, soft = Math.exp(-d / FLARE);
            return pose(touch() + d, 0, -ax, -az, height(d, slope), 5 * soft - Math.toDegrees(Math.atan(slope)) * 0.6 * (1 - soft), (FINAL - d) / 45, 1, 0.4, 0, false);
        }
        x -= t[0];
        if (x < t[1]) {
            double s = LAND * x - (LAND - TAXI) / t[1] * x * x / 2;
            return pose(touch() - s, 0, -ax, -az, 0, 5 * Math.max(0, 1 - s / 30), 1, 1, 0.5, s, false);
        }
        x -= t[1];
        double before = touch() - TURN;
        if (x < t[2]) {
            double q = x / t[2] * Math.PI / 2, sin = Math.sin(q), cos = Math.cos(q);
            return pose(TURN * (1 - sin), TURN * (1 - cos), -ax * cos + nx * sin, -az * cos + nz * sin, 0, 0, 1, 1 - x / t[2], 0.3, before + TAXI * x, false);
        }
        x = Math.min(x - t[2], t[3]);
        double s = TAXI * x - TAXI / t[3] * x * x / 2;
        return pose(0, TURN + s, nx, nz, 0, 0, 1, 0, 0.3 * (1 - x / t[3]), before + ARC + s, false);
    }

    /** u = 0..1 through the departure; slope = how steep it climbs. */
    public Pose leave(double u, double slope) {
        double[] t = out();
        double x = Mth.clamp(u, 0, 1) * (t[0] + t[1] + t[2] + t[3]);
        if (x < t[0]) {   // the tractor hooks on, then speeds up over 30 ticks
            x = Math.max(0, x - HOOK);
            double s = Math.min(in - TURN, x < 30 ? PUSH * x * x / 60 : PUSH * (x - 15));
            return pose(0, in - s, nx, nz, 0, 0, 1, 0, 0, -s, true);
        }
        x -= t[0];
        if (x < t[1]) {   // and slows down over the last 30
            double left = t[1] - x, s = left < 30 ? ARC - PUSH * left * left / 60 : PUSH * x;
            double q = Mth.clamp(s / TURN, 0, Math.PI / 2), sin = Math.sin(q), cos = Math.cos(q);
            return pose(-TURN * (1 - cos), TURN * (1 - sin), nx * cos + ax * sin, nz * cos + az * sin, 0, 0, 1, x / t[1], 0.3 * x / t[1], -(in - TURN) - s, true);
        }
        x -= t[1];
        double rolled = -(in - TURN) - ARC;
        if (x < t[2]) return pose(-TURN, 0, ax, az, 0, 0, 1, 1, 0.3 + 0.7 * x / t[2], rolled, false);
        x -= t[2];
        double s = accel() * x * x / 2, d = s - lift(), rise = Mth.clamp((d + 12) / 40, 0, 1);
        return pose(s - TURN, 0, ax, az, height(d, slope), 9 * rise, 1 - (d - 20) / 60, 1 - d / 120, 1, rolled + Math.min(s, lift()), false);
    }

    /** The slope that keeps the plane "over" blocks clear of the ground beyond the runway; ground = height over the runway at x/z. */
    public double slope(boolean arrive, double least, double over, java.util.function.DoubleBinaryOperator ground) {
        double best = least, from = arrive ? touch() : lift() - TURN;
        for (double d = 30; d <= (arrive ? FINAL : CLIMB); d += 8) {
            double top = ground.applyAsDouble(cx + ax * (from + d), cz + az * (from + d));
            if (top > 1) best = Math.max(best, (top + over) / height(d, 1));
        }
        return Math.min(best, 0.75);
    }

    /** Every few blocks of the ground the plane rolls over, for "is something in the way": {x, z}. */
    public List<double[]> ground() {
        List<double[]> l = new java.util.ArrayList<>();
        for (double a = -TURN; a <= run; a += 4) l.add(new double[]{cx + ax * a, cz + az * a});
        for (double c = 4; c < in; c += 4) l.add(new double[]{cx + nx * c, cz + nz * c});
        return l;
    }
}
