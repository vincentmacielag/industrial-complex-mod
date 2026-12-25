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
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.SpawnRoads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.*;

public final class RoadSteps {
    private RoadSteps() {}
    private static final int VERSION = 1, PER_TICK = 400, DEPTH = 48, HEAD = 4;

    /** A column whose drive surface (in half blocks) must be what it was when the spot was looked at. */
    private record Probe(int x, int z, double surface) {}
    /** line = 3x3 around the points of the polyline {x, z, ...}; otherwise the rectangle {x0, z0, x1, z1}. roadOnly: rectangle columns that are road now.
     *  deck = {surface at the first point, at the last one} for a stretch with no road at all. top = highest block looked at (lamps of halls hang above). */
    private record Spot(String key, int[] line, int[] rect, boolean roadOnly, double[] deck, int top, int maxBlocks, Probe... probes) {}

    private static final Spot[] SPOTS = {
        new Spot("ravine", new int[]{399, -9, 402, -12, 406, -16, 410, -20, 413, -24, 417, -28, 420, -31}, null, false, new double[]{71, 70}, 80, 6000,
                new Probe(394, -3, 72), new Probe(424, -36, 69)),
        new Spot("ledge", null, new int[]{437, -63, 445, -48}, true, null, 80, 400,
                new Probe(441, -61, 72), new Probe(440, -52, 69)),
        new Spot("station_wall", null, new int[]{-1, 156, 1, 178}, false, null, 80, 900,
                new Probe(0, 165, 76), new Probe(-5, 165, 76)),
        new Spot("crossing", new int[]{-405, -815, -406, -825, -407, -833, -408, -841, -409, -848}, null, false, null, 80, 900,
                new Probe(-408, -846, 72), new Probe(-405, -818, 72), new Probe(-407, -831, 74.5)),
        // second part
        new Spot("ravine_walls", new int[]{399, -9, 402, -12, 406, -16, 410, -20, 413, -24, 417, -28, 420, -31}, new int[]{397, -33, 422, -7}, false, null, 80, 2500,
                new Probe(394, -3, 72), new Probe(424, -36, 69)),
        new Spot("station_north", null, new int[]{0, 180, 2, 182}, false, null, 80, 100,
                new Probe(1, 179, 71), new Probe(1, 182, 72.5)),
        new Spot("station_south", null, new int[]{1, 234, 3, 237}, false, null, 80, 100,
                new Probe(2, 232, 72), new Probe(2, 237, 73.5)),
        new Spot("ostburg_end", null, new int[]{-709, -1753, -697, -1751}, false, null, 86, 400,
                new Probe(-711, -1752, 73), new Probe(-695, -1752, 78)),
        // third part: the rectangle is only the bounds, the columns are BYPASS
        new Spot("train_bypass", null, new int[]{-1, 154, 9, 250}, false, null, 80, 600,
                new Probe(3, 252, 73), new Probe(5, 201, 75)),
    };
    /** {x0, z0, x1, z1}: off the road north of the yard fence, south outside the fence, back into the road south of the yard. */
    private static final int[][] BYPASS = {{-1, 154, 9, 156}, {7, 157, 9, 247}, {2, 248, 9, 250}};

    private static String key(Spot s) { return "roadsteps:" + s.key(); }

    public static void register(ServerLevel ow) {
        for (Spot s : SPOTS) if (SafeSwap.version(ow, key(s)) < VERSION) wait(ow, s);
    }

