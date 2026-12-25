/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Missile test range bookkeeping: loaded range targets per level, and the consoles that currently run a test. */
public final class Range {
    private Range() {}
    public static final Map<ResourceKey<Level>, Set<BlockPos>> TARGETS = new ConcurrentHashMap<>();
    public static final Set<RangeConsoleBlockEntity> ACTIVE = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public static void addTarget(Level l, BlockPos p) { TARGETS.computeIfAbsent(l.dimension(), k -> ConcurrentHashMap.newKeySet()).add(p.immutable()); }
    public static void removeTarget(Level l, BlockPos p) { Set<BlockPos> s = TARGETS.get(l.dimension()); if (s != null) s.remove(p); }
    public static List<BlockPos> targetsNear(Level l, BlockPos c, int radius) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : TARGETS.getOrDefault(l.dimension(), Set.of()))
            if (Math.hypot(p.getX() - c.getX(), p.getZ() - c.getZ()) <= radius) out.add(p);
        out.sort(Comparator.comparingLong(BlockPos::asLong));
        return out;
    }

    /** A tactical missile exploded here. */
    public static void onImpact(ServerLevel level, Vec3 at, UUID shooter) {
        if (shooter == null) return;
        for (RangeConsoleBlockEntity c : new ArrayList<>(ACTIVE))
            if (c.getLevel() == level) c.onImpact(at, shooter);
    }
}
