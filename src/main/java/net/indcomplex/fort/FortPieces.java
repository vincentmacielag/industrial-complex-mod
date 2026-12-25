/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

import net.indcomplex.construct.FortBlocks;
import net.indcomplex.construct.Plans;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;

import java.util.*;

public final class FortPieces {
    private FortPieces() {}

    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
    public static final String AIR = "minecraft:air";

    /** One ring spot; choice NONE = nothing stands there. floor = the y of the ground block the piece stands on. */
    public record RingSpot(FortGrid.Spot spot, FortGrid.Choice choice, String wall, int tier, int floor) {}
    /** A piece inside the wall; cell = its north-west cell, face = the way its front points (0 north .. 3 west). */
    public record Inside(FortGrid.Cell cell, FortGrid.Choice choice, int tier, int floor, int face) {}
    /** The ground block height of a column (the bed under water). */
    public interface Ground { int bed(int x, int z); }

    public static final class Built {
        public final LinkedHashMap<BlockPos, String> blocks = new LinkedHashMap<>();
        /** the closed leaves of a gate (also in blocks) */
        public final List<BlockPos> gate = new ArrayList<>();
        /** gun, guard, command_post, barracks, ammo_dump */
        public final Map<String, List<BlockPos>> marks = new LinkedHashMap<>();
        void mark(String k, BlockPos p) { marks.computeIfAbsent(k, x -> new ArrayList<>()).add(p); }
    }

    /** ring specs first (ring by ring, every spot of a ring in walking order), then the inside pieces; one Built each, same order. */
    public static List<Built> plan(List<List<RingSpot>> rings, List<Inside> inside, Ground ground) {
        Canvas c = new Canvas();
        List<Built> out = new ArrayList<>();
        for (List<RingSpot> ring : rings) {
            int first = out.size();
            for (RingSpot ignored : ring) out.add(new Built());
            walls(c, out, ring, first, ground);
        }
        // pieces go over the walls
        int k = 0;
        for (List<RingSpot> ring : rings) {
            int i = 0;
            for (RingSpot r : ring) {
                if (r.choice != FortGrid.Choice.NONE) onWall(c, k, out.get(k), r, i, ground);
                i += r.spot.centreline().size();
                k++;
            }
        }
        for (Inside in : inside) {
            Built b = new Built();
            out.add(b);
            inside(c, k, b, in);
            k++;
        }
        footings(c, ground);
        connect(c);
        for (var e : c.cells.entrySet()) {
            P p = e.getValue();
            out.get(p.owner).blocks.put(e.getKey(), p.raw != null ? p.raw : BlockStateParser.serialize(p.state));
        }
        for (Built b : out) b.gate.removeIf(p -> !b.blocks.containsKey(p) || b.blocks.get(p).equals(AIR));
        return out;
    }

    // ------------------------------------------------------------------ canvas
    private static final class P {
        BlockState state; String raw; int owner, floor; String foot;
        boolean air() { return raw == null && state.isAir(); }
    }
    private static final class Canvas {
        final LinkedHashMap<BlockPos, P> cells = new LinkedHashMap<>();
        P put(BlockPos at, BlockState s, int owner, int floor, String foot) {
            P p = new P();
            p.state = s; p.owner = owner; p.floor = floor; p.foot = foot;
            cells.put(at, p);
            return p;
        }
        void raw(BlockPos at, String raw, int owner, int floor) { put(at, Blocks.AIR.defaultBlockState(), owner, floor, null).raw = raw; }
        boolean solidAt(BlockPos at) { P p = cells.get(at); return p != null && !p.air(); }
    }

    private static BlockState block(Block b) { return FortBlocks.map(b.defaultBlockState()); }
    private static BlockState air() { return Blocks.AIR.defaultBlockState(); }
    /** Turns a template so that its front (south) points to direction d. */
    private static Rotation turn(int d) {
        return d == 2 ? Rotation.NONE : d == 3 ? Rotation.CLOCKWISE_90 : d == 0 ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90;
    }
    private static String dirName(int d) { return d == 0 ? "north" : d == 1 ? "east" : d == 2 ? "south" : "west"; }
    private static String footing(String wall) { return wall.equals("hesco") ? "sandstone" : wall.equals("twall") ? "andesite" : "cobble"; }

    private static Plans.FortTemplate template(String id, int tier) {
        Plans.FortTemplate t = Plans.fortTemplate(id, tier);
        if (t == null) throw new IllegalStateException("fort template missing: " + id + " tier " + (tier + 1));
        return t;
    }

