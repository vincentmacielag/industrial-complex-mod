/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Plans;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class HallSpots {
    private HallSpots() {}
    /** two roof spots are never closer than this */
    static final int APART = 6;
    private static final int MAX_DOORS = 4;
    private static final Map<String, List<SpotTable.Local>> CACHE = new ConcurrentHashMap<>();

    static boolean is(String what) { return what.equals("command_center_hall") || what.equals("gatehouse"); }

    static List<SpotTable.Local> of(Catalogue.Piece p, int tier, int style) {
        String key = p.id() + "|" + tier + "|" + style;
        List<SpotTable.Local> have = CACHE.get(key);
        if (have == null) CACHE.put(key, have = List.copyOf(new Finder(blocks(p, tier, style), p.id().equals("gatehouse")).find()));
        return have;
    }

    /** The plan in its own frame; empty when there is none. */
    static Map<BlockPos, BlockState> blocks(Catalogue.Piece p, int tier, int style) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        Plans.Plan plan = Plans.piece(null, p, tier, style, 0, 0, 0, 0);   // with a floor height given the world is not read
        BlockPos o = plan == null ? null : Plans.world(p, tier, style, 0, 0, 0, 0, 0, 0, 0);
        if (o != null) plan.blocks.forEach((q, s) -> out.put(q.subtract(o), s));
        return out;
    }

    static boolean solid(BlockState s, BlockPos p) { return s != null && !s.getCollisionShape(EmptyBlockGetter.INSTANCE, p).isEmpty(); }
    static boolean sturdy(BlockState s, BlockPos p) { return s != null && s.isFaceSturdy(EmptyBlockGetter.INSTANCE, p, Direction.UP); }

    private static final class Finder {
        final Map<BlockPos, BlockState> b;
        final boolean gatehouse;
        final Map<Long, Integer> top = new HashMap<>();
        final List<SpotTable.Local> out = new ArrayList<>();
        int x0 = 999, z0 = 999, x1 = -999, z1 = -999;

        Finder(Map<BlockPos, BlockState> b, boolean gatehouse) {
            this.b = b; this.gatehouse = gatehouse;
            b.forEach((p, s) -> {
                if (s.isAir()) return;
                x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX()); z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
                if (HallSpots.solid(s, p)) top.merge(col(p.getX(), p.getZ()), p.getY(), Math::max);
            });
        }
        static long col(int x, int z) { return BlockPos.asLong(x, 0, z); }
        boolean solid(BlockPos p) { return HallSpots.solid(b.get(p), p); }
        boolean room(BlockPos p) { return !solid(p) && !solid(p.above()); }
        boolean inside(BlockPos p) { return p.getX() >= x0 && p.getX() <= x1 && p.getZ() >= z0 && p.getZ() <= z1; }

        List<SpotTable.Local> find() {
            if (b.isEmpty()) return out;
            doors();
            roof();
            return out;
        }

        // ---------------------------------------------------------------- doors
        /** One doorway: its cells side by side and the way out. */
        private record Way(List<BlockPos> cells, Direction out) {}

        private void doors() {
            Set<BlockPos> doors = new HashSet<>();
            b.forEach((p, s) -> { if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && p.getY() <= 2) doors.add(p); });
            List<Way> ways = new ArrayList<>();
            Set<BlockPos> used = new HashSet<>();
            List<BlockPos> sorted = new ArrayList<>(doors);
            sorted.sort(Comparator.<BlockPos>comparingInt(p -> -p.getZ()).thenComparingInt(BlockPos::getX));
            for (BlockPos d : sorted) {
                if (used.contains(d)) continue;
                Direction f = b.get(d).getValue(DoorBlock.FACING), way = open(d, f) ? f : open(d, f.getOpposite()) ? f.getOpposite() : null;
                if (way == null) continue;
                List<BlockPos> cells = new ArrayList<>(List.of(d));
                used.add(d);
                Direction side = way.getClockWise();
                for (BlockPos q = d.relative(side); doors.contains(q); q = q.relative(side)) { cells.add(q); used.add(q); }
                for (BlockPos q = d.relative(side.getOpposite()); doors.contains(q); q = q.relative(side.getOpposite())) { cells.add(0, q); used.add(q); }
                ways.add(new Way(cells, way));
            }
            int n = 0;
            for (Way w : ways) {
                if (n >= (gatehouse ? 1 : MAX_DOORS)) break;
                SpotTable.Local l = beside(w, n + 1, null);
                if (l == null) continue;
                out.add(l); n++;
                SpotTable.Local gun = n == 1 && !gatehouse ? beside(w, 0, l.at()) : null;   // the main door also takes a sentry, on its other side
                if (gun != null) out.add(gun);
            }
            // the country gatehouses are open arches: the guard stands in front
            if (gatehouse && n == 0) out.add(new SpotTable.Local("door1", "Gatehouse front", SpotKind.GUARD, new BlockPos((x0 + x1) / 2, 1, z1 + 2), Direction.SOUTH, false, true));
            if (gatehouse) indoors(ways.isEmpty() ? null : ways.get(0));
        }
        /** Open air from the door to the edge of the footprint. */
        private boolean open(BlockPos door, Direction way) {
            for (BlockPos q = door.relative(way); inside(q); q = q.relative(way)) if (!room(q)) return false;
            return true;
        }
        private SpotTable.Local beside(Way w, int n, BlockPos guard) {
            Direction side = w.out.getClockWise();
            BlockPos a = w.cells.get(0), z = w.cells.get(w.cells.size() - 1);
            double mx = (x0 + x1) / 2.0, mz = (z0 + z1) / 2.0;
            boolean far = Math.hypot(z.getX() - mx, z.getZ() - mz) >= Math.hypot(a.getX() - mx, a.getZ() - mz);
            for (int step : new int[]{1, 2}) for (int off : new int[]{2, 3, 1}) for (boolean end : new boolean[]{far, !far}) {
                BlockPos q = (end ? z.relative(side, step) : a.relative(side, -step)).relative(w.out, off);
                if (!room(q) || guard != null && q.distSqr(guard) < 9) continue;
                BlockState floor = b.get(q.below());
                boolean land = !inside(q) || floor == null;   // the ground there is the player's land
                if (!land && !sturdy(floor, q.below())) continue;
                String name = gatehouse ? "Gatehouse door" : w.out == Direction.SOUTH ? "Front door" : w.out == Direction.NORTH ? "Back door" : "Side door";
                if (guard != null) return new SpotTable.Local("doorgun", name + ", sentry", SpotKind.SENTRY, q, w.out, false, land);
                return new SpotTable.Local("door" + n, name + (gatehouse ? "" : " " + n), SpotKind.GUARD, q, w.out, false, land);
            }
            return null;
        }
        /** The roofed cell with room to stand nearest to just inside the door (without a door: to the middle). */
        private void indoors(Way w) {
            BlockPos want = w == null ? new BlockPos((x0 + x1) / 2, 1, (z0 + z1) / 2) : w.cells.get(0).relative(w.out, -2);
            BlockPos best = null;
            for (int y = 1; y <= 2; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                BlockPos q = new BlockPos(x, y, z);
                if (!room(q) || !sturdy(b.get(q.below()), q.below()) || top.getOrDefault(col(x, z), 0) < y + 2) continue;
                if (b.get(q) != null && b.get(q).getBlock() instanceof DoorBlock) continue;
                if (best == null || q.distSqr(want) < best.distSqr(want)) best = q;
            }
            if (best != null) out.add(new SpotTable.Local("inside", "Inside the gatehouse", SpotKind.GUARD, best, w == null ? Direction.SOUTH : w.out, false, false));
        }

        // ---------------------------------------------------------------- roof
        private void roof() {
            List<BlockPos> tops = new ArrayList<>();
            top.forEach((k, y) -> {
                BlockPos p = new BlockPos(BlockPos.getX(k), y, BlockPos.getZ(k));
                if (y >= 4 && sturdy(b.get(p), p)) tops.add(p.above());
            });
            if (tops.isEmpty()) return;
            tops.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
            int ax = tops.stream().mapToInt(BlockPos::getX).min().getAsInt(), bx = tops.stream().mapToInt(BlockPos::getX).max().getAsInt();
            int az = tops.stream().mapToInt(BlockPos::getZ).min().getAsInt(), bz = tops.stream().mapToInt(BlockPos::getZ).max().getAsInt();
            List<BlockPos> taken = new ArrayList<>();
            int[][] corners = {{ax, bz}, {bx, bz}, {ax, az}, {bx, az}};
            String[] names = {"front left", "front right", "back left", "back right"};
            for (int i = 0; i < (gatehouse ? 1 : 4); i++)
                spot(tops, taken, corners[i][0], corners[i][1], "roof" + (i + 1), "Roof, " + names[i], SpotKind.SENTRY, i < 2 ? Direction.SOUTH : Direction.NORTH);
            if (gatehouse) return;
            List<BlockPos> flat = new ArrayList<>(tops);
            Set<BlockPos> set = new HashSet<>(tops);
            flat.removeIf(q -> Direction.Plane.HORIZONTAL.stream().anyMatch(d -> !set.contains(q.relative(d))));
            if (flat.isEmpty()) flat = tops;
            spot(flat, taken, (ax + bx) / 2, bz, "watch1", "Roof, front edge", SpotKind.GUARD, Direction.SOUTH);
            spot(flat, taken, (ax + bx) / 2, az, "watch2", "Roof, back edge", SpotKind.GUARD, Direction.NORTH);
        }
        private void spot(List<BlockPos> from, List<BlockPos> taken, int x, int z, String id, String label, SpotKind kind, Direction face) {
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (BlockPos q : from) {
                double d = Math.hypot(q.getX() - x, q.getZ() - z);
                if (d >= bd || taken.stream().anyMatch(o -> Math.hypot(o.getX() - q.getX(), o.getZ() - q.getZ()) < APART)) continue;
                bd = d; best = q;
            }
            if (best == null) return;
            taken.add(best);
            out.add(new SpotTable.Local(id, label, kind, best, face, true, false));
        }
    }
}
