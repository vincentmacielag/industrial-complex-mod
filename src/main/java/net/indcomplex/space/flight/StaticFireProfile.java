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
import net.indcomplex.space.Kits;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;

import java.util.List;

/**
 * A static fire: the vehicle is held down and burns for 8 s. mountPos = where. Reads from reveal: vehicle (type),
 * onMount (stands on a launch mount), upper (the upper stage is stacked).
 */
public final class StaticFireProfile implements MissionProfile {
    public static final int BURN = 160, END = 200;
    private static final List<Event> EVENTS = List.of(new Event(0, "ignition", "Ignition"),
            new Event(BURN, "shutdown", "Engines off"), new Event(END, "done", "Test passed"));

    @Override public String model(Flight f, int body) {
        if (net.indcomplex.space.Big.ANVIL.equals(f.reveal.getString("vehicle")))
            return f.reveal.getBoolean("upper") ? net.indcomplex.space.Big.MODEL_STACK : net.indcomplex.space.Big.MODEL_BOOSTER;
        if (!Kits.HERON.equals(f.reveal.getString("vehicle"))) return "cricket";
        return f.reveal.getBoolean("upper") ? "heron_stack" : "heron_booster";
    }
    @Override public List<Event> events(Flight f) { return EVENTS; }

    @Override public Pose poseAt(Flight f, int body, double t) {
        boolean heron = Kits.HERON.equals(f.reveal.getString("vehicle"));
        long lit = t >= 0 && t < BURN ? (heron ? HeronPath.ALL_ENGINES : 1L) : 0L;
        if (net.indcomplex.space.Big.ANVIL.equals(f.reveal.getString("vehicle")) && lit != 0) lit = net.indcomplex.space.flight.big.BigPath.ALL33;
        double y = f.mountPos.getY() + (f.reveal.getBoolean("onMount") ? 5 : 1);
        return new Pose(f.mountPos.getX() + 0.5, y, f.mountPos.getZ() + 0.5, f.reveal.getFloat("yaw"), 0, 0, lit, heron ? 0 : 1, 0, 0, true, 0, 0);
    }
}