    /** Waits for the chunks, plans once, then writes a few hundred blocks a tick, lowest first. */
    private static void wait(ServerLevel ow, Spot s) {
        int[] tick = {0}, next = {0};
        List<Map.Entry<BlockPos, BlockState>> todo = new ArrayList<>();
        boolean[] planned = {false}, held = {false};
        long[] worst = {0};
        SpawnRoads.poll(() -> {
            if (!ow.getServer().isRunning() || !Lanes.on("roadsteps")) return true;
            long t0 = System.nanoTime();
            if (!planned[0]) {
                // the parapets stand beside the causeway, so it has to be there first
                if (++tick[0] % 20 != 0 || walls(s) && SafeSwap.version(ow, "roadsteps:ravine") < VERSION || !loaded(ow, s)) return false;
                Plan p = plan(ow, s);
                if (p.skip != null) { IndComplex.LOG.info("roadsteps: {} left alone: {}", s.key(), p.skip); return true; }
                if (p.blocks.isEmpty()) { SafeSwap.done(ow, key(s), VERSION); IndComplex.LOG.info("roadsteps: {}: nothing to repair", s.key()); return true; }
                // nobody and no vehicle may end up inside the fill
                List<Entity> in = ow.getEntitiesOfClass(Entity.class, AABB.of(p.box).inflate(1), e -> e instanceof LivingEntity || e instanceof net.indcomplex.vehicles.VehicleBase);
                // the bounds of the bypass take in the whole yard, and most of it goes in level with the ground: only who stands
                // where a block comes into open room is inside the fill
                if (bypass(s)) in.removeIf(e -> p.blocks.entrySet().stream().noneMatch(q -> !q.getValue().isAir()
                        && !solid(ow, q.getKey(), ow.getBlockState(q.getKey())) && new AABB(q.getKey()).intersects(e.getBoundingBox())));
                if (!in.isEmpty()) {
                    if (!held[0]) IndComplex.LOG.info("roadsteps: {} waits: {} at {} is in the way", s.key(), in.get(0).getType().toShortString(), in.get(0).blockPosition().toShortString());
                    held[0] = true;
                    return false;
                }
                todo.addAll(p.blocks.entrySet());
                todo.sort(Comparator.comparingInt(e -> e.getKey().getY()));
                planned[0] = true;
                worst[0] = System.nanoTime() - t0;
                IndComplex.LOG.info("roadsteps: {}: {} blocks to lay, {}, planned in {} ms", s.key(), todo.size(), p.box, worst[0] / 1_000_000);
                return false;
            }
            if (!loaded(ow, s)) return false;
            for (int i = 0; i < PER_TICK && next[0] < todo.size(); i++, next[0]++)
                ow.setBlock(todo.get(next[0]).getKey(), todo.get(next[0]).getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            worst[0] = Math.max(worst[0], System.nanoTime() - t0);
            if (next[0] < todo.size()) return false;
            SafeSwap.done(ow, key(s), VERSION);
            IndComplex.LOG.info("roadsteps: {} done, longest tick of the repair {} ms", s.key(), worst[0] / 1_000_000);
            return true;
        });
    }

    private static int[] area(Spot s) {
        if (s.rect() != null) return s.rect();
        int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int i = 0; i < s.line().length; i += 2) {
            a[0] = Math.min(a[0], s.line()[i] - 1); a[1] = Math.min(a[1], s.line()[i + 1] - 1);
            a[2] = Math.max(a[2], s.line()[i] + 1); a[3] = Math.max(a[3], s.line()[i + 1] + 1);
        }
        return a;
    }

    private static boolean loaded(ServerLevel lv, Spot s) {
        int[] a = area(s);
        List<int[]> cols = new ArrayList<>(List.of(a));
        for (Probe p : s.probes()) cols.add(new int[]{p.x(), p.z(), p.x(), p.z()});
        for (int[] q : cols) for (int cx = q[0] >> 4; cx <= q[2] >> 4; cx++) for (int cz = q[1] >> 4; cz <= q[3] >> 4; cz++)
            if (lv.getChunkSource().getChunkNow(cx, cz) == null || !lv.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    /** A column of the spot: the block a vehicle stands on and the height of its top. */
    private static final class Column {
        final int x, z;
        int y;
        double surface, deck = -1000;
        BlockState state;
        Column(int x, int z) { this.x = x; this.z = z; }
    }

    private static final class Plan {
        String skip;
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        BoundingBox box;
        Plan no(String why) { skip = why; return this; }
    }

    private static boolean post(BlockState s) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return s.is(BlockTags.FENCES) || s.is(Blocks.LANTERN) || id.startsWith("light_") || id.startsWith("street_");
    }

    /** What may be changed: air, plants, water, natural ground and the road's own material. */
    private static boolean plain(BlockState s) {
        if (s.hasBlockEntity()) return false;
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || Roads.roadish(s) || s.is(BlockTags.DIRT)
            || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL);
    }