    // ------------------------------------------------------------------ walls and gates
    /** How far a wall template reaches from its centre line, toward the yard. */
    static int inner(String wall, int tier) { return template(wall + "_segment", tier).d() / 2; }
    private static int outer(String wall, int tier) { Plans.FortTemplate t = template(wall + "_segment", tier); return t.d() - 1 - t.d() / 2; }
    /** Height of the solid wall above its floor block. */
    private static int height(String wall, int tier) { return wall.equals("hesco") ? (tier == 2 ? 5 : tier == 1 ? 4 : 3) : 3 + tier; }

    private static void walls(Canvas c, List<Built> out, List<RingSpot> ring, int first, Ground ground) {
        int i = 0;
        for (int s = 0; s < ring.size(); s++) {
            RingSpot r = ring.get(s);
            List<int[]> line = r.spot.centreline();
            int owner = first + s, start = i;
            i += line.size();
            if (r.choice == FortGrid.Choice.NONE) continue;
            Plans.FortTemplate seg = template(r.wall + "_segment", r.tier);
            boolean gate = r.choice == FortGrid.Choice.VEHICLE_GATE || r.choice == FortGrid.Choice.CHECKPOINT;
            if (gate && r.spot.shape() == FortGrid.Shape.STRAIGHT) {
                Plans.FortTemplate g = gateTemplate(r.wall, r.tier);
                Set<BlockPos> leaves = new HashSet<>(g.gate());
                for (int k = 0; k < line.size(); k++)
                    column(c, out.get(owner), g, leaves, Math.min(k, g.w() - 1), line.get(k)[0], line.get(k)[1], r.spot.outward(), r.floor, owner, footing(r.wall));
                continue;
            }
            if (r.spot.shape() == FortGrid.Shape.STRAIGHT) {
                for (int k = 0; k < line.size(); k++)
                    column(c, out.get(owner), seg, Set.of(), Math.floorMod(start + k, seg.w()), line.get(k)[0], line.get(k)[1], r.spot.outward(), r.floor, owner, footing(r.wall));
                continue;
            }
            // a corner: a mitred square round the middle of the cell, plain arms outside it
            int mx = r.spot.cell().x0() + FortGrid.MID, mz = r.spot.cell().z0() + FortGrid.MID, mid = 0;
            for (int k = 0; k < line.size(); k++) if (line.get(k)[0] == mx && line.get(k)[1] == mz) mid = k;
            int half = seg.d() / 2, far = Math.max(half, seg.d() - 1 - half);
            int in = FortGrid.back(r.spot.from()), to = r.spot.to(), n1 = FortGrid.left(in), n2 = FortGrid.left(to);
            for (int k = 0; k < line.size(); k++) {
                if (Math.abs(k - mid) <= far) continue;
                column(c, out.get(owner), seg, Set.of(), Math.floorMod(start + k, seg.w()), line.get(k)[0], line.get(k)[1], k < mid ? n1 : n2, r.floor, owner, footing(r.wall));
            }
            boolean convex = r.spot.shape() == FortGrid.Shape.CORNER_OUT;
            for (int dz = -far; dz <= far; dz++) for (int dx = -far; dx <= far; dx++) {
                int a = dx * DX[n1] + dz * DZ[n1], b = dx * DX[n2] + dz * DZ[n2];
                boolean one = convex ? a >= b : a <= b;
                int off = one ? a : b, tz = off + half;
                if (tz < 0 || tz >= seg.d()) continue;
                int along = start + mid + (one ? dx * DX[in] + dz * DZ[in] : dx * DX[to] + dz * DZ[to]);
                int o = one ? n1 : n2;
                cell(c, seg, Math.floorMod(along, seg.w()), tz, mx + dx - DX[o] * off, mz + dz - DZ[o] * off, o, r.floor, owner, footing(r.wall));
            }
        }
        // where two neighbours stand at different heights, the lower side gets a pier up to the higher top
        int n = ring.size();
        for (int s = 0; s < n; s++) {
            RingSpot a = ring.get(s), b = ring.get((s + 1) % n);
            if (a.choice == FortGrid.Choice.NONE || b.choice == FortGrid.Choice.NONE || a.floor == b.floor) continue;
            boolean aLow = a.floor < b.floor;
            RingSpot low = aLow ? a : b, high = aLow ? b : a;
            List<int[]> line = low.spot.centreline();
            int[] q = line.get(aLow ? line.size() - 1 : 0);
            int out2 = aLow ? FortGrid.left(low.spot.to()) : FortGrid.left(FortGrid.back(low.spot.from()));
            Plans.FortTemplate seg = template(low.wall + "_segment", low.tier);
            int half = seg.d() / 2, owner = first + (aLow ? s : (s + 1) % n);
            for (int tz = 0; tz < seg.d(); tz++) {
                int top = 0;
                for (int y = 1; y <= 8; y++) {
                    BlockState st = seg.blocks().get(new BlockPos(0, y, tz));
                    if (st != null && !st.isAir() && !(st.getBlock() instanceof ChainBlock)) top = y;
                }
                BlockState body = seg.blocks().get(new BlockPos(0, Math.min(2, top), tz));
                if (top < 2 || body == null || body.isAir()) continue;
                int off = tz - half, x = q[0] + DX[out2] * off, z = q[1] + DZ[out2] * off;
                for (int y = low.floor + top + 1; y <= high.floor + top; y++)
                    c.put(new BlockPos(x, y, z), body.rotate(turn(out2)), owner, low.floor, footing(low.wall));
            }
        }
    }

