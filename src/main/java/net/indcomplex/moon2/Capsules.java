/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.space.SpaceApi;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.crew.Trip;
import net.indcomplex.space.crew.TripData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

/** Is the Heron on this mount drawn with a crew capsule instead of its fairing? */
public final class Capsules {
    private Capsules() {}

    /** A capsule is fitted at a crew gantry of this mount, and the rocket is going up with people (or for no satellite). */
    public static boolean on(MinecraftServer s, BlockPos mount, String owner) {
        if (!Moon2.on() || !Trip.on()) return false;
        SpaceData space = SpaceData.get(s);
        for (var e : TripData.get(s).gantries.entrySet()) {
            TripData.Gantry g = e.getValue();
            if (g.capsule.isEmpty() || !mount.equals(Trip.mountFor(space, e.getKey(), owner)) || !OwnerKey.of(s.overworld(), e.getKey()).equals(owner)) continue;
            var job = SpaceApi.money.accepted(s, owner);
            return !g.seats.isEmpty() || job.isEmpty() || Kinds.CREW_ORBIT.equals(job.getString("kind"));
        }
        return false;
    }
}
