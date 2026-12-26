/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.Plans;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 042 milsite: straight wall runs inside a layout, and what makes a finished defense piece work (gate, marks, its special block). */
final class SiteWalls {
    private SiteWalls() {}

    static boolean is(Slot s) { return s.run.length == 7; }
    static int length(Slot s) { return Math.abs(s.run[2] - s.run[0]) + Math.abs(s.run[3] - s.run[1]) + 1; }
    private static BlockPos gate(Slot s) { return s.run[6] == 1 ? new BlockPos(s.run[4], s.floorY, s.run[5]) : Plans.NO_GATE; }

    static Plans.Plan plan(ServerLevel lv, Slot s) {
        Catalogue.Wall w = Catalogue.wall(s.piece);
        if (w == null) return null;
        Map<Long, Integer> known = new HashMap<>();
        for (int x = Math.min(s.run[0], s.run[2]); x <= Math.max(s.run[0], s.run[2]); x++)
            for (int z = Math.min(s.run[1], s.run[3]); z <= Math.max(s.run[1], s.run[3]); z++) known.put(BlockPos.asLong(x, 0, z), s.floorY);
        return Plans.wall(lv, w, s.tier, s.run[0], s.run[1], s.run[2], s.run[3], gate(s), known);
    }

    /** Foundation and wall slots of one run; null when this server has no such wall. */
    static List<Slot> slots(ServerLevel lv, Catalogue.Firm f, String wall, int tier, int[] run) {
        Catalogue.Wall w = Catalogue.wall(wall);
        if (w == null) return null;
        Slot probe = new Slot();
        probe.piece = wall; probe.tier = tier; probe.run = run; probe.floorY = 64;
        Plans.Plan plan = plan(lv, probe);
        if (plan == null || plan.isEmpty()) return null;
        long price = Catalogue.wallPerCell(f, w, tier) * length(probe) + (run[6] == 1 ? Catalogue.gatePrice(f, tier) : 0), low = Math.round(price * CrewRates.FOUNDATION);
        List<Slot> out = new ArrayList<>();
        for (String kind : new String[]{"foundation", "building"}) {
            Slot s = Campus.ground(kind, plan.x0, plan.z0, plan.x1, plan.z1);
            s.piece = wall; s.tier = tier; s.run = run.clone();
            s.price = kind.equals("foundation") ? low : price - low;
            out.add(s);
        }
        return out;
    }

    /** Fills the record of a finished wall or defense piece as the construction firms do, so gates, posts, weapons and upgrades find it. */
    static void record(Slot s, Plans.Plan plan, ConstructData.Site c) {
        Catalogue.Piece p = Catalogue.piece(s.piece);
        if (!is(s) && (p == null || !p.fort())) return;
        if (is(s)) {
            c.wall = true;
            c.x1 = s.run[0]; c.z1 = s.run[1]; c.x2 = s.run[2]; c.z2 = s.run[3]; c.gateAt = gate(s); c.cx = c.x1; c.cz = c.z1;
            c.grounds.putAll(plan.grounds);
        }
        for (BlockPos q : plan.gate) { BlockState g = plan.blocks.get(q); if (g != null && !g.isAir()) { c.gate.add(q); c.gateState.add(g); } }
        c.marks.putAll(plan.marks);
    }
    static void finished(ServerLevel lv, ConstructData.Site c) { if (!c.marks.isEmpty()) Jobs.siteSpecials(lv, c); }
}
