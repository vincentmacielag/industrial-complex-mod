/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import java.util.List;

/**
 * A flight plan. Pure: the same Flight and t give the same answer on server, renderer, feed and replay.
 * It may read the flight's positions and "reveal", never outcome or seed. t = ticks since ignition, negative in the countdown.
 */
public interface MissionProfile {
    /** name: ignition, liftoff, max_q, meco, separation, deploy, entry_burn, landing_burn, legs, touchdown, booster_down, booster_lost, ascent_fail, done. label: short plain English for timelines. */
    record Event(int tick, String name, String label) {}

    /** Number of separately drawn bodies (body 0 = the one the chase camera follows first). */
    default int bodies(Flight f) { return 1; }
    /** Which model: "cricket", "heron_stack", "heron_booster", "heron_upper", "fairing_left", "fairing_right". */
    String model(Flight f, int body);
    Pose poseAt(Flight f, int body, double t);
    /** Sorted by tick. The last one is "done". */
    List<Event> events(Flight f);
    default int durationTicks(Flight f) { List<Event> e = events(f); return e.isEmpty() ? 0 : e.get(e.size() - 1).tick(); }
}
