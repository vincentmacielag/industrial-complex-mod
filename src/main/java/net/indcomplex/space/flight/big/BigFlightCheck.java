/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.space.*;
import net.indcomplex.space.flight.FlightTick;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

/**
 * The flight lines of /indc check big, on throw-away records: the two flight plans (order, no jumps, never into the tower,
 * ends where the rocket stands) and what each outcome leaves in the records, with a restart in the middle.
 */
final class BigFlightCheck {
    private BigFlightCheck() {}
    interface Line { void check(String point, boolean ok, Object info); }

    private static final String OWNER = "p:check";
    private static final BlockPos MOUNT = new BlockPos(0, 64, 0);

    static void run(Line r) {
        for (int dist : new int[] {CLOSEST, 16}) {
            for (String fail : new String[] {"", "abort", "ascent", "miss", "hard"}) path(r, Big.ASCENT, fail, dist);
            for (String fail : new String[] {"", "ascent", "miss", "hard"}) path(r, Big.RETURN, fail, dist);
        }
        records(r, "", true);
        for (String fail : new String[] {"abort", "ascent", "miss", "hard"}) records(r, fail, false);
        for (String fail : new String[] {"ascent", "miss", "hard"}) lostShip(r, fail);
    }
    private static final int CLOSEST = 7;

    private static CompoundTag outcome(String profile, String fail) {
        boolean up = profile.equals(Big.ASCENT);
        int at = switch (fail) {
            case "abort" -> BigPath.LIFTOFF / 2;
            case "ascent" -> up ? 700 : 800;
            case "miss" -> up ? BigPath.LAND : BigPath.FLIP;
            case "hard" -> (up ? BigPath.CATCH : BigPath.R_CATCH) - BigPath.HARD_EARLY;
            default -> 0;
        };
        CompoundTag t = new CompoundTag();
        t.putString("fail", fail); t.putInt("failAt", at); t.putInt("out", -1);
        return t;
    }
    private static Flight flight(String profile, String fail, int dist) {
        Flight f = new Flight();
        f.owner = OWNER; f.profile = profile; f.mountPos = MOUNT; f.padPos = MOUNT.west(dist);
        f.outcome = outcome(profile, fail);
        return f;
    }

    /** The whole plan of one flight as a client would see it when everything is revealed. */
    private static void path(Line r, String profile, String fail, int dist) {
        MissionProfile p = Profiles.get(profile);
        Flight f = flight(profile, fail, dist);
        if (!fail.isEmpty()) { f.reveal.putString("fail", fail); f.reveal.putInt("failAt", f.outcome.getInt("failAt")); }
        if (profile.equals(Big.RETURN)) f.reveal.putBoolean("onBooster", true);
        String name = "big: " + (profile.equals(Big.ASCENT) ? "launch" : "return") + (fail.isEmpty() ? "" : " (" + fail + ")") + ", tower " + dist + " away";
        List<MissionProfile.Event> ev = p.events(f);
        boolean order = ev.get(0).name().equals("ignition") && ev.get(ev.size() - 1).name().equals("done");
        for (int i = 1; i < ev.size(); i++) order &= ev.get(i).tick() >= ev.get(i - 1).tick();
        r.check(name + ": events in order, done last", order, ev);
        int end = ev.get(ev.size() - 1).tick();
        String jump = "", tower = "", ground = "";
        Pose[] last = new Pose[p.bodies(f)];
        double arm = CatchRules.armY(f, 0);
        for (int t = 0; t <= end; t++) {
            for (int b = 0; b < last.length; b++) {
                Pose q = p.poseAt(f, b, t), was = last[b];
                last[b] = q;
                if (!q.visible()) continue;
                double len = p.model(f, b).equals(Big.MODEL_STACK) ? BigPath.BOOSTER_LEN + BigPath.SHIP_LEN
                        : p.model(f, b).equals(Big.MODEL_BOOSTER) ? BigPath.BOOSTER_LEN : BigPath.SHIP_LEN;
                if (was != null && was.visible() && jump.isEmpty()
                        && (Math.hypot(Math.hypot(q.x() - was.x(), q.y() - was.y()), q.z() - was.z()) > 12 || Math.abs(q.pitch() - was.pitch()) > 3.5))
                    jump = "tick " + t + " body " + b;
                // the tower stands on the -x side of the mount: no point of a body's axis below its top may come nearer than on the mount
                for (int i = 0; i <= 10; i++) {
                    double s = len * i / 10, x = q.x() + Math.sin(Math.toRadians(q.pitch())) * s * -Math.sin(Math.toRadians(q.yaw())),
                            y = q.y() + Math.cos(Math.toRadians(q.pitch())) * s;
                    if (tower.isEmpty() && y < f.padPos.getY() + 90 && x < MOUNT.getX() + 0.5 - 1.0) tower = "tick " + t + " body " + b + " at " + (MOUNT.getX() + 0.5 - x);
                    if (ground.isEmpty() && y < MOUNT.getY() - 1.0) ground = "tick " + t + " body " + b + " at y " + y;
                }
            }
            double now = CatchRules.armY(f, t);
            if (jump.isEmpty() && Math.abs(now - arm) > 3) jump = "tick " + t + " arms";
            arm = now;
        }
        r.check(name + ": nothing jumps", jump.isEmpty(), jump);
        r.check(name + ": never into the tower", tower.isEmpty(), tower);
        r.check(name + ": never under the ground", ground.isEmpty(), ground);
        if (!fail.isEmpty()) return;
        Pose down = profile.equals(Big.ASCENT) ? p.poseAt(f, 1, end) : p.poseAt(f, 0, end);
        double want = CatchRules.standY(MOUNT) + (profile.equals(Big.RETURN) ? BigPath.BOOSTER_LEN : 0);
        r.check(name + ": ends standing over the mount", Math.abs(down.x() - 0.5) < 0.1 && Math.abs(down.y() - want) < 0.1 && Math.abs(down.pitch()) < 0.5, down);
    }

