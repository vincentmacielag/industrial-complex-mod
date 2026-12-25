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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Heron: nine engines, separation, upper stage to orbit, booster flips back and lands on the pad. 3 minutes.
 * Bodies: 0 the whole stack (after separation hidden, placed with the upper stage), 1 booster, 2 upper stage (drawn without
 * fairing), 3 and 4 fairing halves. HUD numbers are real-scale; the block path is squeezed (HeronPath.blocksUp/Along).
 * Reads from reveal only: fail ("abort", "ascent", "hard", "miss"), failAt, out (engine number), outAt.
 */
public final class HeronProfile implements MissionProfile {
    private static final String[] MODELS = {"heron_stack", "heron_booster", "heron_upper", "fairing_left", "fairing_right"};
    /** Downrange is due east (+x); yaw -90 in Minecraft's convention. */
    private static final float EAST = -90;

    @Override public int bodies(Flight f) { return MODELS.length; }
    @Override public String model(Flight f, int body) { return MODELS[body]; }

    static int failKind(Flight f) {
        return switch (f.reveal.getString("fail")) {
            case "abort" -> HeronPath.PAD_ABORT;
            case "ascent" -> HeronPath.BREAKUP;
            case "hard" -> HeronPath.HARD;
            case "miss" -> HeronPath.MISS;
            default -> HeronPath.FINE;
        };
    }

    @Override public Pose poseAt(Flight f, int body, double t) {
        HeronPath p = HeronPath.get();
        int out = f.reveal.contains("out") ? f.reveal.getInt("out") : -1;
        double[] b = p.body(body, t, failKind(f), f.reveal.getInt("failAt"), out, f.reveal.getInt("outAt"));
        double x0 = f.mountPos.getX() + 0.5, y0 = f.mountPos.getY() + 5, z0 = f.mountPos.getZ() + 0.5;
        double x1 = f.padPos.getX() + 0.5, y1 = HopperProfile.padY(f), z1 = f.padPos.getZ() + 0.5;
        double k = b[10];
        float pitch = (float) b[3];
        return new Pose(x0 + (x1 - x0) * k + b[0], y0 + (y1 - y0) * k + b[1], z0 + (z1 - z0) * k + b[2],
                EAST, pitch, 0, (long) b[4], (float) b[5], (float) b[6], 0, b[7] > 0.5, b[8], b[9]);
    }

    @Override public List<Event> events(Flight f) {
        HeronPath p = HeronPath.get();
        List<Event> e = new ArrayList<>();
        e.add(new Event(0, "ignition", "Ignition"));
        int fail = failKind(f), at = f.reveal.getInt("failAt");
        if (fail == HeronPath.PAD_ABORT) {
            e.add(new Event(at, "abort", "Engines shut down on the pad"));
            e.add(new Event(at + 100, "done", "Done"));
            return e;
        }
        e.add(new Event(HeronPath.LIFTOFF_TICK, "liftoff", "Liftoff"));
        e.add(new Event(p.maxQTick, "max_q", "Max-Q: greatest air pressure"));
        e.add(new Event(p.mecoTick, "meco", "Main engine cutoff"));
        e.add(new Event(p.sepTick, "separation", "Stage separation"));
        e.add(new Event(p.flipTick, "flip", "Booster flips around"));
        e.add(new Event(p.upperTick, "upper_ignition", "Upper stage ignition"));
        e.add(new Event(p.boostTick, "boostback", "Boostback burn"));
        e.add(new Event(p.fairingTick, "fairing", "Fairing separation"));
        e.add(new Event(p.finsTick, "grid_fins", "Grid fins out"));
        e.add(new Event(p.entryTick, "entry_burn", "Entry burn"));
        e.add(new Event(p.landTick, "landing_burn", "Landing burn"));
        e.add(new Event(p.legsTick, "legs", "Legs out"));
        if (fail == HeronPath.HARD || fail == HeronPath.MISS)
            e.add(new Event(p.touchTick, "booster_lost", fail == HeronPath.HARD ? "Booster hit too hard" : "Booster missed the pad"));
        else {
            e.add(new Event(p.touchTick, "touchdown", "Touchdown"));
            e.add(new Event(p.touchTick, "booster_down", "Booster landed"));
        }
        e.add(new Event(p.secoTick, "seco", "Upper engine cutoff"));
        e.add(new Event(p.deployTick, "deploy", "Satellite deployed"));
        e.add(new Event(HeronPath.DONE_TICK, "done", "Done"));
        if (f.reveal.contains("out")) e.add(new Event(f.reveal.getInt("outAt"), "engine_out", "One engine out, flying on eight"));
        if (fail == HeronPath.BREAKUP) {
            e.removeIf(x -> x.tick() >= at);
            e.add(new Event(at, "ascent_fail", "The rocket broke up"));
            e.add(new Event(at + 100, "done", "Done"));
        }
        e.sort(Comparator.comparingInt(Event::tick));   // stable: equal ticks keep the order above
        return e;
    }
}
