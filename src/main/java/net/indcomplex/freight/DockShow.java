/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.freight;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;

/** A full Export Dock: a clank and a crate lifted off it. Show only. */
public final class DockShow {
    private DockShow() {}
    private static final int TIME = 100;
    private static final class Lift { ServerLevel lv; BlockPos at; Entity box; int t; }
    private static final List<Lift> LIFTS = new ArrayList<>();

    /** the dock at `at` has just been filled */
    public static void full(long at) {
        try {
            if (!net.indcomplex.core.Lanes.on("freight")) return;
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server == null || LIFTS.size() >= 3) return;
            ServerLevel lv = server.overworld();
            BlockPos p = BlockPos.of(at);
            if (lv.getNearestPlayer(p.getX(), p.getY(), p.getZ(), 64, false) == null || LIFTS.stream().anyMatch(l -> l.at.equals(p))) return;
            start(lv, p);
        } catch (Throwable t) { IndComplex.LOG.warn("[freight] dock show skipped: {}", t.toString()); }
    }

    static boolean start(ServerLevel lv, BlockPos at) {
        Lift l = new Lift();
        l.lv = lv; l.at = at.immutable();
        l.box = Freight.box(lv, at.getCenter().add(0, 0.5, 0));
        if (l.box == null) return false;
        LIFTS.add(l);
        lv.playSound(null, at, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.4f, 0.8f);
        return true;
    }

    static boolean owns(Entity e) { return LIFTS.stream().anyMatch(l -> l.box == e); }
    static int running() { return LIFTS.size(); }

    static void tick() {
        for (var it = LIFTS.iterator(); it.hasNext(); ) {
            Lift l = it.next();
            if (++l.t >= TIME || l.box.isRemoved() || !l.lv.isPositionEntityTicking(l.at)) { l.box.discard(); it.remove(); continue; }
            double up = Math.min(1.0, l.t / 60.0) * 3.0, out = Math.max(0, l.t - 60) / 40.0 * 2.0;
            l.box.moveTo(l.at.getX() + 0.5 + out, l.at.getY() + 1.0 + up, l.at.getZ() + 0.5, 0, 0);
            if (l.t == 20 || l.t == 45) l.lv.playSound(null, l.at, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 1f, 0.7f);
            if (l.t == 60) l.lv.playSound(null, l.at, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1f, 0.8f);
        }
    }

    static void clear() {
        for (Lift l : LIFTS) l.box.discard();
        LIFTS.clear();
    }
}