    private static Vehicle vehicle(SpaceData d, String type) {
        Vehicle v = new Vehicle();
        v.type = type; v.owner = OWNER; v.mountPos = MOUNT; v.state = Vehicle.State.FLYING; v.staticFired = true;
        d.vehicles.put(v.id, v);
        return v;
    }
    private static Flight fly(SpaceData d, String profile, String fail, List<Vehicle> who) {
        Flight f = flight(profile, fail, 9);
        for (Vehicle v : who) f.vehicleIds.add(v.id);
        f.extra.putString("before", "READY");
        d.flights.put(f.id, f);
        return f;
    }
    /** Runs a flight tick by tick to its end; half way the records are saved and read back, as over a restart. */
    private static Flight play(SpaceData d, Flight f, long restartAt) {
        for (long t = 0; t <= 5000 && f.active(); t += 5) {
            FlightTick.replay(d, f, t);
            if (t != restartAt || !f.active()) continue;
            f = Flight.load(f.save());
            d.flights.put(f.id, f);
            List<Vehicle> saved = new ArrayList<>();
            for (Vehicle v : d.vehicles.values()) saved.add(Vehicle.load(v.save()));
            d.vehicles.clear();
            for (Vehicle v : saved) d.vehicles.put(v.id, v);
        }
        return f;
    }
    private static Vehicle of(SpaceData d, String type) {
        for (Vehicle v : d.vehicles.values()) if (v.type.equals(type)) return v;
        return null;
    }

    private static void records(Line r, String fail, boolean thenHome) {
        for (long restart : new long[] {-1, 40, 1000, 2800}) {
            SpaceData d = new SpaceData();
            Vehicle booster = vehicle(d, Big.ANVIL), ship = vehicle(d, Big.ARGOSY);
            booster.oxygen = Big.STACK_OXYGEN + 4;
            Big.setMethane(booster, Big.STACK_METHANE + 2);
            Flight f = play(d, fly(d, Big.ASCENT, fail, List.of(booster, ship)), restart);
            Vehicle b = of(d, Big.ANVIL), s = of(d, Big.ARGOSY);
            String name = "big: launch" + (fail.isEmpty() ? "" : " (" + fail + ")") + (restart < 0 ? "" : ", restart at tick " + restart);
            String got = f.state + " booster " + (b == null ? "gone" : b.state + " ox " + b.oxygen + " ch4 " + Big.methane(b) + " flights " + b.flights)
                    + ", ship " + (s == null ? "gone" : s.state + (Big.inOrbit(s) ? " in orbit" : ""));
            boolean ok = switch (fail) {
                case "abort" -> f.state == Flight.State.ABORTED && b != null && b.state == Vehicle.State.READY && b.oxygen == 40 && Big.methane(b) == 12
                        && s != null && s.state == Vehicle.State.READY;
                case "ascent" -> f.state == Flight.State.FAILED && b == null && s == null;
                case "miss", "hard" -> f.state == Flight.State.DONE && b == null && s != null && Big.inOrbit(s);
                default -> f.state == Flight.State.DONE && b != null && b.state == Vehicle.State.NEEDS_SERVICE && b.oxygen == 4 && Big.methane(b) == 2
                        && b.flights == 1 && s != null && Big.inOrbit(s);
            };
            r.check(name + ": the records are right", ok, got);
            if (!thenHome || !ok) continue;
            Flight back = play(d, fly(d, Big.RETURN, "", List.of(s)), restart);
            s = of(d, Big.ARGOSY);
            r.check("big: the ship comes home" + (restart < 0 ? "" : ", restart at tick " + restart) + ": caught, waiting for service",
                    back.state == Flight.State.DONE && s != null && !Big.inOrbit(s) && s.state == Vehicle.State.NEEDS_SERVICE && s.flights == 1,
                    back.state + " " + (s == null ? "gone" : s.state));
        }
    }
    private static void lostShip(Line r, String fail) {
        SpaceData d = new SpaceData();
        Vehicle booster = vehicle(d, Big.ANVIL), ship = vehicle(d, Big.ARGOSY);
        booster.state = Vehicle.State.READY;
        Flight f = play(d, fly(d, Big.RETURN, fail, List.of(ship)), 900);
        r.check("big: return (" + fail + "): only the ship is lost", of(d, Big.ARGOSY) == null && of(d, Big.ANVIL) != null && !f.active(), f.state);
    }
}
