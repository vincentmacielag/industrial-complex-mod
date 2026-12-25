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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class ThreatHooks {
    private ThreatHooks() {}

    /** Threat fills this. True = the machine at pos is damaged: planner, robots and hired workers skip it and say SKIP_DAMAGED. */
    public interface DamagedMachine { boolean at(ServerLevel lv, BlockPos pos); }
    public static DamagedMachine damaged = (lv, pos) -> false;
    public static final String SKIP_DAMAGED = "Damaged: repair it in the War Room.";

    /** One damaged machine for the damage screen. */
    public record Broken(BlockPos pos, String name, long price) {}
    /** Threat fills these two; the damage screen (repair) shows and calls them. repair returns "" or why not. */
    public interface Machines {
        List<Broken> list(ServerPlayer p);
        String repair(ServerPlayer p, BlockPos pos);
    }
    public static Machines machines = null;

    /** Repair fills this. Builder orders (Jobs.start, campus) call it so old wall pieces never appear inside a new building. */
    public interface Covered { void box(ServerLevel lv, BoundingBox box); }
    public static Covered covered = (lv, box) -> {};
    /** The same for single spots: a fort order changes pieces far apart, and a box around them would take the land between. */
    public static java.util.function.BiConsumer<ServerLevel, java.util.Set<net.minecraft.core.BlockPos>> coveredAt = (lv, at) -> {};

    public interface Alerts {
        void warn(ServerPlayer p, Facilities.Facility f, String text, long attackAtGameTime);
        void clear(ServerPlayer p, Facilities.Facility f);
    }
    public static final List<Alerts> alerts = new ArrayList<>();
}
