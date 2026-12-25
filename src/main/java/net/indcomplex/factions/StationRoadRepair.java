/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.law.Stations;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.indcomplex.routines.LampBlock;
import net.indcomplex.routines.Routines;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.Skin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/**
 * Worlds where an old road repair ran a map road over a police station (and left the road it moved away from as a trench): the station is drawn
 * again from the builder's own code, the old corridor is levelled with grass and the road is laid past the front of the lot. Only through SafeSwap.
 */
public final class StationRoadRepair {
    private StationRoadRepair() {}
    private static final int VERSION = 1, NORTH_REACH = 24, SOUTH_REACH = 70, SIDE = 20;

    public static int register(ServerLevel ow) {
        MapState state = MapState.get(ow);
        List<NationMap.Line> built = new ArrayList<>();
        for (NationMap.Line r : NationMap.get().roads) if (state.built.contains(r.id())) built.add(r);
        if (built.isEmpty()) return 0;
        int n = 0;
        for (Stations.Lot lot : Stations.lots(ow)) {
            Set<Long> old = new HashSet<>(), now = new HashSet<>();   // columns the road stood in before / runs in now
            for (NationMap.Line r : built) {
                List<int[]> poly = MapSites.polyFor(ow, r);
                if (poly == null || poly.size() < 2) continue;
                List<int[]> moved = Roads.planNoPolice(ow, poly);
                if (moved.stream().noneMatch(q -> inside(lot.box(), q[0], q[1], 0))) continue;
                columns(old, moved, lot); columns(old, Roads.rawTiles(poly), lot); columns(now, Roads.plan(ow, poly), lot);
            }
            if (old.isEmpty()) continue;
            int x0 = lot.box().minX(), x1 = lot.box().maxX(), z0 = lot.box().minZ(), z1 = lot.box().maxZ();
            for (Set<Long> set : List.of(old, now)) for (long c : set) {
                x0 = Math.min(x0, x(c)); x1 = Math.max(x1, x(c)); z0 = Math.min(z0, z(c)); z1 = Math.max(z1, z(c));
            }
            BoundingBox box = new BoundingBox(x0 - 1, lot.baseY() - 10, z0 - 1, x1 + 1, lot.baseY() + 16, z1 + 1);
            String key = "stationroad:" + lot.id();
            SafeSwap.add(ow, key, VERSION, box, new Repair(ow, lot, box, old, now));
            n++;
        }
        return n;
    }

