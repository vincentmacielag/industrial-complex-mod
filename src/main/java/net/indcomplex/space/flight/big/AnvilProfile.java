/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.space.Big;
import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Big.ASCENT: the stack lifts off, the ship lights while still on top (hot staging), the booster comes back into the tower
 * arms and is set on the mount, the ship goes on to orbit and lets its load go. Bodies: 0 stack, 1 booster, 2 ship.
 * Pure: reads the flight's positions (mountPos, padPos = tower base) and from reveal only: fail, failAt, out, outAt.
 */
public final class AnvilProfile implements MissionProfile {
    @Override public int bodies(Flight f) { return 3; }
    @Override public String model(Flight f, int body) { return body == 0 ? Big.MODEL_STACK : body == 1 ? Big.MODEL_BOOSTER : Big.MODEL_SHIP; }

    static int failKind(Flight f) {
        return switch (f.reveal.getString("fail")) {
            case "abort" -> BigPath.ABORT;
            case "ascent" -> BigPath.ASCENT;
            case "miss" -> BigPath.MISS;
            case "hard" -> BigPath.HARD;
            default -> BigPath.FINE;
        };
    }

    /** Heading (dx, dz, length 1) from the tower through the mount and on. */
    static double[] away(Flight f) {
        double dx = f.mountPos.getX() - f.padPos.getX(), dz = f.mountPos.getZ() - f.padPos.getZ(), n = Math.hypot(dx, dz);
        return n < 0.5 ? new double[] {1, 0} : new double[] {dx / n, dz / n};
    }
    /** Minecraft yaw of a heading. */
    static float yaw(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    /** facing = +1: the tilt is measured away from the tower, -1: toward it (the ship coming home). */
    static Pose pose(Flight f, BigPath.At a, int facing) {
        double[] u = away(f);
        return new Pose(f.mountPos.getX() + 0.5 + u[0] * a.along(), CatchRules.standY(f.mountPos) + a.up(), f.mountPos.getZ() + 0.5 + u[1] * a.along(),
                yaw(u[0] * facing, u[1] * facing), (float) a.pitch(), 0, a.lit(), 0, (float) a.fins(), (float) a.flaps(), a.visible(), a.altM(), a.speedMs());
    }

    @Override public Pose poseAt(Flight f, int body, double t) {
        int out = f.reveal.contains("out") ? f.reveal.getInt("out") : -1;
        return pose(f, BigPath.ascent(body, t, failKind(f), f.reveal.getInt("failAt"), out, f.reveal.getInt("outAt"), CatchRules.catchUp(f)), 1);
    }

    @Override public List<Event> events(Flight f) {
        List<Event> e = new ArrayList<>();
        e.add(new Event(0, "ignition", "Ignition: 33 engines"));
        int fail = failKind(f), at = f.reveal.getInt("failAt");
        if (fail == BigPath.ABORT) {
            e.add(new Event(at, "abort", "Engines shut down on the pad"));
            e.add(new Event(at + 100, "done", "Done"));
            return e;
        }
        e.add(new Event(BigPath.LIFTOFF, "liftoff", "Liftoff"));
        e.add(new Event(BigPath.MAX_Q, "max_q", "Max-Q: greatest air pressure"));
        e.add(new Event(BigPath.MECO, "meco", "Booster engines cut back"));
        e.add(new Event(BigPath.HOT, Big.HOT_STAGING, "Hot staging: ship engines light"));
        e.add(new Event(BigPath.SEP, "separation", "Stage separation"));
        e.add(new Event(BigPath.BOOSTBACK, Big.BOOSTBACK, "Booster turns back"));
        if (fail == BigPath.MISS) {
            e.add(new Event(at, "landing_burn", "Booster landing burn: the catch is called off"));
            e.add(new Event(BigPath.CRASH, "booster_lost", "Booster came down short of the tower"));
        } else {
            e.add(new Event(BigPath.ARMS_OPEN, Big.ARMS_OPEN, "Tower arms ready"));
            e.add(new Event(BigPath.LAND, "landing_burn", "Booster landing burn"));
            e.add(new Event(BigPath.ARMS_CLOSE, Big.ARMS_CLOSE, "Arms closing"));
            if (fail == BigPath.HARD) e.add(new Event(at, "booster_lost", "The booster struck the tower arms"));
            else e.add(new Event(BigPath.CATCH, Big.CATCH, "The tower caught the booster"));
        }
        e.add(new Event(BigPath.IN_ORBIT, Big.IN_ORBIT, "The ship is in orbit"));
        e.add(new Event(BigPath.DEPLOY, "deploy", f.reveal.getBoolean("capsule") ? "Heavy load deployed" : "Satellites popping out of the side slot"));
        e.add(new Event(BigPath.ASCENT_DONE, "done", "Done"));
        if (f.reveal.contains("out")) e.add(new Event(f.reveal.getInt("outAt"), "engine_out", "One engine out, flying on 32"));
        if (fail == BigPath.ASCENT) {
            e.removeIf(x -> x.tick() >= at);
            e.add(new Event(at, "ascent_fail", "The rocket broke up"));
            e.add(new Event(at + 100, "done", "Done"));
        }
        e.sort(Comparator.comparingInt(Event::tick));   // stable: equal ticks keep the order above
        return e;
    }
}
