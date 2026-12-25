/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/**
 * Ties the spawn area together. Built once, right after the town and the casino of a new world:
 * west road (town - houses - casino, a bridge where there is water), south avenue (town - train station), east link (town - Industrial Park).
 */
public final class SpawnRoads {
    private SpawnRoads() {}
    /** Town footprint relative to its centre; the station platform centre is this far south of the plaza. */
    static final int TX0 = -56, TX1 = 55, TZ0 = -52, TZ1 = 51;
    public static final int STATION_Z = 100;
    /** The houses stand along this stretch of the west road (distance from the plaza). */
    public static final int HOUSES_START = 66, HOUSES_LEN = 80;
    static final int CASINO_EDGE = -155;          // east edge of the casino lot, relative to the town centre

    /** True in worlds made with this layout (older worlds keep what they have). */
    public static boolean active(ServerLevel ow) { return WorldData.get(ow).layout >= 2; }

    /** Keep everything else (houses, police, rail routes) off the town, the roads, the casino lot and the Industrial Park. Every server start. */
    public static void reserve(ServerLevel ow, boolean pending) {
        if (!pending && !active(ow)) return;
        BlockPos t = Hooks.townCenter.get(ow);
        box(t, TX0 - 2, TZ0 - 2, TX1 + 3, TZ1 + 1);
        box(t, CASINO_EDGE - 112, -48, CASINO_EDGE, 48);
        box(t, CASINO_EDGE, -5, -57, 5);
        box(t, -70, -23, -57, 5);
        box(t, -9, TZ1, 9, STATION_Z - 23);
        box(t, -100, STATION_Z - 22, 100, STATION_Z + 9);
        box(t, 59, -74, 381, 72);
        box(t, NorthDistrict.REL_X0, NorthDistrict.REL_Z0, NorthDistrict.REL_X0 + NorthDistrict.WD - 1, NorthDistrict.REL_Z0 + NorthDistrict.D - 1);
    }
    interface Step { boolean run(long deadlineNs); }
    static final java.util.ArrayDeque<Step> STEPS = new java.util.ArrayDeque<>();
    private static boolean hooked; private static int waitTicks;
    static void hook() {
        if (hooked) return; hooked = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { STEPS.clear(); WAIT.clear(); waitTicks = 0; });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> {
            long t0 = System.nanoTime(), end = t0 + 12_000_000L;
            for (int wi = 0; wi < WAIT.size() && System.nanoTime() < end; ) { boolean ok; try { ok = WAIT.get(wi).getAsBoolean(); } catch (Throwable ex) { IndComplex.LOG.error("spawn job failed", ex); ok = true; } if (ok) WAIT.remove(wi); else wi++; }
            while (!STEPS.isEmpty() && System.nanoTime() < end) {
                Step st = STEPS.peek();
                long s0 = System.nanoTime();
                try { if (st.run(end)) STEPS.remove(st); else break; } catch (Throwable ex) { IndComplex.LOG.error("spawn road step failed", ex); STEPS.remove(st); }   // remove THIS step: a step that front()s pieces must not delete one of them instead
                long ms = (System.nanoTime() - s0) / 1_000_000; if (ms > 60) IndComplex.LOG.info("spawn step took {} ms ({} left)", ms, STEPS.size());
            }
            if (!STEPS.isEmpty() && ++waitTicks % 400 == 0) IndComplex.LOG.info("spawn steps waiting: {} queued ({})", STEPS.size(), why);
        });
    }
    static void then(Runnable r) { STEPS.add(d -> { r.run(); return true; }); }
    /** Public door for other modules (the casino): queue one piece of spawn building work for the tick-sliced runner. */
    public static void later(Runnable r) { hook(); then(r); }
    /** Queue a step that is retried every tick until it returns true (it does not spin inside one tick). */
    static volatile String why = "";
    public static void poll(java.util.function.BooleanSupplier s) { hook(); WAIT.add(s); }
    /** Independent retry-every-tick jobs: they never hold up the ordered STEPS. */
    static final java.util.ArrayList<java.util.function.BooleanSupplier> WAIT = new java.util.ArrayList<>();
    /** Put a piece at the FRONT of the queue (used to expand a waiting step into its pieces, which then run before the work queued behind it). */
    public static void front(Runnable r) { hook(); STEPS.addFirst(d -> { r.run(); return true; }); }
    private static void helipadStep(ServerLevel ow, BlockPos t) {
        final boolean[] done = {false};
        poll(() -> {
            if (done[0]) return true;
            var pd = net.indcomplex.property.PropertyData.get(ow);
            if (pd.parkState < net.indcomplex.property.PropertyData.STATE_DONE) return false;   // wait until the park ground is done
            int x0 = pd.ox + net.indcomplex.property.ParkLayout.HELIPAD_RX0, z0 = pd.oz + net.indcomplex.property.ParkLayout.HELIPAD_RZ0, n = net.indcomplex.property.ParkLayout.HELIPAD_SIZE;
            if (!net.indcomplex.core.ChunkGate.ready(ow, x0 - 3, z0 - 3, x0 + n + 3, z0 + n + 3)) return false;
            int y = pd.groundY; BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            var conc = Blocks.GRAY_CONCRETE.defaultBlockState(); var ring = Blocks.YELLOW_CONCRETE.defaultBlockState(); var wh = Blocks.WHITE_CONCRETE.defaultBlockState(); var air = Blocks.AIR.defaultBlockState();
            for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
                for (int h = 1; h <= 12; h++) ow.setBlock(p.set(x0 + i, y + h, z0 + k), air, 2);
                boolean edge = i == 0 || k == 0 || i == n - 1 || k == n - 1, in = i == 2 || k == 2 || i == n - 3 || k == n - 3;
                boolean hh = (i == 5 || i == 9) && k >= 4 && k <= 10 || i >= 5 && i <= 9 && k == 7;
                ow.setBlock(p.set(x0 + i, y, z0 + k), edge ? ring : hh ? wh : conc, 2);
            }
            for (int[] c : new int[][]{{-1, -1}, {n, -1}, {-1, n}, {n, n}}) {
                int lx = x0 + c[0], lz = z0 + c[1];
                for (int h = 0; h <= 4; h++) ow.setBlock(p.set(lx, y + 1 + h, lz), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), 2);
                ow.setBlock(p.set(lx, y + 6, lz), Lamps.flood(Direction.DOWN), 2);
            }
            IndComplex.LOG.info("helipad built at {} {} {} ({}x{})", x0, y, z0, n, n);
            done[0] = true; return true;
        });
    }
    private static void box(BlockPos t, int x1, int z1, int x2, int z2) { Hooks.reservedAreas.add(new BoundingBox(t.getX() + x1, -64, t.getZ() + z1, t.getX() + x2, 320, t.getZ() + z2)); }

    public static void resume(ServerLevel ow) {
        WorldData d = WorldData.get(ow);
        if (d.layout >= 2 && d.roadsBuilt && d.townBuilt && !d.northBuilt) NorthDistrict.place(ow, Hooks.townCenter.get(ow));
    }

    public static void build(ServerLevel ow, BlockPos casino) {
        WorldData d = WorldData.get(ow);
        if (d.layout < 2 || d.roadsBuilt) return;
        d.roadsBuilt = true; d.setDirty();
        BlockPos t = Hooks.townCenter.get(ow);
        long t0 = System.nanoTime(); hook();
        int tx = t.getX(), ty = t.getY(), tz = t.getZ();
        try {
            net.indcomplex.rail.Rail.buildHub(ow, new BlockPos(tx, ty, tz + STATION_Z));
            // south: the main avenue runs on to the station door
            Road s = new Road(ow, 4, ty, ty, true, true);
            s.leg(tx, tz + TZ1 + 1, tx, tz + STATION_Z - 18);
            s.lay();
            then(() -> { gantry(ow, tx, ty, tz + TZ1 + 3, true, 6, "TRAIN STATION", "TOWN CENTRE");
            spawnFlag(ow, tx + 7, ty, tz + STATION_Z - 21, 9); spawnFlag(ow, tx - 15, ty, tz + STATION_Z - 21, 9); });
            // east: the gap between the town and the gate of the Industrial Park
            Road ea = new Road(ow, 4, ty, ty, true, false);
            ea.leg(tx + TX1 + 1, tz - 40, tx + 58, tz - 40);
            ea.lay();
        } catch (Exception e) { IndComplex.LOG.error("spawn station / avenue failed", e); }
        try {
            Road w = new Road(ow, 3, ty, casino.getY(), false, false);
            int cz = tz + Town.WEST_ROAD_Z - Town.CZ;
            w.leg(tx + TX0 - 1, cz, tx - 64, cz);
            w.leg(tx - 64, cz + 1, tx - 64, tz);
            w.leg(tx - 65, tz, tx + CASINO_EDGE - 5, tz);
            w.lay();
            then(() -> gantry(ow, tx + TX0 - 2, ty, cz, false, 5, "HOUSES  -  CASINO", "TOWN CENTRE"));
            poll(() -> joinCasino(ow, tx + CASINO_EDGE, tz));
        } catch (Exception e) { IndComplex.LOG.error("west road failed", e); }
        then(() -> {
        try { net.indcomplex.property.BuildQueue.ensurePark(ow); } catch (Exception e) { IndComplex.LOG.error("park start failed", e); }
        helipadStep(ow, t);
        try { if (!d.northBuilt) NorthDistrict.place(ow, t); } catch (Exception e) { IndComplex.LOG.error("north district failed", e); }
        IndComplex.LOG.info("Spawn roads and station built (in slices), started {} ms ago", (System.nanoTime() - t0) / 1_000_000);
        });
    }

    /** Once the casino's parking lot stands: carry the west road over the lawn strip right onto the asphalt, with half steps if the lot lies higher. */
    static boolean joinCasino(ServerLevel lv, int edge, int cz) {
        if (!net.indcomplex.core.ChunkGate.has(lv, new BlockPos(edge, 0, cz)) || !net.indcomplex.core.ChunkGate.has(lv, new BlockPos(edge - 12, 0, cz))) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int lx = Integer.MIN_VALUE, lot = 0;
        for (int x = edge - 1; x >= edge - 12; x--) { int g = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, cz) - 1; if (lv.getBlockState(p.set(x, g, cz)).is(Blocks.BLACK_CONCRETE)) { lx = x; lot = g; break; } }
        if (lx == Integer.MIN_VALUE) return false;
        int rx = edge + 3, road = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, rx, cz) - 1;
        for (int x = lx + 1; x < rx; x++) {
            int up = Integer.signum(lot - road), off = rx - 1 - x;             // one block of height per two blocks, starting at the road
            int top = road + up * Math.min(Math.abs(lot - road), off / 2 + (off >= 1 ? 1 : 0));
            int next = x + 1 >= rx ? road : road + up * Math.min(Math.abs(lot - road), (off - 1) / 2 + (off - 1 >= 1 ? 1 : 0)), prev = x - 1 <= lx ? lot : road + up * Math.min(Math.abs(lot - road), (off + 1) / 2 + 1);
            for (int z = cz - 4; z <= cz + 4; z++) {
                BlockState s = lv.getBlockState(p.set(rx + 2, road, z));
                for (int y = top + 1; y <= top + 6; y++) if (!lv.getBlockState(p.set(x, y, z)).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                for (int y = top - 1; y > top - 5; y--) if (!solid(lv.getBlockState(p.set(x, y, z)))) lv.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
                lv.setBlock(p.set(x, top, z), s.isAir() ? Blocks.GRAY_CONCRETE.defaultBlockState() : s, 2);
                if (Math.abs(z - cz) <= 3 && (next > top || prev > top)) lv.setBlock(p.set(x, top + 1, z), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), 2);
            }
        }
        IndComplex.LOG.info("spawn: casino road joined to the lot ({} -> {})", road, lot);
        return true;
    }

    private static final String[] FLAG = {"...W...", "..WWW..", ".WW.WW.", "..WWW..", "...W...", "GGGGGGG"};
    /** 0 teal, 1 white (gear), 2 gold (line below); i = column 0..6, j = row 0..5 from the top. */
    static int flagCell(int i, int j) { char ch = FLAG[j].charAt(i); return ch == 'W' ? 1 : ch == 'G' ? 2 : 0; }
    /** A flag pole with the Spawn Town flag (teal, white gear, gold line), cloth towards +x. */
    static void spawnFlag(ServerLevel lv, int x, int y, int z, int h) {
        for (int k = 1; k <= h; k++) set(lv, x, y + k, z, Blocks.IRON_BLOCK.defaultBlockState());
        set(lv, x, y + h + 1, z, Blocks.GOLD_BLOCK.defaultBlockState());
        for (int i = 0; i < 7; i++) for (int j = 0; j < 6; j++) { int v = flagCell(i, j); set(lv, x + 1 + i, y + h - j, z, (v == 0 ? Blocks.CYAN_WOOL : v == 1 ? Blocks.WHITE_WOOL : Blocks.YELLOW_WOOL).defaultBlockState()); }
    }

    public static List<int[]> westRoadPoints(ServerLevel lv, BlockPos c, int u0, int u1) {
        List<int[]> r = new ArrayList<>();
        for (int u = u0; u <= u1; u++) { int x = c.getX() - u; r.add(new int[]{x, c.getZ(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, c.getZ())}); }
        return r;
    }

    /** A sign bridge over a road. alongZ: the road runs north-south. a = text for people leaving town, b = for people coming in. */
    static void gantry(ServerLevel lv, int x, int y, int z, boolean alongZ, int half, String a, String b) {
        BlockState post = Blocks.DARK_OAK_LOG.defaultBlockState(), beam = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        for (int v = -half; v <= half; v++) {
            int bx = alongZ ? x + v : x, bz = alongZ ? z : z + v;
            if (Math.abs(v) == half) for (int k = 0; k <= 7; k++) set(lv, bx, y + k, bz, post);
            else { set(lv, bx, y + 6, bz, beam); set(lv, bx, y + 7, bz, beam); }
            if (v == -half + 1 || v == half - 1) set(lv, bx, y + 5, bz, Lamps.flood(Direction.DOWN));
        }
        // leaving town = walking south / west, so that text faces north / east
        if (alongZ) { Sites.label(lv, x + 0.5, y + 6.55, z - 0.06, Direction.NORTH, 3.2f, a, 0xFFD75E); Sites.label(lv, x + 0.5, y + 6.55, z + 1.06, Direction.SOUTH, 3.2f, b, 0xFFD75E); }
        else { Sites.label(lv, x + 1.06, y + 6.55, z + 0.5, Direction.EAST, 2.6f, a, 0xFFD75E); Sites.label(lv, x - 0.06, y + 6.55, z + 0.5, Direction.WEST, 2.6f, b, 0xFFD75E); }
    }

    private static void set(ServerLevel lv, int x, int y, int z, BlockState s) { lv.setBlock(new BlockPos(x, y, z), s, 2); }

    /** One paved column at a fixed level: filled below, cleared above. */
    static void column(ServerLevel lv, int x, int z, int y, BlockState top) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        for (int k = y + 1; k <= y + 8; k++) if (!lv.getBlockState(p.setY(k)).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        lv.setBlock(p.setY(y), top, 2);
        for (int k = y - 1; k > y - 40 && !solid(lv.getBlockState(p.setY(k))); k--) lv.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
    }
    static boolean solid(BlockState s) { return s.blocksMotion() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.canBeReplaced(); }

    /** A road along axis-aligned legs. Follows the land with gentle slopes, half steps on the slopes, a bridge over water and deep dips. */
    static final class Road {
        final ServerLevel lv; final int half, y0, y1; final boolean flat, avenue; final int sea;
        final List<int[]> path = new ArrayList<>();       // {x, z, dirX, dirZ}
        int[] y; boolean[] bridge;
        static final int SKIRT = 20;
        Road(ServerLevel lv, int half, int y0, int y1, boolean flat, boolean avenue) { this.lv = lv; this.half = half; this.y0 = y0; this.y1 = y1; this.flat = flat; this.avenue = avenue; this.sea = net.indcomplex.core.ChunkGate.sea(lv); }
        void leg(int x1, int z1, int x2, int z2) {
            int dx = Integer.signum(x2 - x1), dz = Integer.signum(z2 - z1), n = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
            for (int i = 0; i <= n; i++) path.add(new int[]{x1 + dx * i, z1 + dz * i, dx, dz});
        }
        /** {top solid block, 1 when water stands on it} */
        int[] ground(int x, int z) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
            int g = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, guard = 0;
            while (g > lv.getMinBuildHeight() + 1 && guard++ < 60 && !solid(lv.getBlockState(p.setY(g)))) g--;
            return new int[]{g, lv.getBlockState(p.setY(g + 1)).getFluidState().isEmpty() ? 0 : 1};
        }
        void profile() {
            int n = path.size(); y = new int[n]; bridge = new boolean[n];
            double[] g = new double[n]; int[] gt = new int[n]; boolean[] wet = new boolean[n];
            for (int i = 0; i < n; i++) { int[] q = path.get(i); int[] r = ground(q[0], q[1]); gt[i] = r[0]; wet[i] = r[1] == 1; g[i] = wet[i] ? sea + 1 : r[0]; }
            double max = Math.max(1 / 3.0, Math.abs(y1 - y0) / (double) Math.max(1, n - 5));
            double[] p = new double[n];
            for (int i = 0; i < n; i++) {
                double s = 0; int c = 0; for (int k = Math.max(0, i - 6); k <= Math.min(n - 1, i + 6); k++) { s += g[k]; c++; }
                double lo = Math.max(y0 - i * max, y1 - (n - 1 - i) * max), hi = Math.min(y0 + i * max, y1 + (n - 1 - i) * max);
                p[i] = flat ? y0 + (y1 - y0) * i / (double) Math.max(1, n - 1) : Math.max(lo, Math.min(Math.max(lo, hi), s / c));
            }
            for (int it = 0; it < 6; it++) {
                for (int i = 1; i < n; i++) p[i] = Math.max(p[i - 1] - max, Math.min(p[i - 1] + max, p[i]));
                for (int i = n - 2; i >= 0; i--) p[i] = Math.max(p[i + 1] - max, Math.min(p[i + 1] + max, p[i]));
            }
            for (int i = 0; i < n; i++) y[i] = (int) Math.round(p[i]);
            for (int i = 0; i < n; i++) bridge[i] = wet[i] && y[i] >= sea - 1 || gt[i] < y[i] - 7;
            // no single-block gaps in a bridge, no bridges of one or two blocks
            for (int i = 0; i < n; ) { int j = i; while (j < n && bridge[j] == bridge[i]) j++; if (j - i < 4 && i > 0 && j < n) for (int k = i; k < j; k++) bridge[k] = !bridge[k]; i = j; }
        }
        private int minX, maxX, minZ, maxZ, reach, phase, pi; private BoundingBox clip; private Ground.Blend trees;
        static final int PIECE = 8;
        void lay() {
            reach = half + 2 + SKIRT; minX = Integer.MAX_VALUE; maxX = Integer.MIN_VALUE; minZ = minX; maxZ = maxX;
            for (int[] q : path) { minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minZ = Math.min(minZ, q[1]); maxZ = Math.max(maxZ, q[1]); }
            minX -= reach; maxX += reach; minZ -= reach; maxZ += reach;
            STEPS.add(this::advance);
        }
        boolean advance(long deadline) {
            if (phase == 0) {
                if (!net.indcomplex.core.ChunkGate.ready(lv, minX - 8, minZ - 8, maxX + 8, maxZ + 8)) { why = "road waits for chunks " + minX + "," + minZ + ".." + maxX + "," + maxZ; return false; }
                profile();
                clip = new BoundingBox(minX - 8, lv.getMinBuildHeight(), minZ - 8, maxX + 8, lv.getMaxBuildHeight() - 1, maxZ + 8);
                trees = new Ground.Blend(lv, clip, y0);
                phase = 1;
            }
            while (pi < path.size()) { layPiece(pi, Math.min(path.size(), pi + PIECE)); pi += PIECE; if (System.nanoTime() > deadline) break; }
            return pi >= path.size();
        }
        void layPiece(int pa, int pb) {
            int step = avenue ? 6 : 7;
            Map<Long, int[]> near = new HashMap<>();       // column -> {distance², path index}
            for (int i = Math.max(0, pa - reach); i < Math.min(path.size(), pb + reach); i++) {
                int[] q = path.get(i);
                for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
                    int d2 = dx * dx + dz * dz; if (d2 > reach * reach) continue;
                    long k = BlockPos.asLong(q[0] + dx, 0, q[1] + dz); int[] o = near.get(k);
                    if (o == null) near.put(k, new int[]{d2, i}); else if (d2 < o[0]) { o[0] = d2; o[1] = i; }
                }
            }
            near.values().removeIf(o -> o[1] < pa || o[1] >= pb);   // each column belongs to the piece that holds its nearest path point
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            List<Map.Entry<Long, int[]>> cols = new ArrayList<>(near.entrySet());
            Map<Long, Integer> tops = new HashMap<>();
            for (var e : cols) {
                int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey()), i = e.getValue()[1]; double d = Math.sqrt(e.getValue()[0]);
                int yr = y[i]; int[] g = ground(x, z);
                boolean deck = d <= half + 2.5;
                if (!deck && !Ground.Blend.natural(lv.getBlockState(p.set(x, g[0], z)))) continue;     // somebody's building
                if (!deck && (bridge[i] || g[1] == 1)) continue;
                if (deck) {
                    trees.clearTrees(x, z, g[0]);
                    for (int k = yr + 1; k <= yr + 9; k++) if (!lv.getBlockState(p.set(x, k, z)).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    BlockState top = d <= half + 0.5 ? surface(i, d, x, z) : d <= half + 1.5 ? Blocks.SMOOTH_STONE.defaultBlockState() : bridge[i] ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
                    if (bridge[i]) {
                        lv.setBlock(p.set(x, yr, z), top, 2); lv.setBlock(p.set(x, yr - 1, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                        if (d > half + 1.5) lv.setBlock(p.set(x, yr + 1, z), Blocks.STONE_BRICK_WALL.defaultBlockState(), 3);
                        if (i % 10 == 5 && d <= half + 0.5 && d >= half - 1.5) for (int k = yr - 2; k > g[0]; k--) lv.setBlock(p.set(x, k, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                    } else {
                        lv.setBlock(p.set(x, yr, z), top, 2);
                        for (int k = yr - 1; k > yr - 4 || k > g[0]; k--) if (!solid(lv.getBlockState(p.set(x, k, z)))) lv.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
                    }
                } else {
                    int off = (int) Math.floor((d - half - 2) / 2.5), lo = yr - off, hi = yr + off;
                    int t = Math.max(lo, Math.min(hi, g[0]));
                    if (t == g[0] || t < sea - 1 && t < g[0]) { tops.put(e.getKey(), g[0]); continue; }
                    tops.put(e.getKey(), t);
                    trees.clearTrees(x, z, g[0]);
                    BlockState skin = lv.getBlockState(p.set(x, g[0], z)); if (!skin.is(BlockTags.SAND)) skin = Blocks.GRASS_BLOCK.defaultBlockState();
                    if (t > g[0]) { for (int k = g[0]; k < t; k++) lv.setBlock(p.set(x, k, z), Blocks.DIRT.defaultBlockState(), 2); }
                    else for (int k = t + 1; k <= g[0] + 2; k++) if (!lv.getBlockState(p.set(x, k, z)).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    lv.setBlock(p.set(x, t, z), skin, 2);
                }
            }
            // terrace risers: where one skirt column stands higher than its neighbour, show green (moss) instead of a dirt stripe
            for (var e : tops.entrySet()) {
                int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey()), ty = e.getValue(), low = ty;
                for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { Integer o = tops.get(BlockPos.asLong(x + dd[0], 0, z + dd[1])); if (o != null) low = Math.min(low, o); }
                for (int k = ty - 1; k >= Math.max(low + 1, ty - 4); k--) { BlockState b = lv.getBlockState(p.set(x, k, z)); if (b.is(Blocks.DIRT) || b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.COARSE_DIRT)) lv.setBlock(p, Blocks.MOSS_BLOCK.defaultBlockState(), 2); }
            }
            // half steps where the road climbs, so nobody has to jump
            BlockState half1 = (avenue ? Blocks.POLISHED_ANDESITE_SLAB : Blocks.DEEPSLATE_TILE_SLAB).defaultBlockState();
            for (var e : cols) {
                int i = e.getValue()[1]; if (Math.sqrt(e.getValue()[0]) > half + 1.5) continue;
                if (i > 0 && y[i - 1] == y[i] + 1 || i < y.length - 1 && y[i + 1] == y[i] + 1) lv.setBlock(p.set(BlockPos.getX(e.getKey()), y[i] + 1, BlockPos.getZ(e.getKey())), half1, 2);
            }
            // lamps, left and right in turn
            for (int i = pa; i < pb; i++) {
                if (i < step / 2 || (i - step / 2) % step != 0 || i >= path.size() - 2) continue;
                int k = (i - step / 2) / step;
                int side = (k & 1) == 0 ? -1 : 1;
                int[] q = path.get(i); int x = q[0] - q[3] * side * (half + 2), z = q[1] + q[2] * side * (half + 2);
                int b = y[i] + (bridge[i] ? 1 : 0);
                for (int h = 1; h <= 7; h++) lv.setBlock(p.set(x, b + h, z), Blocks.AIR.defaultBlockState(), 2);
                Kit.street((pp, st) -> lv.setBlock(pp, st, 2), new BlockPos(x, b + 1, z));
            }
        }
        BlockState surface(int i, double d, int x, int z) {
            if (avenue) { int h = (x * 73856093) ^ (z * 19349663); h = (h ^ (h >>> 13)) & 7; return (d > half - 0.5 ? Blocks.STONE_BRICKS : h < 3 ? Blocks.POLISHED_ANDESITE : h < 5 ? Blocks.ANDESITE : h < 7 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState(); }
            return (d < 0.5 && i % 4 < 2 ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE).defaultBlockState();
        }
    }
}