    private static boolean inside(BoundingBox b, int x, int z, int m) { return x >= b.minX() - m && x <= b.maxX() + m && z >= b.minZ() - m && z <= b.maxZ() + m; }
    private static long col(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
    private static int x(long c) { return (int) (c >> 32); }
    private static int z(long c) { return (int) c; }
    /** The 3 wide columns of a corridor that lie around this lot. */
    private static void columns(Set<Long> out, List<int[]> tiles, Stations.Lot lot) {
        BoundingBox b = lot.box();
        for (int[] q : tiles) {
            if (q[0] < b.minX() - SIDE || q[0] > b.maxX() + SIDE || q[1] < b.minZ() - NORTH_REACH || q[1] > b.maxZ() + SOUTH_REACH) continue;
            for (int a = -1; a <= 1; a++) for (int c = -1; c <= 1; c++) out.add(col(q[0] + a, q[1] + c));
        }
    }

    private static final class Repair implements SafeSwap.Plan {
        private final ServerLevel lv;
        private final Stations.Lot lot;
        private final BoundingBox box;
        private final Set<Long> old, now;
        private Plot station;
        /** Lamp posts on the lot whose foot the road took: the post breaks at the next block update, so the foot goes back once the station stands. */
        private final Map<BlockPos, Direction> feet = new LinkedHashMap<>();

        Repair(ServerLevel lv, Stations.Lot lot, BoundingBox box, Set<Long> old, Set<Long> now) { this.lv = lv; this.lot = lot; this.box = box; this.old = old; this.now = now; }

        @Override public String would() { return "put the police station back and move the road past it"; }

        @Override public boolean ours(BlockPos p, Block b) {
            BlockState s = b.defaultBlockState();
            return Roads.roadish(s) || b == Blocks.DIRT || b == Blocks.GRASS_BLOCK || b == Blocks.COARSE_DIRT || b == Blocks.SPRUCE_FENCE || b == Blocks.LANTERN;
        }

        private void set(Canvas c, int x, int y, int z, BlockState s) { c.set(x - box.minX(), y - box.minY(), z - box.minZ(), s); }

        @Override public void draw(Canvas c) {
            BoundingBox l = lot.box();
            int base = lot.baseY();
            // the station, exactly as the builder draws it
            station = Stations.drawing(lv, lot);
            Set<BlockPos> drawn = new HashSet<>();
            for (Plot.Op o : station.ops) {
                BlockPos p = o.pos();
                set(c, p.getX(), p.getY(), p.getZ(), Skin.of(o.st(), "town", "", p.getY() - base));
                drawn.add(p);
            }
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            feet.clear();
            for (int x = l.minX(); x <= l.maxX(); x++) for (int z = l.minZ(); z <= l.maxZ(); z++) {
                BlockState pole = lv.getBlockState(m.set(x, base + 2, z));
                if (pole.is(Routines.LAMP.get()) && pole.getValue(LampBlock.PART) == LampBlock.Part.POLE && lv.getBlockState(m.set(x, base + 1, z)).isAir())
                    feet.put(new BlockPos(x, base + 1, z), pole.getValue(LampBlock.FACING));
            }
            for (int x = l.minX(); x <= l.maxX(); x++) for (int z = l.minZ(); z <= l.maxZ(); z++) {
                // whatever the road left standing above the floor
                for (int y = base + 1; y <= box.maxY(); y++) {
                    m.set(x, y, z);
                    if (!drawn.contains(m) && junk(lv.getBlockState(m))) set(c, x, y, z, Blocks.AIR.defaultBlockState());
                }
                // and the hole it dug under the floor
                for (int y = base - 1; y > box.minY(); y--) {
                    m.set(x, y, z);
                    BlockState s = lv.getBlockState(m);
                    if (!s.isAir() && !Builder.passable(s)) break;
                    set(c, x, y, z, Blocks.DIRT.defaultBlockState());
                }
            }
            // the road outside the lot: level ground where it went, the road itself where it goes now
            Set<Long> all = new HashSet<>(old); all.addAll(now);
            for (long k : all) {
                int x = x(k), z = z(k);
                if (inside(l, x, z, 0)) continue;
                int g = ground(x, z, all);
                if (g == Integer.MIN_VALUE || g <= box.minY() + 1) continue;
                boolean road = now.contains(k);
                boolean changed = false;
                for (int y = g + 1; y <= box.maxY(); y++) {
                    m.set(x, y, z);
                    if (junk(lv.getBlockState(m))) { set(c, x, y, z, Blocks.AIR.defaultBlockState()); changed = true; }
                }
                m.set(x, g, z);
                BlockState top = lv.getBlockState(m);
                boolean hole = top.isAir() || Builder.passable(top);
                BlockState surface = road ? Roads.surface(x, z) : Blocks.GRASS_BLOCK.defaultBlockState();
                if (road || hole || changed || Roads.roadish(top)) set(c, x, g, z, surface);
                fillBelow(c, x, g, z);
            }
            // the last holes of the trench that lie just beside the corridor: open air at ground level, up to 3 blocks out
            Set<Long> seen = new HashSet<>(all);
            List<Long> edge = new ArrayList<>(old);
            for (int step = 0; step < 3; step++) {
                List<Long> next = new ArrayList<>();
                for (long k : edge) for (int[] q : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = x(k) + q[0], z = z(k) + q[1];
                    if (!seen.add(col(x, z)) || inside(l, x, z, 0) || !inside(box, x, z, 0)) continue;
                    int g = ground(x, z, all);
                    if (g == Integer.MIN_VALUE || g <= box.minY() + 1 || !lv.getBlockState(m.set(x, g, z)).isAir() || !lv.getBlockState(m.set(x, g - 1, z)).isAir()) continue;
                    set(c, x, g, z, Blocks.GRASS_BLOCK.defaultBlockState());
                    fillBelow(c, x, g, z);
                    next.add(col(x, z));
                }
                edge = next;
            }
        }

        private void fillBelow(Canvas c, int x, int g, int z) {
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int y = g - 1; y > box.minY(); y--) {
                BlockState s = lv.getBlockState(m.set(x, y, z));
                if (s.isAir() || Builder.passable(s) || Roads.roadish(s) || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN)) set(c, x, y, z, Blocks.DIRT.defaultBlockState()); else break;
            }
        }

        /** Road material, its fill and its lamp posts. */
        private static boolean junk(BlockState s) {
            return Roads.roadish(s) || s.is(BlockTags.DIRT) || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN);
        }

        /** Height of the untouched ground beside a corridor column (the middle one of those found 3 to 8 blocks away on the four sides). */
        private int ground(int x, int z, Set<Long> corridor) {
            List<Integer> found = new ArrayList<>();
            for (int d = 3; d <= 8; d++) for (int[] q : new int[][]{{x - d, z}, {x + d, z}, {x, z - d}, {x, z + d}}) {
                if (corridor.contains(col(q[0], q[1])) || inside(lot.box(), q[0], q[1], 0)) continue;
                int g = Builder.ground(lv, q[0], q[1]);
                if (g != Integer.MIN_VALUE && Math.abs(g - lot.baseY()) <= 4) found.add(g);
            }
            if (found.isEmpty()) return Integer.MIN_VALUE;
            Collections.sort(found);
            return found.get(found.size() / 2);
        }

        @Override public void after(ServerLevel l) {
            if (station == null) return;
            for (Plot.Op o : station.ops) if (o.post() != null) o.post().accept(l);   // sign lettering
            for (var e : feet.entrySet()) if (l.getBlockState(e.getKey()).isAir())
                l.setBlock(e.getKey(), Routines.LAMP.get().defaultBlockState().setValue(LampBlock.FACING, e.getValue()), Block.UPDATE_ALL);   // grows the post again
            IndComplex.LOG.info("station road repair: police station {} redrawn, {} lamp feet put back", lot.id(), feet.size());
        }
    }
}