    private static void column(Canvas c, Built b, Plans.FortTemplate t, Set<BlockPos> leaves, int tx, int px, int pz, int out, int floor, int owner, String foot) {
        int half = t.d() / 2;
        for (int tz = 0; tz < t.d(); tz++) {
            cell(c, t, tx, tz, px, pz, out, floor, owner, foot);
            int off = tz - half;
            for (int y = 1; y <= 8; y++) if (leaves.contains(new BlockPos(tx, y, tz))) b.gate.add(new BlockPos(px + DX[out] * off, floor + y, pz + DZ[out] * off));
        }
    }

    /** One block stack of a template: (px, pz) is the point on the centre line it is measured from. */
    private static void cell(Canvas c, Plans.FortTemplate t, int tx, int tz, int px, int pz, int out, int floor, int owner, String foot) {
        int off = tz - t.d() / 2, x = px + DX[out] * off, z = pz + DZ[out] * off;
        int top = 0;
        for (int y = 0; y <= 12; y++) if (t.blocks().containsKey(new BlockPos(tx, y, tz)) && !t.blocks().get(new BlockPos(tx, y, tz)).isAir()) top = y;
        for (int y = -4; y <= 12; y++) {
            BlockState s = t.blocks().get(new BlockPos(tx, y, tz));
            if (s == null && (y < 1 || y > Math.max(top, 4))) continue;
            c.put(new BlockPos(x, floor + y, z), s == null ? air() : s.rotate(turn(out)), owner, floor, foot);
        }
    }

    /** The builders' gate with 4 blocks of clear height: a lintel in the way is moved up one, the leaves are 4 high. */
    static Plans.FortTemplate gateTemplate(String wall, int tier) {
        Plans.FortTemplate g = template(wall + "_gate", tier);
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>(g.blocks());
        List<BlockPos> leaves = new ArrayList<>(g.gate());
        boolean lintel = blocks.entrySet().stream().anyMatch(e -> e.getKey().getY() == 4 && e.getKey().getX() >= 1
                && e.getKey().getX() < g.w() - 1 && !e.getValue().isAir() && !leaves.contains(e.getKey()));
        if (lintel) {
            Map<BlockPos, BlockState> up = new LinkedHashMap<>();
            blocks.forEach((q, s) -> {
                if (q.getY() < 4) { up.put(q, s); if (q.getY() == 3) up.putIfAbsent(q.above(), q.getX() == 0 || q.getX() == g.w() - 1 ? s : air()); }
                else up.put(q.above(), s);
            });
            blocks = up;
        }
        for (int x = 1; x < g.w() - 1; x++) for (int z = 0; z < g.d(); z++) {
            BlockPos three = new BlockPos(x, 3, z), four = new BlockPos(x, 4, z);
            if (leaves.contains(three)) { if (!leaves.contains(four)) leaves.add(four); blocks.put(four, blocks.get(three)); }
            else if (!leaves.contains(four)) blocks.put(four, air());
        }
        return new Plans.FortTemplate(blocks, leaves, g.marks(), g.w(), g.d());
    }