    private static Column column(ServerLevel lv, int x, int z, int top) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = top; y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) continue;
            VoxelShape shape = s.getCollisionShape(lv, m);
            if (shape.isEmpty()) continue;
            Column c = new Column(x, z);
            c.y = y; c.state = s; c.surface = y + Math.min(1.0, shape.max(net.minecraft.core.Direction.Axis.Y));
            return c;
        }
        return null;
    }

    private static Map<Long, Column> columns(ServerLevel lv, Spot s) {
        Map<Long, Column> cols = new LinkedHashMap<>();
        if (s.rect() != null) {
            int[] r = s.rect();
            for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) {
                Column c = column(lv, x, z, s.top());
                if (c != null && !post(c.state) && (!s.roadOnly() || Roads.roadish(c.state))) cols.put(BlockPos.asLong(x, 0, z), c);
            }
            return cols;
        }
        int[] l = s.line();
        int total = 0;
        for (int i = 2; i < l.length; i += 2) total += Math.max(Math.abs(l[i] - l[i - 2]), Math.abs(l[i + 1] - l[i - 1]));
        int done = 0;
        for (int i = 2; i < l.length; i += 2) {
            int n = Math.max(Math.abs(l[i] - l[i - 2]), Math.abs(l[i + 1] - l[i - 1]));
            for (int k = 0; k <= n; k++) {
                int tx = l[i - 2] + Math.round((l[i] - l[i - 2]) * (float) k / n), tz = l[i - 1] + Math.round((l[i + 1] - l[i - 1]) * (float) k / n);
                double deck = s.deck() == null ? -1000 : Math.round(2 * (s.deck()[0] + (s.deck()[1] - s.deck()[0]) * (done + k) / total)) / 2.0;
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    Column c = cols.get(BlockPos.asLong(tx + a, 0, tz + b));
                    if (c == null) {
                        c = column(lv, tx + a, tz + b, s.top());
                        if (c == null || post(c.state)) continue;
                        cols.put(BlockPos.asLong(tx + a, 0, tz + b), c);
                    }
                    if (a == 0 && b == 0 || c.deck < -999) c.deck = deck;
                }
            }
            done += n;
        }
        return cols;
    }

    private static boolean walls(Spot s) { return s.key().equals("ravine_walls"); }

    private static boolean bypass(Spot s) { return s.key().equals("train_bypass"); }

    private static boolean solid(ServerLevel lv, BlockPos at, BlockState s) {
        return !s.getCollisionShape(lv, at).isEmpty() && !s.is(BlockTags.LEAVES);
    }

    /** The points of a polyline {x, z, ...}, one per block. */
    private static List<int[]> points(int[] l) {
        List<int[]> out = new ArrayList<>();
        for (int i = 2; i < l.length; i += 2) {
            int n = Math.max(Math.abs(l[i] - l[i - 2]), Math.abs(l[i + 1] - l[i - 1]));
            for (int k = i == 2 ? 0 : 1; k <= n; k++)
                out.add(new int[]{l[i - 2] + Math.round((l[i] - l[i - 2]) * (float) k / n), l[i - 1] + Math.round((l[i + 1] - l[i - 1]) * (float) k / n)});
        }
        return out;
    }

    private static BlockState brick(int x, int y, int z) {
        int n = (int) Math.floorMod(net.minecraft.util.Mth.getSeed(x, y, z) >> 8, 10L);
        return (n < 2 ? Blocks.MOSSY_STONE_BRICKS : n == 2 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
    }

    /** One column beside the causeway on each side, from the ground up to the deck, with a wall on it. Only where there is a drop. */
    private static Plan planWalls(ServerLevel lv, Spot s) {
        Plan p = new Plan();
        List<int[]> line = points(s.line());
        Set<Long> road = new HashSet<>();
        for (int[] q : line) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) road.add(BlockPos.asLong(q[0] + a, 0, q[1] + b));
        Set<Long> beside = new LinkedHashSet<>();
        for (long f : road) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            long o = BlockPos.asLong(BlockPos.getX(f) + a, 0, BlockPos.getZ(f) + b);
            if (!road.contains(o)) beside.add(o);
        }
        int[] first = line.get(0), second = line.get(1), last = line.get(line.size() - 1), before = line.get(line.size() - 2);
        // {x, z, nearest point of the line, side, top of the column}
        List<int[]> posts = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (long o : beside) {
            int x = BlockPos.getX(o), z = BlockPos.getZ(o);
            // open at both ends: nothing across the road where it joins
            if ((x - first[0]) * (second[0] - first[0]) + (z - first[1]) * (second[1] - first[1]) < 0) continue;
            if ((x - last[0]) * (last[0] - before[0]) + (z - last[1]) * (last[1] - before[1]) > 0) continue;
            double deck = -1000;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                if (!road.contains(BlockPos.asLong(x + a, 0, z + b))) continue;
                Column c = column(lv, x + a, z + b, s.top());
                if (c != null) deck = Math.max(deck, c.surface);
            }
            if (deck < -999) continue;
            int top = (int) Math.ceil(deck) - 1, y = top;
            Map<BlockPos, BlockState> fill = new LinkedHashMap<>();
            for (; y > top - DEPTH; y--) {
                BlockState cur = lv.getBlockState(m.set(x, y, z)), put = brick(x, y, z);
                if (cur == put) continue;
                if (solid(lv, m, cur)) break;
                if (!plain(cur) || cur.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return p.no("not plain ground at " + x + " " + y + " " + z + ": " + cur);
                fill.put(m.immutable(), put);
            }
            if (y <= top - DEPTH) return p.no("no ground under " + x + " " + z);
            if (top - y < 2) continue;   // level ground or the road itself: no drop here
            if (y < top - 3 && Roads.roadish(lv.getBlockState(m.set(x, y, z)))) return p.no("a road under the side, at " + x + " " + y + " " + z);
            p.blocks.putAll(fill);
            int near = 0;
            for (int i = 1; i < line.size(); i++)
                if (Math.hypot(x - line.get(i)[0], z - line.get(i)[1]) < Math.hypot(x - line.get(near)[0], z - line.get(near)[1])) near = i;
            int[] here = line.get(near), a = line.get(Math.max(0, near - 2)), b = line.get(Math.min(line.size() - 1, near + 2));
            int side = Integer.signum((b[0] - a[0]) * (z - here[1]) - (b[1] - a[1]) * (x - here[0]));
            posts.add(new int[]{x, z, near, side, top});
        }
        posts.sort(Comparator.<int[]>comparingInt(q -> q[3]).thenComparingInt(q -> q[2]).thenComparingInt(q -> q[0]).thenComparingInt(q -> q[1]));
        Set<BlockPos> wall = new HashSet<>();
        for (int[] q : posts) wall.add(new BlockPos(q[0], q[4] + 1, q[1]));
        for (int i = 0, n = 0; i < posts.size(); i++, n++) {
            int[] q = posts.get(i);
            if (i > 0 && q[3] != posts.get(i - 1)[3]) n = 0;
            BlockPos at = new BlockPos(q[0], q[4] + 1, q[1]);
            boolean north = wall.contains(at.north()), south = wall.contains(at.south()), east = wall.contains(at.east()), west = wall.contains(at.west());
            boolean straight = north && south && !east && !west || east && west && !north && !south;
            boolean lamp = n % 8 == 0;
            BlockState put = Blocks.STONE_BRICK_WALL.defaultBlockState()
                    .setValue(WallBlock.NORTH_WALL, north ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.SOUTH_WALL, south ? WallSide.LOW : WallSide.NONE)
                    .setValue(WallBlock.EAST_WALL, east ? WallSide.LOW : WallSide.NONE).setValue(WallBlock.WEST_WALL, west ? WallSide.LOW : WallSide.NONE)
                    .setValue(WallBlock.UP, lamp || !straight);
            for (int k = 0; k < (lamp ? 2 : 1); k++) {
                BlockPos c = at.above(k);
                BlockState cur = lv.getBlockState(c), want = k == 0 ? put : Blocks.LANTERN.defaultBlockState();
                if (cur.is(want.getBlock())) continue;   // already there, whatever it has connected to since
                if (cur.hasBlockEntity() || !cur.isAir() && !cur.canBeReplaced()) return p.no("something beside the road at " + c.toShortString() + ": " + cur);
                p.blocks.put(c, want);
            }
        }
        return guard(lv, s, p);
    }

    private static Plan plan(ServerLevel lv, Spot s) {
        if (walls(s)) return planWalls(lv, s);
        if (bypass(s)) return planBypass(lv, s);
        Plan p = new Plan();
        Map<Long, Column> cols = columns(lv, s);
        Map<Long, Double> want = new HashMap<>();
        for (var e : cols.entrySet()) want.put(e.getKey(), Math.max(e.getValue().surface, e.getValue().deck));
        boolean again = true;
        for (int pass = 0; again && pass < 100; pass++) {
            again = false;
            for (var e : cols.entrySet()) {
                Column c = e.getValue();
                double h = want.get(e.getKey());
                for (int[] q : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    Double o = want.get(BlockPos.asLong(c.x + q[0], 0, c.z + q[1]));
                    if (o != null && o - 0.5 > h) { h = o - 0.5; again = true; }
                }
                want.put(e.getKey(), h);
            }
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (var e : cols.entrySet()) {
            Column c = e.getValue();
            double h = Math.round(2 * want.get(e.getKey())) / 2.0;
            if (h < c.surface + 0.25) continue;
            boolean half = h != Math.floor(h);
            int full = (int) Math.floor(h) - 1, last = half ? full + 1 : full;   // last = the block with the road surface
            for (int y = last; y >= h - DEPTH; y--) {
                BlockState cur = lv.getBlockState(m.set(c.x, y, c.z));
                boolean solid = !cur.getCollisionShape(lv, m).isEmpty() && !cur.is(BlockTags.LEAVES);
                BlockState put;
                if (y == last && half) put = ((c.x + c.z) & 3) == 0 ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : Blocks.COBBLESTONE_SLAB.defaultBlockState();
                else if (y == last) put = Roads.surface(c.x, c.z);
                else if (y > c.y || !solid) put = y == full && half ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState();
                else if (Roads.roadish(cur) && cur.getBlock() instanceof net.minecraft.world.level.block.SlabBlock) put = Blocks.DIRT.defaultBlockState();   // a half block under the fill
                else if (Roads.roadish(cur) || cur.is(Blocks.DIRT)) continue;   // a piece of road or its fill: something may hang under it
                else break;   // the ground
                if (!plain(cur)) return p.no("not plain ground at " + c.x + " " + y + " " + c.z + ": " + cur);
                if (cur.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return p.no("lava at " + c.x + " " + y + " " + c.z);
                if (put != cur) p.blocks.put(m.immutable(), put);
                if (y - 1 < h - DEPTH) return p.no("no ground under " + c.x + " " + c.z);
            }
            for (int y = last + 1; y <= last + HEAD; y++) {
                BlockState cur = lv.getBlockState(m.set(c.x, y, c.z));
                if (cur.isAir()) continue;
                if (!plain(cur)) return p.no("something over the road at " + c.x + " " + y + " " + c.z + ": " + cur);
                p.blocks.put(m.immutable(), Blocks.AIR.defaultBlockState());
            }
        }
        return guard(lv, s, p);
    }

    /** A road surface on every column of BYPASS, raised where the ground dips so no step is over half a block. Plants are cleared, nothing is lowered. */
    private static Plan planBypass(ServerLevel lv, Spot s) {
        Plan p = new Plan();
        Map<Long, Column> cols = new LinkedHashMap<>();
        for (int[] r : BYPASS) for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) {
            Column c = column(lv, x, z, s.top());
            if (c == null || !plain(c.state)) return p.no("not plain ground at " + x + " " + z + ": " + (c == null ? "empty" : c.y + " " + c.state));
            cols.put(BlockPos.asLong(x, 0, z), c);
        }
        Map<Long, Double> want = new HashMap<>();
        for (var e : cols.entrySet()) want.put(e.getKey(), e.getValue().surface);
        boolean again = true;
        for (int pass = 0; again && pass < 100; pass++) {
            again = false;
            for (var e : cols.entrySet()) {
                Column c = e.getValue();
                double h = want.get(e.getKey());
                for (int[] q : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    Double o = want.get(BlockPos.asLong(c.x + q[0], 0, c.z + q[1]));
                    if (o != null && o - 0.5 > h) { h = o - 0.5; again = true; }
                }
                want.put(e.getKey(), h);
            }
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (var e : cols.entrySet()) {
            Column c = e.getValue();
            double h = Math.round(2 * want.get(e.getKey())) / 2.0;
            if (h - c.surface > 3 || c.surface > 73) return p.no("the ground is not as it was at " + c.x + " " + c.z + ": " + c.surface);
            boolean half = h != Math.floor(h);
            int full = (int) Math.floor(h) - 1, last = half ? full + 1 : full;
            // the surface, then fill down to the ground
            for (int y = last; y >= c.y; y--) {
                BlockState cur = lv.getBlockState(m.set(c.x, y, c.z)), put;
                if (y == last) {
                    if (half && cur.getBlock() instanceof net.minecraft.world.level.block.SlabBlock && Roads.roadish(cur)) continue;
                    if (!half && Roads.roadish(cur) && cur.isCollisionShapeFullBlock(lv, m)) continue;
                    put = !half ? Roads.surface(c.x, c.z)
                            : ((c.x + c.z) & 3) == 0 ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : Blocks.COBBLESTONE_SLAB.defaultBlockState();
                } else if (solid(lv, m, cur) && !(cur.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)) break;
                else put = Blocks.DIRT.defaultBlockState();
                if (!plain(cur) || !cur.getFluidState().isEmpty()) return p.no("not plain ground at " + c.x + " " + y + " " + c.z + ": " + cur);
                p.blocks.put(m.immutable(), put);
            }
            // anything placed anywhere in the strip, and clear room over the road
            for (int y = c.y; y <= last + HEAD; y++) {
                BlockState cur = lv.getBlockState(m.set(c.x, y, c.z));
                if (cur.isAir() || cur.is(Blocks.LIGHT)) continue;   // the mod's unseen lamps stay
                if (!plain(cur) || y > last && Roads.roadish(cur)) return p.no("something placed at " + m.toShortString() + ": " + cur);
                if (y > last) p.blocks.put(m.immutable(), Blocks.AIR.defaultBlockState());
            }
        }
        return guard(lv, s, p);
    }

    /** What every spot has to pass before a block is written: size, the road around it, lots, placed things. */
    private static Plan guard(ServerLevel lv, Spot s, Plan p) {
        if (p.blocks.isEmpty()) return p;
        p.box = BoundingBox.encapsulatingPositions(p.blocks.keySet()).orElseThrow();
        if (p.blocks.size() > s.maxBlocks()) return p.no("would lay " + p.blocks.size() + " blocks, more than expected");
        for (Probe q : s.probes()) {
            Column c = column(lv, q.x(), q.z(), s.top());
            if (c == null || Math.abs(c.surface - q.surface()) > 0.25)
                return p.no("not the road expected: " + q.x() + " " + q.z() + " is " + (c == null ? "empty" : c.surface) + ", not " + q.surface());
        }
        PropertyData d = PropertyData.get(lv);
        List<Claim> claims = new ArrayList<>(d.lots.values());
        claims.addAll(d.deeds); claims.addAll(d.exts);
        // every lot, top to bedrock, and one free block around it: no new ground or wall against its edge
        // the bypass is long and thin: its own columns count, not the box round them
        List<BoundingBox> under = new ArrayList<>();
        if (bypass(s)) for (int[] r : BYPASS) under.add(new BoundingBox(r[0], 0, r[1], r[2], 0, r[3]));
        else under.add(p.box);
        for (Claim c : claims) for (BoundingBox b : under) if (c.x0 - 1 <= b.maxX() && c.x1 + 1 >= b.minX() && c.z0 - 1 <= b.maxZ() && c.z1 + 1 >= b.minZ())
            return p.no("a lot lies on it or beside it, at " + c.x0 + " " + c.z0);
        if (bypass(s)) return p;   // planBypass looked at every block of its columns
        for (BlockPos q : BlockPos.betweenClosed(p.box.minX(), p.box.minY(), p.box.minZ(), p.box.maxX(), p.box.maxY(), p.box.maxZ())) {
            BlockState b = lv.getBlockState(q);
            if (b.hasBlockEntity() || b.getBlock() instanceof BedBlock || b.getBlock() instanceof SignBlock || b.getBlock() instanceof TorchBlock)
                return p.no("something placed at " + q.toShortString() + ": " + b);
        }
        return p;
    }

    /** /indc check roadsteps: every finished spot whose chunks are loaded has nothing left to raise. */
    static {
        Checks.add("roadsteps", r -> {
            ServerLevel ow = r.server.overworld();
            for (Spot s : SPOTS) {
                if (!Lanes.on("roadsteps")) r.check("switched off on this server", true);
                else if (SafeSwap.version(ow, key(s)) < VERSION) r.check(s.key() + " not repaired (yet)", false);
                else if (!loaded(ow, s)) r.check(s.key() + " repaired, chunks not loaded so not looked at", true);
                else { Plan p = plan(ow, s); r.check(s.key() + " nothing left to raise", p.blocks.isEmpty() && p.skip == null, p.skip != null ? p.skip : p.blocks.size() + " blocks"); }
            }
            r.done();
        });
    }
}
