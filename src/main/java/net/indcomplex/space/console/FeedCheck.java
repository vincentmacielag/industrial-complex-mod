/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.console;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.space.ConsoleTabs;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Profiles;

import java.util.List;

/** FEED part of /indc check space. Synchronous; do not call r.done(). Leave nothing behind. */
public final class FeedCheck {
    private FeedCheck() {}
    public static void run(Checks.Report r) {
        r.check("mission screen costs $1,500", Prices.base("indcomplex:" + WallBlock.ID) == WallBlock.PRICE, Prices.base("indcomplex:" + WallBlock.ID));
        for (String id : new String[] {"fleet", "contracts", "countdown", "map", "reports"})
            r.check("console tab " + id + " has data", ConsoleTabs.get(id) != null);
        boolean inside = true;
        for (Orbits.Orbit o : new Orbits.Orbit[] {Orbits.PARKING, Orbits.NETWORK, Orbits.OBSERVATION, Orbits.NAVIGATION}) {
            double lim = o.incl() > 90 ? 180 - o.incl() : o.incl();
            for (int t = 0; t < 7200; t += 97) {
                double[] p = Orbits.track(o, 20, t);
                inside &= Math.abs(p[0]) <= lim + 0.01 && p[1] >= -180 && p[1] <= 180;
            }
        }
        r.check("ground tracks stay within their inclination", inside);
        List<MissionProfile.Event> ev = List.of(new MissionProfile.Event(0, "ignition", "Ignition"), new MissionProfile.Event(40, "liftoff", "Liftoff"),
                new MissionProfile.Event(600, "separation", "Separation"), new MissionProfile.Event(900, "landing_burn", "Landing burn"),
                new MissionProfile.Event(1000, "done", "Done"));
        r.check("camera: pad at liftoff", Director.pick(ev, 60, 2).camera() == Director.PAD);
        r.check("camera: split screen after separation", Director.pick(ev, 700, 2).split() && !Director.pick(ev, 700, 1).split());
        r.check("camera: booster for the landing burn", Director.pick(ev, 920, 2).camera() == Director.BOOSTER);
        List<MissionProfile.Event> held = List.of(new MissionProfile.Event(0, "ignition", "Ignition"), new MissionProfile.Event(200, "done", "Done"));
        r.check("camera: a static fire stays at the pad", Director.pick(held, 20, 1).camera() == Director.PAD);
        MissionProfile hop = Profiles.get(Profiles.HOP);
        r.check("the hop has a timeline for the video", hop != null);
    }
}
