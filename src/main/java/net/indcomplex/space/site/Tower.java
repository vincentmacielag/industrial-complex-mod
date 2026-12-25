/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.space.Big;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The launch tower beside a mount, read from the site list only (no world, no chunks; server and self-check).
 * base = its lowest section; sections = blocks stacked on base (8 count); arms = catch arms touching the 8th section.
 * Section k (0..7) is drawn 10 tall at base height + 10 k, so the drawn tower is far taller than the blocks.
 */
public record Tower(BlockPos base, int sections, int arms, boolean damaged) {
    public static final int SECTIONS = 8, ARMS = 2, MIN = 7, MAX = 16;
    /** The lowest section may sit this far above or below the mount. */
    public static final int LEVEL = 6;

    public boolean complete() { return sections >= SECTIONS && arms >= ARMS && !damaged; }

    /** The owner's tallest section column 7 to 16 blocks from the mount (ties: most arms, then nearest), or null. */
    public static Tower find(SpaceData d, BlockPos mount, String owner) {
        Map<Long, TreeSet<Integer>> columns = new HashMap<>();
        for (SiteRec r : d.pieces()) {
            if (!r.piece().equals(Big.TOWER) || !r.owner().equals(owner)) continue;
            double dist = Math.hypot(r.pos().getX() - mount.getX(), r.pos().getZ() - mount.getZ());
            if (dist >= MIN && dist <= MAX) columns.computeIfAbsent(BlockPos.asLong(r.pos().getX(), 0, r.pos().getZ()), k -> new TreeSet<>()).add(r.pos().getY());
        }
        Tower best = null;
        for (var c : columns.entrySet()) {
            BlockPos at = BlockPos.of(c.getKey());
            Integer prev = null;
            int low = 0, n = 0;
            for (int y : c.getValue()) {
                if (prev == null || y != prev + 1) { low = y; n = 0; }
                n++;
                prev = y;
                if (Math.abs(low - mount.getY()) > LEVEL) continue;
                BlockPos base = new BlockPos(at.getX(), low, at.getZ());
                Tower t = new Tower(base, Math.min(n, SECTIONS), n >= SECTIONS ? arms(d, base.above(SECTIONS - 1), owner) : 0,
                        TowerDamage.damaged(d, base, owner));
                if (best == null || better(t, best, mount)) best = t;
            }
        }
        return best;
    }
    private static boolean better(Tower a, Tower b, BlockPos mount) {
        if (a.sections != b.sections) return a.sections > b.sections;
        if (a.arms != b.arms) return a.arms > b.arms;
        double da = a.base.distSqr(mount), db = b.base.distSqr(mount);
        return da != db ? da < db : a.base.asLong() < b.base.asLong();     // never depends on list order
    }
    private static int arms(SpaceData d, BlockPos top, String owner) {
        int n = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            SiteRec r = d.piece(top.relative(side));
            if (r != null && r.piece().equals(Big.ARM) && r.owner().equals(owner)) n++;
        }
        return n;
    }

    /** "" when the tower beside this mount can launch and catch, else one sentence. */
    public static String problem(SpaceData d, BlockPos mount, String owner) {
        Tower t = find(d, mount, owner);
        if (t == null) return "There is no launch tower: stack " + SECTIONS + " Launch Tower Sections in one column " + MIN + " to " + MAX
                + " blocks from the mount, starting about level with it.";
        if (t.sections < SECTIONS) return "The tower has " + t.sections + " of " + SECTIONS + " sections in one column without a gap: stack the rest on top.";
        if (t.arms < ARMS) return "The tower needs " + ARMS + " Catch Arms against the sides of its 8th section counted from the bottom (it has " + t.arms + ").";
        if (t.damaged) return "The catch arms were bent by a hard catch: repair the tower on the mount screen.";
        return "";
    }

    /** One sentence for the player who just put down a tower section or a catch arm: does it count, and if not why. */
    public static String placed(SpaceData d, BlockPos pos, String owner) {
        SiteRec here = d.piece(pos);
        if (here == null) return "";
        if (here.piece().equals(Big.ARM)) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos at = pos.relative(side);
                if (!section(d, at, owner) || height(d, at, owner) != SECTIONS) continue;
                return arms(d, at, owner) > ARMS ? "This arm does not count: a tower takes " + ARMS + " Catch Arms." : "Catch Arm " + arms(d, at, owner) + " of " + ARMS + " is on the tower.";
            }
            return "This arm does not count: put it against the side of the 8th tower section counted from the bottom.";
        }
        if (!here.piece().equals(Big.TOWER)) return "";
        BlockPos low = pos;
        while (section(d, low.below(), owner)) low = low.below();
        boolean near = false, level = false;
        for (SiteRec r : d.pieces()) {
            if (!r.piece().equals("launch_mount") || !r.owner().equals(owner)) continue;
            double dist = Math.hypot(pos.getX() - r.pos().getX(), pos.getZ() - r.pos().getZ());
            if (dist < MIN || dist > MAX) continue;
            near = true;
            level |= Math.abs(low.getY() - r.pos().getY()) <= LEVEL;
        }
        if (!near) return "This section does not count: a tower stands " + MIN + " to " + MAX + " blocks from your Launch Mount.";
        for (int y = 2; low == pos && y <= SECTIONS; y++)
            if (section(d, pos.below(y), owner)) return "There is a gap under this section, so it does not join the tower below it.";
        if (!level) return "This column does not count: its lowest section must be within " + LEVEL + " blocks of the mount's height.";
        int n = pos.getY() - low.getY() + 1;
        return n > SECTIONS ? "This section adds nothing: a tower counts " + SECTIONS + " sections." : "Tower section " + n + " of " + SECTIONS + ".";
    }
    private static boolean section(SpaceData d, BlockPos p, String owner) {
        SiteRec r = d.piece(p);
        return r != null && r.piece().equals(Big.TOWER) && r.owner().equals(owner);
    }
    /** Which section of its column this one is, counted from the bottom. */
    private static int height(SpaceData d, BlockPos p, String owner) {
        int n = 1;
        while (section(d, p.below(n), owner)) n++;
        return n;
    }

    /** What an Anvil stack needs around its mount (no landing pad: the tower catches). */
    static List<Assembly.Need> needs(SpaceData d, BlockPos mount, String owner) {
        Tower t = find(d, mount, owner);
        List<Assembly.Need> out = new ArrayList<>();
        out.add(new Assembly.Need(Big.TOWER, "Launch Tower Section", SECTIONS, t == null ? 0 : t.sections,
                "stacked in one column " + MIN + " to " + MAX + " blocks from the mount"));
        out.add(new Assembly.Need(Big.ARM, "Catch Arm", ARMS, t == null ? 0 : Math.min(ARMS, t.arms), "against the 8th tower section"));
        String near = "within " + SiteNumbers.RANGE + " blocks";
        out.add(new Assembly.Need("flight_console", "Flight Console", 2, Assembly.count(d, mount, owner, "flight_console", 0, SiteNumbers.RANGE), near));
        out.add(new Assembly.Need("tracking_dish", "Tracking Dish", 2, Assembly.count(d, mount, owner, "tracking_dish", 0, SiteNumbers.RANGE), near));
        out.add(new Assembly.Need("propellant_tank", "Propellant Tank", 4, Assembly.count(d, mount, owner, "propellant_tank", 0, SiteNumbers.RANGE), near));
        return out;
    }
}
