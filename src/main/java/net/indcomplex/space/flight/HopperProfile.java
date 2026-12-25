/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;

import java.util.List;

/**
 * Cricket: off the mount, up 60 blocks, hover, slide over to the pad, legs out, land. 40 s. Always succeeds.
 * Base height on the mount = mount Y + 5, on the pad = pad Y + 1.
 */
public final class HopperProfile implements MissionProfile {
    public static final int LIFT = 40, APEX = 240, SLIDE = 340, DESCEND = 560, TOUCH = 760, END = 800;
    public static final double HOP_HEIGHT = 60;
    private static final List<Event> EVENTS = List.of(
            new Event(0, "ignition", "Ignition"), new Event(LIFT, "liftoff", "Liftoff"), new Event(APEX, "apex", "Hover"),
            new Event(DESCEND, "landing_burn", "Landing"), new Event(660, "legs", "Legs out"),
            new Event(TOUCH, "touchdown", "Touchdown"), new Event(TOUCH, "booster_down", "Landed"), new Event(END, "done", "Done"));

    @Override public String model(Flight f, int body) { return "cricket"; }
    @Override public List<Event> events(Flight f) { return EVENTS; }

    @Override public Pose poseAt(Flight f, int body, double t) {
        double[] p = at(f, t), q = at(f, t - 1);
        double speed = Math.sqrt(sq(p[0] - q[0]) + sq(p[1] - q[1]) + sq(p[2] - q[2])) * 20;
        double dx = f.padPos.getX() - f.mountPos.getX(), dz = f.padPos.getZ() - f.mountPos.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float tilt = 0;
        if (t > SLIDE && t < DESCEND) tilt = (float) (8 * Math.sin(2 * Math.PI * (t - SLIDE) / (DESCEND - SLIDE)));   // lean in, then brake
        float legs = t < LIFT + 40 ? (float) clamp(1 - (t - LIFT) / 40) : (float) clamp((t - 660) / 60);
        long lit = t >= 0 && t < TOUCH ? 1L : 0L;
        double alt = Math.max(0, p[1] - padY(f));
        return new Pose(p[0], p[1], p[2], yaw, tilt, 0, lit, legs, 0, 0, true, alt, t >= LIFT && t < TOUCH ? speed : 0);
    }

    /** The height a rocket stands at on this flight's pad. */
    public static double padY(Flight f) {
        return f.padPos.getY() + (f.reveal.contains("padTop") ? f.reveal.getDouble("padTop") : net.indcomplex.space.site.SiteNumbers.PAD_TOP);
    }

    private static double[] at(Flight f, double t) {
        double x0 = f.mountPos.getX() + 0.5, y0 = f.mountPos.getY() + 5, z0 = f.mountPos.getZ() + 0.5;
        double x1 = f.padPos.getX() + 0.5, y1 = padY(f), z1 = f.padPos.getZ() + 0.5;
        double top = Math.max(y0, y1) + HOP_HEIGHT;
        if (t <= LIFT) return new double[] {x0, y0, z0};
        if (t <= APEX) return new double[] {x0, y0 + (top - y0) * ease((t - LIFT) / (APEX - LIFT)), z0};
        if (t <= SLIDE) return new double[] {x0, top, z0};
        if (t <= DESCEND) { double k = ease((t - SLIDE) / (DESCEND - SLIDE)); return new double[] {x0 + (x1 - x0) * k, top, z0 + (z1 - z0) * k}; }
        if (t < TOUCH) { double k = ease((t - DESCEND) / (TOUCH - DESCEND)); return new double[] {x1, top + (y1 - top) * k, z1}; }
        return new double[] {x1, y1, z1};
    }
    private static double ease(double k) { k = clamp(k); return k * k * (3 - 2 * k); }
    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    private static double sq(double v) { return v * v; }
}
