/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** One live raid or war wave (runtime only; the ledger and war records are saved in WarData). */
final class Raid {
    static final int WARN = 0, WAVE = 1, BREAK = 2, ENDED = 3;
    final UUID owner;
    final ServerLevel level;
    final String source, name, kind;      // kind: nation | crime
    final boolean war, test;
    int phase = WARN, stage = 1, waveNo, wavesTotal = 1;
    long phaseEnd, waveStart, lastWarnAlert;
    BlockPos objective, center;
    int hold, repaired;
    final List<UUID> units = new ArrayList<>();
    final Set<UUID> down = new HashSet<>();
    final Map<UUID, Vec3> lastPos = new HashMap<>();
    final Map<UUID, Integer> stalled = new HashMap<>();
    final Map<UUID, Integer> missing = new HashMap<>();
    final Map<UUID, Integer> stuckFar = new HashMap<>();
    int kills, salvageDropped, breaches, dropped;
    Facilities.Facility site;
    int strength, spawnFails;
    boolean allied;
    final List<UUID> allies = new ArrayList<>();

    Raid(UUID owner, ServerLevel level, String source, String name, String kind, boolean war, boolean test) {
        this.owner = owner; this.level = level; this.source = source; this.name = name; this.kind = kind; this.war = war; this.test = test;
    }
    String tag() { return "indc_raid_" + owner; }
}
