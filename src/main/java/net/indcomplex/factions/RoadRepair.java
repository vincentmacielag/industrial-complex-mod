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
import net.indcomplex.core.ChunkGate;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.map.NationMap;
import net.indcomplex.rail.RailBlocks;
import net.indcomplex.rail.RailNet;
import net.indcomplex.traffic.RoadNet;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class RoadRepair {
    private RoadRepair() {}

    private static final String[] HIGHWAYS = {"cap_hw_west", "cap_ring_n", "cap_ring", "cap_spur_n", "cap_spur_w", "mw_verdant_mine", "lr_road_717", "link_sea_drydock"};
    private static final String SPUR = "link_sea_drydock";
    private static final String[] MAP_ROADS = {"road_207", "road_208"};   // Sunreach's capital: to the estate and on to the base
    private static final int WAIT = 20 * 180;

    private record Step(String name, Set<Long> chunks, BooleanSupplier run) {}
    private static final ArrayDeque<Step> QUEUE = new ArrayDeque<>();
    /** Never saved with the world and gone 5 s after the last call: a stop or crash in the middle of a run leaves nothing loaded. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indc_roads039", Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final Map<String, Integer> COUNT = new LinkedHashMap<>();
    private static int age;
    private static String state = "not started";

    private static void count(String k, int n) { COUNT.merge(k, n, Integer::sum); }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcmap").requires(s -> s.hasPermission(2))
                .then(Commands.literal("roads039")
                        .executes(c -> { String t = start(c.getSource().getServer().overworld()); c.getSource().sendSuccess(() -> Component.literal(t), false); return 1; })
                        .then(Commands.literal("status").executes(c -> { c.getSource().sendSuccess(() -> Component.literal(status()), false); return 1; }))));
    }

    private static String status() { return "roads039: " + state + ", " + QUEUE.size() + " steps left, " + COUNT; }

    private static String start(ServerLevel ow) {
        if (!NationMap.active(ow)) return "This world was not made with the Nations Map preset.";
        if (!QUEUE.isEmpty()) return status();
        COUNT.clear();
        for (String id : HIGHWAYS) for (NationMap.Line l : LivingRoads.lines()) if (l.id().equals(id)) highway(ow, l);
        for (String id : MAP_ROADS) mapRoad(ow, id);
        district(ow);
        QUEUE.add(new Step("crossings", Set.of(), () -> { crossings(ow); return true; }));   // after the roads above stand
        state = "running";
        return status();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (QUEUE.isEmpty() || e.getServer().getTickCount() % 2 != 0) return;
        ServerLevel ow = e.getServer().overworld();
        Step s = QUEUE.peek();
        boolean ready = true;
        for (long c : s.chunks) {
            ChunkPos p = new ChunkPos(c);
            ow.getChunkSource().addRegionTicket(TICKET, p, 2, p);   // 2 = as far as a forced chunk reaches, so edge updates load nothing
            ready &= ChunkGate.hasChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c));
        }
        boolean done = false;
        try { done = ready && s.run.getAsBoolean(); }
        catch (Exception ex) { IndComplex.LOG.error("roads039: {} failed, skipped", s.name, ex); count("failed", 1); done = true; }
        if (!done && ++age < WAIT) return;
        if (!done) { IndComplex.LOG.warn("roads039: {} not finished in time, skipped", s.name); count("skipped", 1); }
        QUEUE.poll();
        age = 0;
        if (QUEUE.isEmpty()) { state = "done"; IndComplex.LOG.info(status()); }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { QUEUE.clear(); COUNT.clear(); age = 0; state = "not started"; }

    private static void addChunks(Set<Long> out, int x, int z, int m) {
        for (int cx = (x - m) >> 4; cx <= (x + m) >> 4; cx++) for (int cz = (z - m) >> 4; cz <= (z + m) >> 4; cz++) out.add(ChunkPos.asLong(cx, cz));
    }

    /** Points one block apart along a line. */
    private static List<int[]> walk(int[][] p) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < p.length; i++) {
            int n = Math.max(1, (int) Math.ceil(Math.hypot(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1])));
            for (int k = 0; k <= n; k++) out.add(new int[]{(int) Math.round(p[i][0] + (p[i + 1][0] - p[i][0]) * k / (double) n), (int) Math.round(p[i][1] + (p[i + 1][1] - p[i][1]) * k / (double) n)});
        }
        return out;
    }

    private static void highway(ServerLevel ow, NationMap.Line l) {
        Set<Long> all = new java.util.LinkedHashSet<>();
        for (int[] p : walk(l.pts())) addChunks(all, p[0], p[1], 9);
        for (long c : all) QUEUE.add(new Step(l.id(), Set.of(c), () -> {
            if (l.id().equals(SPUR)) gate(ow, ChunkPos.getX(c), ChunkPos.getZ(c));
            count(Boolean.TRUE.equals(LivingRoads.buildNow(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) ? "highway chunks whole" : "highway chunks with columns left", 1);
            return true;
        }));
        if (l.id().equals(SPUR)) QUEUE.add(new Step("truck line " + SPUR, Set.of(), () -> {
            List<int[]> pts = new ArrayList<>();
            for (int[] p : walk(l.pts())) pts.add(new int[]{p[0], p[1], LivingRoads.levelAt(p[0], p[1]) / 2});
            int[] mid = pts.get(pts.size() / 2);
            RoadNet.Hit hit = RoadNet.get(ow).nearest(mid[0], mid[1], 4);
            if (hit == null) { RoadNet.captureStreet(ow, "valemont", "shipyard road", pts, 9); count("truck lines added", 1); }
            return true;
        }));
    }

    /** The yard's own perimeter fence across the new road. Nothing on owned land. */
    private static void gate(ServerLevel ow, int cx, int cz) {
        PlayerThings keep = PlayerThings.find(ow, new BoundingBox(cx << 4, ow.getMinBuildHeight(), cz << 4, (cx << 4) + 15, ow.getMaxBuildHeight() - 1, (cz << 4) + 15));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            if (!LivingRoads.covers(x, z)) continue;
            int lev = LivingRoads.levelAt(x, z) / 2;
            for (int y = lev - 2; lev > 0 && y <= lev + 3; y++)
                if (ow.getBlockState(m.set(x, y, z)).is(Blocks.SPRUCE_FENCE) && !keep.keeps(m)) { ow.setBlock(m, Blocks.AIR.defaultBlockState(), 3); count("fence blocks opened", 1); }
        }
    }

    private static boolean built(ServerLevel ow, List<int[]> line) {
        for (List<int[]> b : MapSites.builtRoadLines(ow))
            if (Arrays.equals(b.get(0), line.get(0)) && Arrays.equals(b.get(b.size() - 1), line.get(line.size() - 1))) return true;
        return false;
    }

    private static void mapRoad(ServerLevel ow, String id) {
        List<int[]> line = MapSites.roadLine(ow, id);
        if (line == null || line.size() < 2 || built(ow, line)) return;
        Set<Long> need = new HashSet<>();
        for (int[] t : Roads.plan(ow, line)) addChunks(need, t[0], t[1], 12);
        boolean[] asked = {false};
        QUEUE.add(new Step(id, need, () -> {
            if (!asked[0]) { MapSites.force(id); asked[0] = true; return false; }
            if (!built(ow, line)) return false;
            count("map roads built", 1);
            return true;
        }));
    }

    // ---- Verdant capital's industrial park: the half built access road east goes, a short link north to the west highway comes ----
    private static final int DX0 = -6542, DX1 = -6534, DY = 67;

    private static boolean districtBlock(BlockState s) {
        return s.is(Blocks.GRAY_CONCRETE) || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.SMOOTH_STONE) || s.is(Blocks.POLISHED_ANDESITE);
    }
    private static boolean lampBlock(BlockState s) { return s.is(Blocks.POLISHED_BLACKSTONE_WALL) || s.is(Blocks.LANTERN); }

    private static void district(ServerLevel ow) {
        Set<Long> all = new java.util.LinkedHashSet<>();
        for (int x = DX0; x <= -6449; x += 8) addChunks(all, x, -1541, 8);
        for (long c : all) QUEUE.add(new Step("district road", Set.of(c), () -> { districtChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c)); return true; }));
    }

    private static void districtChunk(ServerLevel ow, int cx, int cz) {
        PlayerThings keep = PlayerThings.find(ow, new BoundingBox(cx << 4, ow.getMinBuildHeight(), cz << 4, (cx << 4) + 15, ow.getMaxBuildHeight() - 1, (cz << 4) + 15));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            boolean link = x >= DX0 && x <= DX1 && z >= -1547 && z <= -1534;
            boolean stub = !link && x > DX1 && x <= -6449 && z >= -1542 && z <= -1534;
            if (!link && !stub) continue;
            if (stub) {   // it runs down towards the shore: take the deck where it lies
                int y = DY + 1;
                while (y > DY - 4 && !districtBlock(ow.getBlockState(m.set(x, y, z)))) y--;
                if (y == DY - 4 || keep.keeps(m)) continue;
                ow.setBlock(m, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int up = y + 1; up <= y + 5; up++) if (lampBlock(ow.getBlockState(m.set(x, up, z)))) ow.setBlock(m, Blocks.AIR.defaultBlockState(), 3);
                count("stub columns removed", 1);
                continue;
            }
            if (keep.keeps(m.set(x, DY, z))) continue;
            BlockState at = ow.getBlockState(m);
            Block want = x == DX0 || x == DX1 ? Blocks.SMOOTH_STONE : x == -6538 && Math.floorMod(z, 6) < 3 ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
            boolean step = z == -1547;
            if (at.is(want) && (!step || ow.getBlockState(m.set(x, DY + 1, z)).is(Blocks.SMOOTH_STONE_SLAB))) continue;
            boolean mine = true;
            for (int y = DY; y <= DY + 5 && mine; y++) {
                BlockState s = ow.getBlockState(m.set(x, y, z));
                mine = !keep.keeps(m) && (PlayerThings.natural(s) || districtBlock(s) || lampBlock(s) || s.is(Blocks.SMOOTH_STONE_SLAB));
            }
            if (!mine) { count("link columns left", 1); continue; }
            for (int y = DY - 1; y > DY - 4 && ow.getBlockState(m.set(x, y, z)).canBeReplaced(); y--) ow.setBlock(m, Blocks.DIRT.defaultBlockState(), 2);
            ow.setBlock(m.set(x, DY, z), want.defaultBlockState(), 2);
            for (int y = DY + 1; y <= DY + 5; y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
            if (step) ow.setBlock(m.set(x, DY + 1, z), Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 2);   // half a step up to the highway
            count("link columns laid", 1);
        }
    }

    // ---- where a road meets a railway: a deck flush with the track bed ----

    /** Height of the walking surface on top of a block of ballast or road. */
    private static double surface(BlockState s, int y) {
        if (s.is(RailBlocks.BALLAST.get())) return y + s.getValue(RailBlocks.BallastBlock.LAYERS) / 8.0;
        return y + (s.is(Blocks.STONE_BRICK_SLAB) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.SPRUCE_SLAB) ? 0.5 : 1);
    }

    private static BlockPos top(ServerLevel lv, int x, int z) { return new BlockPos(x, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z); }

    /** Ballast on top of this column, within 1.3 blocks of the road's own heights lo..hi, becomes a plank deck of the same height.
     *  False when there is none: ballast far above the road is a viaduct and the road passes under it. */
    public static boolean deck(ServerLevel lv, int x, int z, double road) { return deck(lv, x, z, road, road); }

    private static boolean deck(ServerLevel lv, int x, int z, double lo, double hi) {
        BlockPos p = top(lv, x, z);
        BlockState s = lv.getBlockState(p);
        if (!s.is(RailBlocks.BALLAST.get())) return false;
        double h = surface(s, p.getY());
        if (h < lo - 1.3 || h > hi + 1.3) return false;
        lv.setBlock(p, s.getValue(RailBlocks.BallastBlock.LAYERS) > 4 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.DARK_OAK_SLAB.defaultBlockState(), 2);
        return true;
    }

    /** The road's height where it last stood clear of every track, going one way along it; NaN when that cannot be read. */
    private static double level(ServerLevel lv, List<int[]> tiles, int i, int step, Set<Long> bed) {
        for (int k = i + step, n = 0; k >= 0 && k < tiles.size() && n < REACH; k += step, n++) {
            int x = tiles.get(k)[0], z = tiles.get(k)[1];
            if (bed.contains(ChunkPos.asLong(x, z))) continue;
            if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4)) return Double.NaN;
            BlockPos p = top(lv, x, z);
            BlockState s = lv.getBlockState(p);
            if (Roads.roadish(s)) return surface(s, p.getY());
        }
        return Double.NaN;
    }

    /** Nothing hollow in the four blocks under the track bed (a viaduct is). */
    private static boolean grounded(ServerLevel lv, BlockPos p) {
        for (int d = 1; d <= 4; d++) if (lv.getBlockState(p.below(d)).canBeReplaced()) return false;
        return true;
    }

    private record Col(List<int[]> tiles, int i) {}
    private static final int REACH = 48;   // how far along a road its height is looked for, when it shares a corridor with a track

    private static void crossings(ServerLevel ow) {
        Set<Long> bed = new HashSet<>();   // columns within the ballast of a track
        for (RailNet.Line l : RailNet.get(ow).lines.values()) {
            if (l.track == null) continue;
            for (int i = 0; i < l.track.n; i++) {
                int x = (int) Math.floor(l.track.x[i]), z = (int) Math.floor(l.track.z[i]);
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) bed.add(ChunkPos.asLong(x + dx, z + dz));
            }
        }
        Map<Long, Map<Long, List<Col>>> byChunk = new HashMap<>();   // chunk -> column -> the road tiles that run over it
        for (List<int[]> line : MapSites.builtRoadLines(ow)) {
            List<int[]> tiles = Roads.plan(ow, line);
            for (int i = 0; i < tiles.size(); i++)
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    int x = tiles.get(i)[0] + dx, z = tiles.get(i)[1] + dz;
                    if (bed.contains(ChunkPos.asLong(x, z)))
                        byChunk.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), k -> new HashMap<>())
                                .computeIfAbsent(ChunkPos.asLong(x, z), k -> new ArrayList<>()).add(new Col(tiles, i));
                }
        }
        for (var e : byChunk.entrySet()) {
            int cx = ChunkPos.getX(e.getKey()), cz = ChunkPos.getZ(e.getKey());
            Set<Long> need = new HashSet<>();   // this chunk and the ones the road's height is read from
            need.add(e.getKey());
            for (List<Col> cols : e.getValue().values()) for (Col c : cols)
                for (int step : new int[]{-1, 1})
                    for (int k = c.i + step, n = 0; k >= 0 && k < c.tiles.size() && n < REACH; k += step, n++) {
                        int x = c.tiles.get(k)[0], z = c.tiles.get(k)[1];
                        if (bed.contains(ChunkPos.asLong(x, z))) continue;
                        for (int m = 0; m < 4 && k >= 0 && k < c.tiles.size(); m++, k += step) need.add(ChunkPos.asLong(c.tiles.get(k)[0] >> 4, c.tiles.get(k)[1] >> 4));
                        break;
                    }
            QUEUE.add(new Step("crossing " + (cx << 4) + " " + (cz << 4), need, () -> {
                PlayerThings keep = PlayerThings.find(ow, new BoundingBox(cx << 4, ow.getMinBuildHeight(), cz << 4, (cx << 4) + 15, ow.getMaxBuildHeight() - 1, (cz << 4) + 15));
                int left = 0;
                for (var col : e.getValue().entrySet()) {
                    int x = ChunkPos.getX(col.getKey()), z = ChunkPos.getZ(col.getKey());
                    BlockPos at = top(ow, x, z);
                    if (keep.keeps(at) || !ow.getBlockState(at).is(RailBlocks.BALLAST.get())) continue;
                    boolean done = false, read = false;
                    for (Col c : col.getValue()) {
                        double a = level(ow, c.tiles, c.i, -1, bed), b = level(ow, c.tiles, c.i, 1, bed);
                        if (Double.isNaN(a)) a = b;
                        if (Double.isNaN(b)) b = a;
                        if (Double.isNaN(a)) continue;
                        read = true;
                        if (deck(ow, x, z, Math.min(a, b), Math.max(a, b))) { done = true; break; }
                    }
                    // a long shared corridor shows no road height: a bed on solid ground has no road under it to block
                    if (!read && grounded(ow, at)) done = deck(ow, x, z, -1e9, 1e9);
                    if (done) count("deck columns", 1);
                    else left++;
                }
                if (left > 0) {
                    count("ballast columns left (not at road height, or unsure)", left);
                    IndComplex.LOG.info("roads039: crossing chunk at {} {}: {} ballast columns left as they are", cx << 4, cz << 4, left);
                }
                return true;
            }));
        }
    }
}
