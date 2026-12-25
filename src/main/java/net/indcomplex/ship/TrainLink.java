/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.minecraft.server.level.ServerLevel;

public final class TrainLink {
    private TrainLink() {}

    /** waitTicks = real server ticks until the freight leaves (already divided by the dev speed-up); text = what the screen shows */
    public record Plan(long waitTicks, String text) {}

    public static java.util.function.BiFunction<ServerLevel, Integer, Plan> PLANNER = null;

    static final int INTERVAL = 3000, OFFSET = 500;   // game ticks: 3 game hours apart, at xx:30 (0 ticks = 06:00)

    static Plan plan(ServerLevel lv, int travelSecs) {
        if (PLANNER != null) { Plan p = PLANNER.apply(lv, travelSecs); if (p != null) return p; }
        long dt = lv.getDayTime() % 24000L;
        long next = dt < OFFSET ? OFFSET : ((dt - OFFSET) / INTERVAL + 1) * INTERVAL + OFFSET;
        long wait = next - dt;
        long run = travelSecs * 20L;
        return new Plan(Math.max(20L, wait / Ship.speedUp), "leaves " + clock(next) + ", arrives " + clock(next + run));
    }

    /** r6 link: the real timetable. from/to = the two stations; a pair without one direct line keeps the general freight times (goods change trains on the way). runSecs = ride time in seconds */
    record Ride(Plan plan, int runSecs) {}
    static Ride ride(ServerLevel lv, int travelSecs, net.indcomplex.rail.RailNet.Station from, net.indcomplex.rail.RailNet.Station to) {
        if (from != null && to != null && from.id != to.id) try {
            var sv = net.indcomplex.rail.Trains.nextFreight(lv, from.id, to.id);
            if (sv != null) {
                long wait = Math.max(20L, (sv.departDayTick() - lv.getDayTime()) / Ship.speedUp);
                int run = (int) Math.max(5, (sv.arriveDayTick() - sv.departDayTick()) / 20);
                return new Ride(new Plan(wait, "leaves " + hm(sv.departClock()) + ", arrives " + hm(sv.arriveClock())), run);
            }
        } catch (Throwable t) { net.indcomplex.IndComplex.LOG.warn("train link: {}", t.toString()); }
        return new Ride(plan(lv, travelSecs), travelSecs);
    }
    private static String hm(int m) { m = ((m % 1440) + 1440) % 1440; return String.format("%02d:%02d", m / 60, m % 60); }

    static String clock(long t) {
        long h = (t / 1000 + 6) % 24, m = (t % 1000) * 60 / 1000;
        return String.format("%02d:%02d", h, m);
    }
}