    // ------------------------------------------------------------------ pieces
    /** A whole template centred on (cx, cz) with its front toward `face`. solid = its empty cells also replace what is there. */
    private static void stamp(Canvas c, Built b, Plans.FortTemplate t, int cx, int floor, int cz, int face, int owner, boolean solid, String foot) {
        Rotation r = turn(face);
        for (var e : t.blocks().entrySet()) {
            BlockPos at = new BlockPos(e.getKey().getX() - t.w() / 2, e.getKey().getY(), e.getKey().getZ() - t.d() / 2).rotate(r).offset(cx, floor, cz);
            if (e.getValue().isAir() && !solid && c.solidAt(at)) continue;
            c.put(at, e.getValue().rotate(r), owner, floor, foot);
        }
        for (var e : t.marks().entrySet()) {
            BlockPos q = e.getValue();
            BlockPos at = new BlockPos(q.getX() - t.w() / 2, q.getY(), q.getZ() - t.d() / 2).rotate(r).offset(cx, floor, cz);
            b.mark(e.getKey(), at);
            if (e.getKey().equals("command_post") || e.getKey().equals("barracks") || e.getKey().equals("ammo_dump"))
                c.raw(at, "indcomplex:" + e.getKey(), owner, floor);
        }
    }

    private static void onWall(Canvas c, int k, Built b, RingSpot r, int start, Ground ground) {
        int mx = r.spot.cell().x0() + FortGrid.MID, mz = r.spot.cell().z0() + FortGrid.MID;
        int out = r.spot.shape() == FortGrid.Shape.STRAIGHT ? r.spot.outward() : FortGrid.left(FortGrid.back(r.spot.from()));
        int in = FortGrid.back(out);
        int inHalf = inner(r.wall, r.tier), height = height(r.wall, r.tier);
        switch (r.choice) {
            case CORNER_TOWER -> {
                int a = FortGrid.right(FortGrid.back(r.spot.from())), d = FortGrid.right(r.spot.to()), shift = inHalf + 1;
                int cx = mx + (DX[a] + DX[d]) * shift, cz = mz + (DZ[a] + DZ[d]) * shift;
                stamp(c, b, template("watchtower", r.tier), cx, r.floor, cz, d, k, r.tier == 2, footing(r.wall));
            }
            case WATCHTOWER -> {
                int shift = inHalf + 3;
                stamp(c, b, template("watchtower", r.tier), mx + DX[in] * shift, r.floor, mz + DZ[in] * shift, in, k, false, footing(r.wall));
            }
            case GUN -> gunOnWall(c, b, r, mx, mz, out, inHalf, height, k);
            case CHECKPOINT -> checkpoint(c, r, outer(r.wall, r.tier), inHalf, k, ground);
            case FLOODLIGHT, CAMERA -> {
                int top = 0;
                for (int y = 1; y <= 12; y++) {
                    P p = c.cells.get(new BlockPos(mx, r.floor + y, mz));
                    if (p != null && !p.air() && !(p.state.getBlock() instanceof ChainBlock)) top = y;
                }
                int post = Math.max(top, height) + (r.choice == FortGrid.Choice.FLOODLIGHT ? 2 : 1);
                for (int y = top + 1; y <= post; y++) c.put(new BlockPos(mx, r.floor + y, mz), block(Blocks.ANDESITE_WALL), k, r.floor, footing(r.wall));
                BlockPos lamp = new BlockPos(mx + DX[out], r.floor + post, mz + DZ[out]);
                c.raw(lamp, r.choice == FortGrid.Choice.FLOODLIGHT ? "indcomplex:light_flood[facing=" + dirName(out) + ",lit=true,alt=false]"
                        : "indcomplex:security_camera[ceiling=false,facing=" + dirName(out) + "]", k, r.floor);
            }
            default -> {}
        }
    }

