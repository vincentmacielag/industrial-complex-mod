/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.living.town;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.GroundMend;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.indcomplex.military.MilData;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.TownData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class TownFix {
    private TownFix() {}

    public static final String LANE = "townrepair";
    private static final int LEAVES = 1, LAMPS = 2, LAUNDRY = 4, JUNGLE = 8;
    private static final long BUDGET_NS = 6_000_000L;

    /** An area: box and what to look for in it. */
    private record Area(int x0, int z0, int x1, int z1, int what) {}
    /** A jungle town: the box to clear and the inner square (the town itself) left as it is (none when r < 0). */
    private record Town(String name, int x0, int z0, int x1, int z1, int cx, int cz, int r) {}

    private static final class Run {
        boolean dry;
        final LinkedHashMap<Long, Integer> chunks = new LinkedHashMap<>();
        final List<Town> towns = new ArrayList<>();
        final Deque<Town> jungle = new ArrayDeque<>();
        final Deque<NationMap.Site> posts = new ArrayDeque<>();
        int total, done, waited, leaves, lamps, washing, unsure, logs, missing, skipped;
        boolean listed;
    }

    private static Run run;
    private static final LinkedHashSet<Long> after = new LinkedHashSet<>();   // chunks to sweep for leaves after a clearing
    private static int afterWait;
    private static String last = "no run since the server started";
    private static ServerLevel world;

    static void init() {
        NeoForge.EVENT_BUS.addListener(TownFix::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { run = null; after.clear(); world = null; });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("townfix")
                .requires(c -> c.hasPermission(2))
                .then(Commands.literal("count").executes(c -> start(c.getSource(), true)))
                .then(Commands.literal("run").executes(c -> start(c.getSource(), false)))
                .then(Commands.literal("stop").executes(c -> stop(c.getSource())))
                .then(Commands.literal("status").executes(c -> say(c.getSource(), status()))))));
        check();
    }

    private static int say(CommandSourceStack s, String text) {
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    /** Everything the repair still has to do is dropped; an outpost already being built is finished. */
    private static int stop(CommandSourceStack src) {
        run = null;
        after.clear();
        Wild.cancel("townfix ");
        net.indcomplex.military.Mil.dropRepairs(src.getServer().overworld());
        return say(src, "town repair: stopped");
    }

    private static String status() {
        Run r = run;
        return r == null ? "town repair: " + last : "town repair: " + (r.dry ? "counting, " : "") + r.done + "/" + r.total + " chunks, " + r.jungle.size() + " jungle towns and "
                + r.posts.size() + " outposts to go";
    }

    public static void leaves(int x0, int z0, int x1, int z1) {
        if (!Lanes.on(LANE)) return;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) after.add(ChunkPos.asLong(cx, cz));
    }

    private static int start(CommandSourceStack src, boolean dry) {
        if (!Lanes.on(LANE)) return say(src, "town repair is switched off");
        if (run != null) return say(src, status());
        ServerLevel lv = src.getServer().overworld();
        world = lv;
        Run r = new Run();
        r.dry = dry;
        list(lv, r);
        r.total = r.chunks.size();
        run = r;
        return say(src, "town repair: " + (dry ? "counting " : "started, ") + r.total + " chunks, " + r.towns.size() + " jungle towns, " + r.missing + " outposts missing");
    }

    private static void add(Run r, int x0, int z0, int x1, int z1, int what) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) r.chunks.merge(ChunkPos.asLong(cx, cz), what, (a, b) -> a | b);
    }

    private static void jungle(Run r, Town t) {
        r.towns.add(t);
        if (!r.dry) r.jungle.add(t);
        add(r, t.x0(), t.z0(), t.x1(), t.z1(), JUNGLE | LEAVES);
    }

    private static void list(ServerLevel lv, Run r) {
        LivingTowns.State st = LivingTowns.State.of(lv.getServer());
        for (LivingTowns.Place pl : LivingTowns.places()) {
            var tag = st.data.getCompound(pl.key());
            for (int n = 0; n < pl.towns().size(); n++) {
                if (!tag.contains("h" + n)) continue;
                LivingTowns.Town t = pl.towns().get(n);
                add(r, t.x() - 64, t.z() - 64, t.x() + 64, t.z() + 64, LEAVES | LAMPS | LAUNDRY);
                int q = LivingTowns.JUNGLE_R;
                if (LivingTowns.jungle(lv, t.x(), t.z())) jungle(r, new Town(pl.id() + " town " + n, t.x() - q, t.z() - q, t.x() + q, t.z() + q, t.x(), t.z(), -1));
            }
        }
        Set<String> built = MapState.get(lv).built;
        if (NationMap.mapMode) {
            for (NationMap.Site s : NationMap.get().sites) {
                if (!List.of("town", "hamlet", "colony", "capital", "city", "insurgent_city", "insurgent_village").contains(s.kind()) || !built.contains(s.id())) continue;
                int q = s.kind().equals("capital") || s.kind().equals("city") || s.kind().equals("insurgent_city") ? 128 : s.kind().equals("colony") ? 72 : s.kind().equals("hamlet") ? 36 : 56;
                add(r, s.x() - q, s.z() - q, s.x() + q, s.z() + q, LEAVES | LAMPS | LAUNDRY);
                if (LivingTowns.jungle(lv, s.x(), s.z())) jungle(r, new Town(s.id(), s.x() - q - 28, s.z() - q - 28, s.x() + q + 28, s.z() + q + 28, s.x(), s.z(), q));
            }
            for (NationMap.Line road : NationMap.get().roads) {
                if (!built.contains(road.id())) continue;
                int[][] p = road.pts();
                for (int i = 0; i + 1 < p.length; i++) {
                    int n = Math.max(1, (int) Math.hypot(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1]) / 8);
                    for (int k = 0; k <= n; k++) {
                        int x = p[i][0] + (p[i + 1][0] - p[i][0]) * k / n, z = p[i][1] + (p[i + 1][1] - p[i][1]) * k / n;
                        add(r, x - 12, z - 12, x + 12, z + 12, LEAVES);
                    }
                }
            }
        }
        for (int[] b : TownData.get(lv).boxes) add(r, b[0], b[1], b[2], b[3], LEAVES | LAMPS | LAUNDRY);
        for (MilData.Site s : MilData.get(lv).sites) add(r, s.center.getX() - 48, s.center.getZ() - 48, s.center.getX() + 48, s.center.getZ() + 48, LEAVES);
        for (BlockPos p : net.indcomplex.desert.Desert.sitePositions(lv)) add(r, p.getX() - 100, p.getZ() - 100, p.getX() + 100, p.getZ() + 100, LEAVES | LAUNDRY);
        for (var e : net.indcomplex.regions.RegData.get(lv).places) if (e.id().equals("sandreach_bazaar")) add(r, e.x() - 64, e.z() - 64, e.x() + 64, e.z() + 64, LEAVES | LAUNDRY);
        List<NationMap.Site> posts = net.indcomplex.military.Mil.missingOutposts(lv);
        r.missing = posts.size();
        for (NationMap.Site s : posts) {
            BlockPos at = net.indcomplex.military.Mil.spotFor(s);
            IndComplex.LOG.info("townfix: outpost of {} missing at {} {}", s.id(), at.getX(), at.getZ());
            if (!r.dry) r.posts.add(s);
        }
    }

    private static void tick(ServerTickEvent.Post e) {
        if (!Lanes.on(LANE)) return;
        ServerLevel lv = e.getServer().overworld();
        if (run == null) {
            if (after.isEmpty()) return;
            Iterator<Long> it = after.iterator();
            long key = it.next();
            if (!ready(lv, key)) { if (++afterWait > 600) { it.remove(); afterWait = 0; } return; }
            afterWait = 0;
            it.remove();
            Run r = new Run();
            chunk(lv, r, new ChunkPos(key), LEAVES);
            if (r.leaves > 0) IndComplex.LOG.info("townfix: {} hanging leaves removed at {} {}", r.leaves, new ChunkPos(key).getMinBlockX(), new ChunkPos(key).getMinBlockZ());
            return;
        }
        Run r = run;
        if (world != lv) { run = null; return; }
        if (!r.jungle.isEmpty()) {
            if (!Lanes.on(Wild.LANE)) { r.jungle.clear(); return; }
            if (Wild.busy(lv)) return;
            Town t = r.jungle.poll();
            Wild.start(lv, "townfix " + t.name(), t.x0(), t.z0(), t.x1(), t.z1(), q -> LivingTowns.offLimits(new int[]{q.getX(), q.getZ(), q.getX(), q.getZ()})
                    || GroundMend.nearNever(q.getX(), q.getZ()) || t.r() >= 0 && Math.abs(q.getX() - t.cx()) <= t.r() && Math.abs(q.getZ() - t.cz()) <= t.r(), () -> {});
            return;
        }
        if (Wild.busy(lv)) return;
        if (!r.chunks.isEmpty()) {
            int ahead = 0;   // ask for the next few early: one at a time was 20 chunks a second
            for (long key : r.chunks.keySet()) { ready(lv, key); if (++ahead >= 4) break; }
            long end = System.nanoTime() + BUDGET_NS;
            int now = 0;   // at most two chunks a tick, so loading and lighting keep up
            do {
                var first = r.chunks.entrySet().iterator().next();
                long key = first.getKey();
                if (!ready(lv, key)) {
                    if (++r.waited < 1200) return;
                    r.skipped++;
                    IndComplex.LOG.info("townfix: chunk {} {} did not load, left as it is", ChunkPos.getX(key), ChunkPos.getZ(key));
                } else chunk(lv, r, new ChunkPos(key), first.getValue());
                r.waited = 0;
                r.chunks.remove(key);
                if (++r.done % 500 == 0) IndComplex.LOG.info("townfix: {}", status());
            } while (++now < 2 && !r.chunks.isEmpty() && System.nanoTime() < end);
            return;
        }
        if (net.indcomplex.military.Mil.working()) return;
        NationMap.Site s = r.posts.peek();
        if (s != null) {
            if (!ChunkGate.ready(lv, s.x() - 180, s.z() - 180, s.x() + 180, s.z() + 180) && ++r.waited < 2400) return;
            r.waited = 0;
            r.posts.poll();
            net.indcomplex.military.Mil.repairOutpost(lv, s);
            return;
        }
        last = (r.dry ? "counted" : "done") + ": " + r.leaves + " hanging leaves, " + r.lamps + " fences against lamps, " + r.washing + " floating washing (" + r.unsure
                + " unsure, left), " + r.logs + " logs beside jungle towns, " + r.missing + " outposts were missing, " + r.skipped + " chunks not loaded, " + r.total + " chunks";
        IndComplex.LOG.info("townfix: {}", last);
        run = null;
    }

    /** Our own short ticket: a sweep passes thousands of chunks, and holding each for a minute ran the server out of memory. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indcomplex_townfix", java.util.Comparator.comparingLong(ChunkPos::toLong), 100);

    private static boolean ready(ServerLevel lv, long key) {
        var cs = lv.getChunkSource();
        boolean all = true;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            ChunkPos p = new ChunkPos(ChunkPos.getX(key) + dx, ChunkPos.getZ(key) + dz);
            cs.addRegionTicket(TICKET, p, 0, p);
            if (cs.getChunkNow(p.x, p.z) == null) all = false;
        }
        return all;
    }

    /** Claimed land and the fixed plots; the towns themselves (planned and reserved land) are what gets repaired. */
    private static boolean theirLand(ServerLevel lv, int x, int z) {
        return LivingTowns.offFixed(x, z) || GroundMend.nearNever(x, z) || Wild.theirs(lv, x, z);
    }

    private static void chunk(ServerLevel lv, Run r, ChunkPos c, int what) {
        Wild.refresh(lv);
        int x0 = c.getMinBlockX(), z0 = c.getMinBlockZ();
        boolean[] free = new boolean[256];
        for (int i = 0; i < 256; i++) free[i] = !theirLand(lv, x0 + (i & 15), z0 + (i >> 4));
        PlayerThings keep = (what & (LAMPS | LAUNDRY)) == 0 ? null : PlayerThings.find(lv, new BoundingBox(x0 - 1, lv.getMinBuildHeight(), z0 - 1, x0 + 16, lv.getMaxBuildHeight() - 1, z0 + 16));
        if ((what & LEAVES) != 0) hanging(lv, r, x0, z0, free);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if ((what & (LAMPS | LAUNDRY | JUNGLE)) == 0) return;
        for (int i = 0; i < 256; i++) {
            if (!free[i]) continue;
            int x = x0 + (i & 15), z = z0 + (i >> 4);
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int y = top; y > top - 40 && y > lv.getMinBuildHeight() + 3; y--) {
                BlockState s = lv.getBlockState(p.set(x, y, z));
                if (s.isAir()) continue;
                if ((what & JUNGLE) != 0 && s.is(BlockTags.OVERWORLD_NATURAL_LOGS)) r.logs++;
                if ((what & LAMPS) != 0 && s.getBlock() instanceof FenceBlock && Builder.lampFoot(lv, p)) lamp(lv, r, p.immutable(), keep);
                if ((what & LAUNDRY) != 0 && s.is(BlockTags.WOOL)) washing(lv, r, p.immutable(), s, keep);
            }
        }
    }

    /** Natural leaves no log holds any more (the game's own rule: more than 6 leaves from a log). Placed leaves stay. */
    private static void hanging(ServerLevel lv, Run r, int x0, int z0, boolean[] free) {
        final int M = 7, W = 16 + 2 * M;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            lo = Math.min(lo, top); hi = Math.max(hi, top);
        }
        lo = Math.max(lv.getMinBuildHeight(), lo - 40);
        hi = Math.min(lv.getMaxBuildHeight() - 1, hi + 1);
        int H = hi - lo + 1;
        byte[] cell = new byte[W * W * H];   // 1 natural leaf, 2 placed leaf, 3 log
        ArrayDeque<int[]> q = new ArrayDeque<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int a = 0; a < W; a++) for (int b = 0; b < W; b++) for (int h = 0; h < H; h++) {
            BlockState s = lv.getBlockState(p.set(x0 - M + a, lo + h, z0 - M + b));
            if (s.isAir()) continue;
            int i = (a * W + b) * H + h;
            if (s.getBlock() instanceof LeavesBlock) {
                boolean placed = s.getValue(LeavesBlock.PERSISTENT);
                cell[i] = (byte) (placed ? 2 : 1);
                any |= !placed;
            } else if (s.is(BlockTags.LOGS)) { cell[i] = 3; q.add(new int[]{a, b, h, 0}); }
        }
        if (!any) return;
        boolean[] held = new boolean[cell.length];
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (c[3] >= 6) continue;
            for (Direction d : Direction.values()) {
                int a = c[0] + d.getStepX(), b = c[1] + d.getStepZ(), h = c[2] + d.getStepY();
                if (a < 0 || b < 0 || h < 0 || a >= W || b >= W || h >= H) continue;
                int i = (a * W + b) * H + h;
                if (held[i] || cell[i] != 1 && cell[i] != 2) continue;
                held[i] = true;
                q.add(new int[]{a, b, h, c[3] + 1});
            }
        }
        // the lowest layers may hang from a log under the window, unless the window reaches the bottom of the world
        for (int a = M; a < M + 16; a++) for (int b = M; b < M + 16; b++) {
            if (!free[(b - M) * 16 + a - M]) continue;
            for (int h = 7; h < H; h++) {
                int i = (a * W + b) * H + h;
                if (cell[i] != 1 || held[i]) continue;
                r.leaves++;
                if (!r.dry) lv.setBlock(p.set(x0 - M + a, lo + h, z0 - M + b), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
    }

    private static final Set<Block> WALKS = Set.of(Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_STONE, Blocks.QUARTZ_BLOCK,
            Blocks.MANGROVE_PLANKS, Blocks.MUD_BRICKS, Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.GRAVEL, Blocks.GRAY_CONCRETE, Blocks.CUT_RED_SANDSTONE,
            Blocks.SMOOTH_RED_SANDSTONE, Blocks.JUNGLE_PLANKS, Blocks.MOSSY_COBBLESTONE, Blocks.YELLOW_CONCRETE);

    /** A street lamp (on a pavement block): the fence posts that joined it go. Only single posts of a yard fence, never a column. */
    private static void lamp(ServerLevel lv, Run r, BlockPos foot, PlayerThings keep) {
        if (!WALKS.contains(lv.getBlockState(foot.below()).getBlock()) || keep.keeps(foot)) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = foot.relative(d);
            if (!(lv.getBlockState(n).getBlock() instanceof FenceBlock) || lv.getBlockState(n.above()).getBlock() instanceof FenceBlock
                    || lv.getBlockState(n.below()).getBlock() instanceof FenceBlock || theirLand(lv, n.getX(), n.getZ()) || keep.keeps(n)) continue;
            r.lamps++;
            if (r.dry) continue;
            BlockState top = lv.getBlockState(n.above());
            if (top.is(Blocks.LANTERN) && !top.getValue(LanternBlock.HANGING)) lv.setBlock(n.above(), Blocks.AIR.defaultBlockState(), 3);
            lv.setBlock(n, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static final Set<Block> BLUE = Set.of(Blocks.BLUE_WOOL, Blocks.WHITE_WOOL, Blocks.LIGHT_BLUE_WOOL);

    /** The two washing lines that hung in the air: desert sheets under a chain (let them down to the roof), and the
     *  bazaar's bare row of wool (make the gap pieces the rail they should be). */
    private static void washing(ServerLevel lv, Run r, BlockPos at, BlockState s, PlayerThings keep) {
        BlockState below = lv.getBlockState(at.below());
        if (below.getBlock() instanceof FenceBlock && lv.getBlockState(at.below(2)).is(below.getBlock())) { bunting(lv, r, at, below.getBlock(), keep); return; }
        if (!below.isAir() || keep.keeps(at) || theirLand(lv, at.getX(), at.getZ())) return;
        BlockState up = lv.getBlockState(at.above()), under = lv.getBlockState(at.below(2));
        if (up.is(Blocks.CHAIN) && up.getValue(ChainBlock.AXIS).isHorizontal() && strung(lv, at.above(), up.getValue(ChainBlock.AXIS))) {
            if (under.isAir()) { r.unsure++; IndComplex.LOG.info("townfix: washing at {} has no roof under it, left", at.toShortString()); return; }
            r.washing++;
            if (!r.dry) lv.setBlock(at.below(), s, 3);
            return;
        }
        if (!BLUE.contains(s.getBlock()) || !under.is(Blocks.SMOOTH_SANDSTONE)) return;
        for (Direction d : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            BlockState a = lv.getBlockState(at.relative(d)), b = lv.getBlockState(at.relative(d.getOpposite()));
            if (line(a) && line(b)) {
                r.washing++;
                if (!r.dry) lv.setBlock(at, Block.updateFromNeighbourShapes(Blocks.JUNGLE_FENCE.defaultBlockState(), lv, at), 3);
                return;
            }
        }
    }

    /** A washing line of ours: the chain runs from a fence post to a fence post. */
    private static boolean strung(ServerLevel lv, BlockPos at, Direction.Axis axis) {
        for (int way : new int[]{-1, 1}) {
            BlockPos p = at;
            for (int k = 0; k < 24 && lv.getBlockState(p).is(Blocks.CHAIN); k++) p = p.relative(axis, way);
            if (!(lv.getBlockState(p).getBlock() instanceof FenceBlock)) return false;
        }
        return true;
    }

    /** The city roofs: two posts two high and every other wool one above them with nothing between. A line of the posts' fence holds it. */
    private static void bunting(ServerLevel lv, Run r, BlockPos post, Block fence, PlayerThings keep) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            List<BlockPos> gaps = new ArrayList<>();
            for (int k = 1; k <= 24; k++) {
                BlockPos p = post.relative(d, k);
                BlockState s = lv.getBlockState(p), under = lv.getBlockState(p.below());
                if (!lv.getBlockState(p.above()).isAir()) break;
                boolean end = under.is(fence) && lv.getBlockState(p.below(2)).is(fence);
                if (!end && !under.isAir()) break;
                if (k % 2 == 0) { if (!s.is(BlockTags.WOOL)) break; }
                else if (s.isAir()) gaps.add(p); else break;
                if (!end) continue;
                // counted from one end only when both posts carry wool
                if (gaps.isEmpty() || k % 2 == 0 && (d == Direction.WEST || d == Direction.NORTH)) break;
                for (BlockPos g : gaps) if (keep.keeps(g) || theirLand(lv, g.getX(), g.getZ())) return;
                r.washing++;
                if (!r.dry) {
                    for (BlockPos g : gaps) lv.setBlock(g, Block.updateFromNeighbourShapes(fence.defaultBlockState(), lv, g), 3);
                }
                return;
            }
        }
    }

    private static boolean line(BlockState s) { return BLUE.contains(s.getBlock()) || s.is(Blocks.JUNGLE_FENCE); }

    // ------------------------------------------------------------------ /indc check townfix
    private static void check() {
        Checks.add("townfix", r -> {
            ServerLevel lv = r.server.overworld();
            BlockPos sp = lv.getSharedSpawnPos();
            BlockPos o = new BlockPos(sp.getX(), lv.getMaxBuildHeight() - 24, sp.getZ());
            for (BlockPos p : BlockPos.betweenClosed(o.offset(-7, -2, -7), o.offset(7, 6, 7)))
                if (!lv.getBlockState(p).isAir()) { r.check("test space above spawn is empty", false, lv.getBlockState(p) + " at " + p.toShortString()); r.done(); return; }
            BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) lv.setBlock(o.offset(x, -1, z), grass, 2);
            BlockState melon = Blocks.MELON.defaultBlockState();
            lv.setBlock(o, melon, 2);
            r.check("a lone melon on grass can be the jungle's", Builder.lonelyMelon(lv, o, melon));
            lv.setBlock(o.offset(2, 0, 0), Blocks.OAK_PLANKS.defaultBlockState(), 2);
            r.check("a melon beside something built stays somebody's", !Builder.lonelyMelon(lv, o, melon));
            lv.setBlock(o.offset(2, 0, 0), air, 2);
            lv.setBlock(o.offset(4, -1, 0), Blocks.FARMLAND.defaultBlockState(), 2);
            r.check("a melon by farmland stays somebody's", !Builder.lonelyMelon(lv, o, melon));
            lv.setBlock(o.offset(4, -1, 0), grass, 2);
            BlockState ore = Objects.requireNonNull(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "bauxite_ore"))).defaultBlockState();
            lv.setBlock(o, ore, 2);
            r.check("an ore block set down on the ground stays somebody's", !Builder.natureOre(lv, o, ore));
            for (Direction d : Direction.Plane.HORIZONTAL) lv.setBlock(o.relative(d), grass, 2);
            r.check("the mod's ore in the ground counts as ground", Builder.natureOre(lv, o, ore));
            for (Direction d : Direction.Plane.HORIZONTAL) lv.setBlock(o.relative(d), air, 2);
            lv.setBlock(o, air, 2);
            BlockState post = Blocks.OAK_FENCE.defaultBlockState();
            for (int y = 0; y < 3; y++) lv.setBlock(o.above(y), post, 2);
            lv.setBlock(o.above(3), Blocks.LANTERN.defaultBlockState(), 2);
            r.check("no fence is put against a street lamp", Builder.besideLamp(lv, o.east()) && !Builder.besideLamp(lv, o.east(2)));
            for (int y = 3; y >= 0; y--) lv.setBlock(o.above(y), air, 2);
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) lv.setBlock(o.offset(x, -1, z), air, 2);
            r.done();
        });
    }
}
