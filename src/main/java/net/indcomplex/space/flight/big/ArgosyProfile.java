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
import java.util.List;

/**
 * Big.RETURN: the ship comes home belly first through the plasma, flips upright, burns and is caught, then set on the
 * booster (or the mount). One body. Pure: reads mountPos, padPos (tower base) and reveal: fail, failAt, onBooster.
 * Belly (heat tiles) = the model's +Z side when it stands at yaw 0. Plasma: between the events "entry" and "entry_end".
 */
public final class ArgosyProfile implements MissionProfile {
    @Override public String model(Flight f, int body) { return Big.MODEL_SHIP; }

    @Override public Pose poseAt(Flight f, int body, double t) {
        BigPath.At a = BigPath.descent(t, AnvilProfile.failKind(f), f.reveal.getInt("failAt"), CatchRules.catchUp(f), CatchRules.setDown(f));
        return AnvilProfile.pose(f, a, -1);
    }

    @Override public List<Event> events(Flight f) {
        int fail = AnvilProfile.failKind(f), at = f.reveal.getInt("failAt");
        List<Event> e = new ArrayList<>();
        e.add(new Event(0, "ignition", "Deorbit burn"));
        e.add(new Event(BigPath.ENTRY, Big.ENTRY, "Entry: belly first, plasma"));
        if (fail == BigPath.ASCENT) {
            e.add(new Event(at, Big.SHIP_LOST, "The ship broke up during entry"));
            e.add(new Event(at + 100, "done", "Done"));
            return e;
        }
        e.add(new Event(BigPath.ENTRY_END, "entry_end", "Through the plasma"));
        if (fail == BigPath.MISS) {
            e.add(new Event(BigPath.FLIP, Big.FLIP, "The flip failed"));
            e.add(new Event(BigPath.R_CRASH, Big.SHIP_LOST, "The ship came down short of the tower"));
        } else {
            e.add(new Event(BigPath.R_ARMS_OPEN, Big.ARMS_OPEN, "Tower arms ready"));
            e.add(new Event(BigPath.FLIP, Big.FLIP, "Flip upright"));
            e.add(new Event(BigPath.FLIP_END, "landing_burn", "Landing burn"));
            e.add(new Event(BigPath.R_ARMS_CLOSE, Big.ARMS_CLOSE, "Arms closing"));
            if (fail == BigPath.HARD) e.add(new Event(at, Big.SHIP_LOST, "The ship struck the tower arms"));
            else e.add(new Event(BigPath.R_CATCH, Big.CATCH, "The tower caught the ship"));
        }
        e.add(new Event(BigPath.RETURN_DONE, "done", "Done"));
        return e;
    }
}