    /** A pit on a solid platform just behind the wall, its floor level with the wall walk, steps along the yard side. */
    private static void gunOnWall(Canvas c, Built b, RingSpot r, int mx, int mz, int out, int inHalf, int height, int owner) {
        int in = FortGrid.back(out), side = FortGrid.right(out), pf = r.floor + height - 1;
        String foot = footing(r.wall);
        BlockState fill = block(r.wall.equals("hesco") ? Blocks.SMOOTH_SANDSTONE : r.wall.equals("twall") ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.COBBLESTONE);
        BlockState face = block(r.wall.equals("hesco") ? Blocks.CUT_SANDSTONE : Blocks.POLISHED_ANDESITE);
        int shift = inHalf + 3, cx = mx + DX[in] * shift, cz = mz + DZ[in] * shift;
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
            int x = cx + DX[side] * u + DX[in] * v, z = cz + DZ[side] * u + DZ[in] * v;
            for (int y = r.floor; y < pf; y++)
                c.put(new BlockPos(x, y, z), Math.abs(u) == 2 && Math.abs(v) == 2 ? face : fill, owner, r.floor, foot);
        }
        Plans.FortTemplate pit = template(r.tier == 0 ? "pit_sandbag" : "pit_concrete", r.tier);
        stamp(c, b, pit, cx, pf, cz, out, owner, true, foot);
        // the pit's open back is in the middle of its yard side: a landing there, then steps going down sideways
        int row = shift + 3, lx = mx + DX[in] * row, lz = mz + DZ[in] * row;
        BlockState stair = block(r.wall.equals("hesco") ? Blocks.SANDSTONE_STAIRS : Blocks.STONE_BRICK_STAIRS)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, direction(side));
        int rise = pf - r.floor;
        for (int k = 0; k <= rise - 1; k++) {
            int x = lx - DX[side] * k, z = lz - DZ[side] * k, y = pf - k;
            c.put(new BlockPos(x, y, z), k == 0 ? fill : stair, owner, r.floor, foot);
            for (int under = r.floor; under < y; under++) c.put(new BlockPos(x, under, z), fill, owner, r.floor, foot);
            for (int over = 1; over <= 3; over++) c.put(new BlockPos(x, y + over, z), air(), owner, r.floor, foot);
        }
    }

    private static Direction direction(int d) { return d == 0 ? Direction.NORTH : d == 1 ? Direction.EAST : d == 2 ? Direction.SOUTH : Direction.WEST; }

    private static void checkpoint(Canvas c, RingSpot r, int outHalf, int inHalf, int owner, Ground ground) {
        List<int[]> line = r.spot.centreline();
        int out = r.spot.outward(), in = FortGrid.back(out), along = r.spot.to();
        String foot = footing(r.wall);
        for (int u = 0; u <= 2; u++) for (int v = 0; v <= 2; v++) {
            int dist = inHalf + 1 + v;
            int x = line.get(u)[0] + DX[in] * dist, z = line.get(u)[1] + DZ[in] * dist;
            boolean corner = u != 1 && v != 1, mid = u == 1 && v == 1, door = u == 2 && v == 1;
            c.put(new BlockPos(x, r.floor, z), block(Blocks.SMOOTH_STONE), owner, r.floor, foot);
            for (int y = 1; y <= 3; y++) {
                BlockState s = corner ? block(Blocks.POLISHED_ANDESITE)
                        : mid || door && y < 3 ? air()
                        : y == 2 ? block(Blocks.GLASS_PANE) : block(Blocks.LIGHT_GRAY_CONCRETE);
                c.put(new BlockPos(x, r.floor + y, z), s, owner, r.floor, foot);
            }
            if (mid) c.raw(new BlockPos(x, r.floor + 3, z), "indcomplex:light_panel[facing=down,lit=true,alt=false]", owner, r.floor);
            c.put(new BlockPos(x, r.floor + 4, z), block(Blocks.POLISHED_ANDESITE_SLAB), owner, r.floor, foot);
        }
        for (int u : new int[]{0, line.size() - 1}) for (int k = 1; k <= 2; k++) {
            int x = line.get(u)[0] + DX[out] * (outHalf + k), z = line.get(u)[1] + DZ[out] * (outHalf + k);
            c.raw(new BlockPos(x, ground.bed(x, z) + 1, z), "indcomplex:police_barrier[facing=" + dirName(along) + "]", owner, r.floor);
        }
    }

    private static void inside(Canvas c, int k, Built b, Inside in) {
        int[] size = FortGrid.size(in.choice);
        int cx = in.cell.x0() + size[0] * FortGrid.MID, cz = in.cell.z0() + size[1] * FortGrid.MID;
        String id = switch (in.choice) {
            case WATCHTOWER -> "watchtower";
            case BUNKER -> "bunker";
            case COMMAND_POST -> "command_post";
            case BARRACKS -> "barracks";   // sitesec
            case AMMO_DUMP -> "ammo_dump";
            case GUN -> in.tier == 0 ? "pit_sandbag" : "pit_concrete";
            default -> throw new IllegalStateException(in.choice + " does not stand inside");
        };
        // the bunker is 9 wide and its cells are one deep, so it only faces north or south
        int face = in.choice == FortGrid.Choice.BUNKER && (in.face & 1) == 1 ? 2 : in.face;
        stamp(c, b, template(id, in.tier), cx, in.floor, cz, face, k, true, "cobble");
    }

    // ------------------------------------------------------------------ finishing
    /** Fills under the lowest block of every column, down to the ground (5 blocks at most). */
    private static void footings(Canvas c, Ground ground) {
        Map<Long, BlockPos> low = new LinkedHashMap<>();
        for (var e : c.cells.entrySet()) {
            if (e.getValue().air()) continue;
            BlockPos q = e.getKey();
            low.merge(BlockPos.asLong(q.getX(), 0, q.getZ()), q, (a, b) -> a.getY() <= b.getY() ? a : b);
        }
        for (BlockPos q : low.values()) {
            P p = c.cells.get(q);
            if (p.raw != null || q.getY() > p.floor + 1) continue;
            BlockState s = block("sandstone".equals(p.foot) ? Blocks.SANDSTONE : "andesite".equals(p.foot) ? Blocks.POLISHED_ANDESITE : Blocks.COBBLESTONE);
            int stop = Math.max(ground.bed(q.getX(), q.getZ()) + 1, p.floor - FortGrid.MAX_FOOTING);
            for (int y = q.getY() - 1; y >= stop; y--) c.put(new BlockPos(q.getX(), y, q.getZ()), s, p.owner, p.floor, p.foot);
        }
    }

    /** Joins bars, fences and wall blocks to their neighbours in the plan and bends stair corners, as the game would. */
    private static void connect(Canvas c) {
        for (var e : c.cells.entrySet()) {
            P p = e.getValue();
            if (p.raw != null) continue;
            BlockState s = p.state;
            BlockPos at = e.getKey();
            if (s.getBlock() instanceof IronBarsBlock || s.getBlock() instanceof FenceBlock) {
                s = s.setValue(BlockStateProperties.NORTH, joins(c, at.north())).setValue(BlockStateProperties.SOUTH, joins(c, at.south()))
                        .setValue(BlockStateProperties.EAST, joins(c, at.east())).setValue(BlockStateProperties.WEST, joins(c, at.west()));
            } else if (s.getBlock() instanceof WallBlock) {
                boolean n = joins(c, at.north()), so = joins(c, at.south()), ea = joins(c, at.east()), we = joins(c, at.west());
                WallSide side = c.solidAt(at.above()) ? WallSide.TALL : WallSide.LOW;
                s = s.setValue(BlockStateProperties.NORTH_WALL, n ? side : WallSide.NONE).setValue(BlockStateProperties.SOUTH_WALL, so ? side : WallSide.NONE)
                        .setValue(BlockStateProperties.EAST_WALL, ea ? side : WallSide.NONE).setValue(BlockStateProperties.WEST_WALL, we ? side : WallSide.NONE)
                        .setValue(BlockStateProperties.UP, !(n && so && !ea && !we || ea && we && !n && !so));
            } else if (s.getBlock() instanceof StairBlock) s = s.setValue(StairBlock.SHAPE, shape(c, at, s));
            p.state = s;
        }
    }

    private static boolean joins(Canvas c, BlockPos at) {
        P p = c.cells.get(at);
        if (p == null || p.raw != null || p.air()) return false;
        Block b = p.state.getBlock();
        return b instanceof IronBarsBlock || b instanceof FenceBlock || b instanceof WallBlock
                || p.state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static BlockState stairAt(Canvas c, BlockPos at) {
        P p = c.cells.get(at);
        return p != null && p.raw == null && p.state.getBlock() instanceof StairBlock ? p.state : null;
    }

    private static StairsShape shape(Canvas c, BlockPos at, BlockState s) {
        Direction f = s.getValue(StairBlock.FACING);
        BlockState ahead = stairAt(c, at.relative(f)), behind = stairAt(c, at.relative(f.getOpposite()));
        if (ahead != null && ahead.getValue(StairBlock.FACING).getAxis() != f.getAxis())
            return ahead.getValue(StairBlock.FACING) == f.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
        if (behind != null && behind.getValue(StairBlock.FACING).getAxis() != f.getAxis())
            return behind.getValue(StairBlock.FACING) == f.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
        return StairsShape.STRAIGHT;
    }
}
