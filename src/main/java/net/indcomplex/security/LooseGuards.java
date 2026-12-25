/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.IndComplex;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.rail.TrainEntity;
import net.indcomplex.vehicles.CashTruck;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.Set;

public final class LooseGuards {
    private LooseGuards() {}

    /** Places that stay. A guard with any other post name is not brought back; add the name here if it should be. */
    public static final Set<String> PERMANENT = Set.of("bank", "casino", "property", "shop", "gate", "hq", "port", "town");
    /** Post names of loose guards, dropped from the saved posts of older worlds (stash and lab guards are topped up by their own site). */
    public static final Set<String> LOOSE = Set.of("truck", "train", "ship", "hijack", "stash", "lab", "reinforcement");
    private static final Set<String> TRAVEL = Set.of("truck", "train", "ship");

    private static boolean loose;
    private static int sentHome;

    /** Spawn a guard that belongs to something temporary. Use this instead of Hooks.spawnGuard for everything that is not a place. */
    public static Entity spawn(ServerLevel l, BlockPos pos, String post) {
        loose = true;
        try { return net.indcomplex.core.Hooks.spawnGuard.spawn(l, pos, null, post); } finally { loose = false; }
    }

    /** Should this fresh ownerless guard become a post that is refilled? */
    public static boolean isPost(ServerLevel l, String post) {
        if (loose || LOOSE.contains(post) || l.dimension() != Level.OVERWORLD) return false;
        if (PERMANENT.contains(post)) return true;
        IndComplex.LOG.warn("guards: '{}' is not a known place, this guard will not come back after it dies (see LooseGuards.PERMANENT)", post);
        return false;
    }

    /**
     * Every 5 s for a truck / train / ship guard (or a gang site guard that lost its site): with nothing left to guard nearby it goes home, after 1 minute if nobody is near, after 3 at
     * the latest. Never while it rides, fights, or belongs to a running job. This also clears the ones older versions left behind.
     */
    static int check(SecurityGuard g, String post, int idle) {
        if (g.getOwnerId() != null || !(g.level() instanceof ServerLevel l)) return 0;
        // a gang site guard without its site tag is one that older versions brought back as a post: no site counts or removes it
        boolean orphan = (post.equals("stash") || post.equals("lab")) && g.getTags().stream().noneMatch(t -> t.startsWith("uw_site_"));
        if (!orphan && !TRAVEL.contains(post)) return 0;
        if (g.isPassenger() || g.getTarget() != null || !orphan && atWork(l, g, post)) return 0;
        idle += 100;
        if (idle >= 3600 || idle >= 1200 && l.getNearestPlayer(g, 32) == null) { g.discard(); sentHome++; }
        return idle;
    }

    private static boolean atWork(ServerLevel l, SecurityGuard g, String post) {
        return switch (post) {
            case "truck" -> !l.getEntitiesOfClass(CashTruck.class, g.getBoundingBox().inflate(64)).isEmpty() || net.indcomplex.crime.LedgerJobs.owns(l.getServer(), g.getUUID());
            case "train" -> net.indcomplex.rail.Rail.guards(g.getUUID()) || !l.getEntitiesOfClass(TrainEntity.class, g.getBoundingBox().inflate(96)).isEmpty();
            default -> !l.getEntitiesOfClass(NpcShip.class, g.getBoundingBox().inflate(90, 40, 90)).isEmpty();
        };
    }

    /** How many went home since the last call (for the log). */
    public static int takeSentHome() { int n = sentHome; sentHome = 0; return n; }
}
