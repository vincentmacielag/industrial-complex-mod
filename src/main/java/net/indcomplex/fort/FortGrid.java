/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

import java.util.*;

public final class FortGrid {
    private FortGrid() {}

    public static final int CELL = 8, MID = 4;
    /** Footing under a wall, water depth a wall can stand in, ground above the floor, floor step to the next spot. */
    public static final int MAX_FOOTING = 5, MAX_WATER = 5, MAX_BURIED = 3, MAX_STEP = 6;
    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};

    public static int right(int d) { return (d + 1) & 3; }
    public static int left(int d) { return (d + 3) & 3; }
    public static int back(int d) { return (d + 2) & 3; }

    public record Cell(int x, int z) {
        public static Cell of(int blockX, int blockZ) { return new Cell(blockX >> 3, blockZ >> 3); }
        public Cell step(int d) { return new Cell(x + DX[d], z + DZ[d]); }
        public int x0() { return x << 3; }
        public int z0() { return z << 3; }
    }

    /** The cells that lie wholly inside the block rectangle (all deeds and parcels are whole chunks, so they fit exactly). */
    public static Set<Cell> cells(int x0, int z0, int x1, int z1) {
        Set<Cell> out = new LinkedHashSet<>();
        for (int z = (z0 + CELL - 1) >> 3; z * CELL + CELL - 1 <= z1; z++)
            for (int x = (x0 + CELL - 1) >> 3; x * CELL + CELL - 1 <= x1; x++) out.add(new Cell(x, z));
        return out;
    }

    public enum Shape { STRAIGHT, CORNER_OUT, CORNER_IN }

    /** One ring spot. number counts from 1 over all rings; from/to = the side that faces the previous/next spot. */
    public record Spot(int number, int ring, Cell cell, int from, int to) {
        public Shape shape() {
            int travel = back(from);
            return to == travel ? Shape.STRAIGHT : to == right(travel) ? Shape.CORNER_OUT : Shape.CORNER_IN;
        }
        /** The side of a straight spot that faces out. On a corner: the outward side of the leaving arm. */
        public int outward() { return left(to); }
        /** The cell behind the wall: straight = the next cell inward, corner = the diagonal one inward. */
        public Cell behind() {
            return shape() == Shape.STRAIGHT ? cell.step(right(to)) : cell.step(right(back(from))).step(right(to));
        }
        /** Centre line in walking order, {x, z}: edge to middle to edge. Neighbouring spots meet block to block. */
        public List<int[]> centreline() {
            List<int[]> out = new ArrayList<>(10);
            List<int[]> in = arm(cell, from);
            for (int i = in.size() - 1; i >= 0; i--) out.add(in.get(i));
            List<int[]> ex = arm(cell, to);
            out.addAll(ex.subList(1, ex.size()));
            return out;
        }
    }

    /** From the middle of the cell (included) to its edge on side d. */
    private static List<int[]> arm(Cell c, int d) {
        List<int[]> out = new ArrayList<>(5);
        int x = c.x0() + MID, z = c.z0() + MID;
        while (x >= c.x0() && x < c.x0() + CELL && z >= c.z0() && z < c.z0() + CELL) { out.add(new int[]{x, z}); x += DX[d]; z += DZ[d]; }
        return out;
    }

    /**
     * The rings of the owned cells, each in walking order (clockwise round the outside), starting at its north-west spot.
     * depth 0 = the outer ring, 1 = one cell in, and so on. One ring per separate piece of land and one per hole.
     */
    public static List<List<Spot>> rings(Set<Cell> owned, int depth) {
        Set<Cell> land = depth <= 0 ? owned : inset(owned, depth);
        Map<Cell, Integer> done = new HashMap<>();   // bit d = the boundary edge of this cell walked in direction d
        List<List<Cell>> loops = new ArrayList<>();
        List<Cell> order = new ArrayList<>(land);
        order.sort(Comparator.<Cell>comparingInt(Cell::z).thenComparingInt(Cell::x));
        for (Cell first : order) for (int dir = 0; dir < 4; dir++) {
            // an edge walked in direction dir has the outside on its left
            if (land.contains(first.step(left(dir))) || (done.getOrDefault(first, 0) & 1 << dir) != 0) continue;
            List<Cell> loop = new ArrayList<>();
            Cell c = first;
            int d = dir;
            do {
                done.merge(c, 1 << d, (a, b) -> a | b);
                if (loop.isEmpty() || !loop.get(loop.size() - 1).equals(c)) loop.add(c);
                Cell ahead = c.step(d);
                if (!land.contains(ahead)) d = right(d);                     // outer corner, same cell
                else if (!land.contains(ahead.step(left(d)))) c = ahead;     // straight on
                else {                                                        // inner corner: through the cell between
                    loop.add(ahead);
                    c = ahead.step(left(d));
                    d = left(d);
                }
            } while (!(c.equals(first) && d == dir));
            if (loop.size() > 1 && loop.get(0).equals(loop.get(loop.size() - 1))) loop.remove(loop.size() - 1);
            if (loop.size() >= 4) loops.add(loop);
        }
        for (List<Cell> loop : loops) {
            int best = 0;
            for (int i = 1; i < loop.size(); i++) {
                Cell a = loop.get(i), b = loop.get(best);
                if (a.z < b.z || a.z == b.z && a.x < b.x) best = i;
            }
            Collections.rotate(loop, -best);
        }
        loops.sort(Comparator.<List<Cell>>comparingInt(l -> l.get(0).z).thenComparingInt(l -> l.get(0).x));
        List<List<Spot>> out = new ArrayList<>();
        int number = 1;
        for (int r = 0; r < loops.size(); r++) {
            List<Cell> l = loops.get(r);
            List<Spot> spots = new ArrayList<>(l.size());
            for (int i = 0; i < l.size(); i++) {
                Cell c = l.get(i);
                spots.add(new Spot(number++, r, c, side(c, l.get((i + l.size() - 1) % l.size())), side(c, l.get((i + 1) % l.size()))));
            }
            out.add(spots);
        }
        return out;
    }

    private static int side(Cell from, Cell to) {
        for (int d = 0; d < 4; d++) if (from.step(d).equals(to)) return d;
        throw new IllegalStateException("ring cells are not neighbours: " + from + " " + to);
    }

    /** The land `depth` cells in from every edge; parts thinner than two cells are dropped (a ring needs two). */
    private static Set<Cell> inset(Set<Cell> owned, int depth) {
        Set<Cell> in = new HashSet<>();
        next:
        for (Cell c : owned) {
            for (int dz = -depth; dz <= depth; dz++) for (int dx = -depth; dx <= depth; dx++)
                if (!owned.contains(new Cell(c.x + dx, c.z + dz))) continue next;
            in.add(c);
        }
        Set<Cell> out = new HashSet<>();
        for (Cell c : in) {
            Cell e = c.step(1), s = c.step(2), se = e.step(2);
            if (in.contains(e) && in.contains(s) && in.contains(se)) { out.add(c); out.add(e); out.add(s); out.add(se); }
        }
        return out;
    }

    // ------------------------------------------------------------------ what a spot can hold
    /** Saved by name. Add new ones at the END only. */
    public enum Choice { NONE, WALL, VEHICLE_GATE, CHECKPOINT, CORNER_TOWER, WATCHTOWER, GUN, FLOODLIGHT, CAMERA, BUNKER, COMMAND_POST, AMMO_DUMP, BARRACKS }

    /**
     * What the checks need to know about one block column. The server side fills this from the world.
     * The campus's own recorded thin fence and this owner's recorded fort blocks are NOT "placed" and not a "building".
     */
    public interface Terrain {
        /** Top natural ground block; under water this is the bed. */
        int bed(int x, int z);
        /** Depth of water above the bed, 0 = dry. */
        default int water(int x, int z) { return 0; }
        /** Name of the building record that covers the column, or null. */
        default String building(int x, int z) { return null; }
        /** {x, y, z} of a block placed by hand (or a container, machine, anything the crew may not clear), or null. */
        default int[] placed(int x, int z) { return null; }
        /** A gun, sentry or block with contents of this fort stands on the column. */
        default boolean armed(int x, int z) { return false; }
        /** A crew is working on the column. */
        default boolean busy(int x, int z) { return false; }
        default int surface(int x, int z) { return bed(x, z) + water(x, z); }
    }

    /** The one floor height of a spot: the middle value of the ground (or water top) under its arms. */
    public static int floor(Spot s, Terrain t) {
        List<int[]> line = s.centreline();
        int[] h = new int[line.size()];
        for (int i = 0; i < h.length; i++) h[i] = t.surface(line.get(i)[0], line.get(i)[1]);
        Arrays.sort(h);
        return h[h.length / 2];
    }

    private static final String STEEP = "Too steep here, builders do not level ground.";

    /** Anything in the way of the crew at one column, or null. */
    private static String inTheWay(Terrain t, int x, int z) {
        if (t.busy(x, z)) return "A crew is already working here.";
        if (t.armed(x, z)) return "Take your gun down before changing this spot.";
        String b = t.building(x, z);
        if (b != null) return "Your " + b + " is standing here.";
        int[] p = t.placed(x, z);
        if (p != null) return "Blocks placed by hand are here (at " + p[0] + ", " + p[1] + ", " + p[2] + "); clear them first.";
        return null;
    }

    /** A plain wall on this spot: one sentence why not, or null when it can be built. */
    private static String wall(Spot s, Set<Cell> owned, Terrain t, int floor) {
        if (!owned.contains(s.cell())) return "This is not your land.";
        for (int[] q : s.centreline()) {
            String no = inTheWay(t, q[0], q[1]);
            if (no != null) return no;
            if (t.water(q[0], q[1]) > MAX_WATER) return "Water here is too deep to stand a wall in.";
            if (floor - t.surface(q[0], q[1]) > MAX_FOOTING || t.surface(q[0], q[1]) - floor > MAX_BURIED) return STEEP;
        }
        return null;
    }

    private static String gate(Spot s, Terrain t, int floor) {
        if (s.shape() != Shape.STRAIGHT) return "This spot is on a corner, gates go on straight stretches.";
        for (int[] q : s.centreline()) if (t.water(q[0], q[1]) > 0) return "Water stands in the gate, a vehicle cannot pass.";
        int out = s.outward();
        for (int[] q : s.centreline()) {
            int along = (out & 1) == 0 ? q[0] - s.cell().x0() : q[1] - s.cell().z0();
            if (along < 1 || along > 6) continue;                            // the opening is 6 wide
            for (int k = 0; k <= 8; k++) for (int d : new int[]{out, back(out)}) {
                int x = q[0] + DX[d] * k, z = q[1] + DZ[d] * k;
                boolean outside = d == out;
                if (t.water(x, z) > 0) return outside ? "No way out: the other side is water." : "No way in: the ground behind the gate is water.";
                int rise = t.surface(x, z) - floor;
                if (Math.abs(rise) > 1) return "The ground " + (outside ? "outside " : "inside ") + (rise > 0 ? "rises " : "drops ")
                        + Math.abs(rise) + " blocks, a vehicle cannot pass.";
            }
        }
        return null;
    }

    /**
     * One ring spot with a choice on it: one sentence why not, or null. prevFloor/nextFloor are the floors of the two
     * neighbours, ringCells every cell of the rings in this order.
     */
    public static String check(Spot s, Choice choice, Set<Cell> owned, Set<Cell> ringCells, Terrain t, int prevFloor, int nextFloor) {
        if (choice == Choice.NONE) return null;
        if (choice == Choice.BUNKER || choice == Choice.COMMAND_POST || choice == Choice.AMMO_DUMP || choice == Choice.BARRACKS) return "This piece goes inside the wall, not on it.";
        int floor = floor(s, t);
        String no = wall(s, owned, t, floor);
        if (no != null) return no;
        if (Math.abs(floor - prevFloor) > MAX_STEP || Math.abs(floor - nextFloor) > MAX_STEP) return STEEP;
        if (choice == Choice.VEHICLE_GATE || choice == Choice.CHECKPOINT) {
            no = gate(s, t, floor);
            if (no != null) return no;
        }
        if (choice == Choice.CORNER_TOWER && s.shape() == Shape.STRAIGHT) return "Corner towers go on corners.";
        if (choice == Choice.CHECKPOINT || choice == Choice.CORNER_TOWER || choice == Choice.WATCHTOWER || choice == Choice.GUN) {
            no = checkInside(s.behind(), 1, 1, owned, ringCells, t);
            if (no != null) return "The cell behind is not free: " + Character.toLowerCase(no.charAt(0)) + no.substring(1);
        }
        return null;
    }

    /** Size in cells {east, south} of a piece that stands inside the wall. */
    public static int[] size(Choice c) {
        return c == Choice.BUNKER ? new int[]{2, 1} : c == Choice.COMMAND_POST || c == Choice.AMMO_DUMP || c == Choice.BARRACKS ? new int[]{2, 2} : new int[]{1, 1};
    }

    /** An inside piece of w x d cells with its north-west cell at `at`: one sentence why not, or null. */
    public static String checkInside(Cell at, int w, int d, Set<Cell> owned, Set<Cell> ringCells, Terrain t) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int j = 0; j < d; j++) for (int i = 0; i < w; i++) {
            Cell c = new Cell(at.x + i, at.z + j);
            if (!owned.contains(c)) return "This is not your land.";
            if (ringCells.contains(c)) return "The wall stands here.";
            for (int z = c.z0(); z < c.z0() + CELL; z++) for (int x = c.x0(); x < c.x0() + CELL; x++) {
                String no = inTheWay(t, x, z);
                if (no != null) return no;
                if (t.water(x, z) > 0) return "This spot is under water.";
                lo = Math.min(lo, t.bed(x, z));
                hi = Math.max(hi, t.bed(x, z));
            }
        }
        return hi - lo > 1 ? STEEP : null;
    }

    public static String openText(Collection<Integer> open) {
        if (open.isEmpty()) return "";
        List<Integer> n = new ArrayList<>(new TreeSet<>(open));
        StringBuilder b = new StringBuilder(n.size() == 1 ? "Ring open at spot " : "Ring open at spots ");
        for (int i = 0; i < n.size(); i++) {
            int j = i;
            while (j + 1 < n.size() && n.get(j + 1) == n.get(j) + 1) j++;
            if (i > 0) b.append(", ");
            b.append(n.get(i));
            if (j > i) b.append('-').append(n.get(j));
            i = j;
        }
        return b.append('.').toString();
    }
}
