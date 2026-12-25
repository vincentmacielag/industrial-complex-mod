/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class MineBuilder {
    private MineBuilder() {}

    // ---------------------------------------------------------------- scheduling
    private static int ticks;
    private static final ArrayDeque<Object[]> QUEUE = new ArrayDeque<>();

    public static void tick(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        MineSale.tick(s);
        try {
            if (++ticks % 20 == 0 && QUEUE.isEmpty()) scan(ow);
            long t0 = System.nanoTime();
            while (!QUEUE.isEmpty()) {
                Object[] q = QUEUE.poll();
                MineSites.Site site = (MineSites.Site) q[0]; long c = (Long) q[1];
                int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
                if (!buildable(ow, cx, cz)) continue;
                Data data = Data.get(ow);
                Set<Long> done = data.done.computeIfAbsent(site.id, k -> new HashSet<>());
                if (done.contains(c)) continue;
                buildChunk(ow, site, cx, cz);
                done.add(c); data.setDirty();
                if (System.nanoTime() - t0 > 6_000_000L) break;
            }
        } catch (Exception e) { IndComplex.LOG.warn("mining: build tick failed", e); QUEUE.clear(); }
    }

    /** The chunk and the 8 around it are there: a block set at its edge asks the neighbour chunk for its shape, which would load it on the spot
     *  (4.2 s freeze at the Red Mesa mine). buildChunk writes only inside its own chunk, so one chunk around is enough. */
    private static boolean buildable(ServerLevel ow, int cx, int cz) { return ChunkGate.around(ow, new BlockPos(cx << 4, 0, cz << 4)); }

    static List<Long> chunks(MineSites.Site s) {
        int[] b = s.bounds(); List<Long> l = new ArrayList<>();
        for (int x = b[0] >> 4; x <= b[2] >> 4; x++) for (int z = b[1] >> 4; z <= b[3] >> 4; z++) l.add(ChunkPos.asLong(x, z));
        return l;
    }

    private static void scan(ServerLevel ow) {
        Data data = Data.get(ow);
        for (MineSites.Site s : MineSites.all()) {
            if (data.complete.contains(s.id)) continue;
            boolean near = false;
            for (ServerPlayer p : ow.players()) { double dx = p.getX() - s.x, dz = p.getZ() - s.z; if (dx * dx + dz * dz < 400.0 * 400.0) { near = true; break; } }
            if (!near) continue;
            Set<Long> done = data.done.computeIfAbsent(s.id, k -> new HashSet<>());
            if (done.isEmpty() && !free(ow, data, s)) continue;   // nothing of it built yet
            int left = 0;
            for (long c : chunks(s)) {
                if (done.contains(c)) continue;
                left++;
                if (buildable(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) QUEUE.add(new Object[]{s, c});
            }
            if (left == 0) { data.complete.add(s.id); data.done.remove(s.id); data.setDirty(); IndComplex.LOG.info("mining: {} finished", s.name); }
        }
    }

    /** Before a site's first chunk: the same test as a map site's (MapSites.standing), over the whole site. Something standing there stops it
     *  until it is gone, also where a pad is sold: nothing is ever built over what stands. */
    private static final java.util.Map<String, Long> LOOKED = new java.util.HashMap<>();
    private static final Set<String> LOGGED = new HashSet<>();
    private static boolean free(ServerLevel ow, Data data, MineSites.Site s) {
        // stopped: looked at again once a minute, so a mine goes on as soon as what stood there is gone
        if (data.stopped.contains(s.id) && ow.getGameTime() - LOOKED.getOrDefault(s.id, -1200L) < 1200) return false;
        LOOKED.put(s.id, ow.getGameTime());
        int[] b = s.bounds();
        if (!ChunkGate.ready(ow, b[0], b[1], b[2], b[3])) return false;
        return look(ow, data, s);
    }

    /** The check itself, the site's chunks being there. Our own boards on the claim pads do not count. Logs once per start. */
    private static boolean look(ServerLevel ow, Data data, MineSites.Site s) {
        String at = MineSale.lookNow(ow, s);
        MineSale.note(s.id, at);
        if (at == null) { if (data.stopped.remove(s.id)) data.setDirty(); return true; }
        if (data.stopped.add(s.id)) data.setDirty();
        if (LOGGED.add(s.id)) IndComplex.LOG.warn("mining: {} stopped, {} stands on its land, nothing changed", s.id, at);
        return false;
    }

    /** Has this chunk of the site got its blocks. */
    static boolean built(ServerLevel ow, String siteId, int cx, int cz) {
        Data data = Data.get(ow);
        return data.complete.contains(siteId) || data.done.getOrDefault(siteId, Set.of()).contains(ChunkPos.asLong(cx, cz));
    }

    /** Levels the part of a local rectangle (and its blend ring) that lies in one chunk. */
    static void level(ServerLevel ow, MineSites.Site s, int u0, int u1, int v0, int v1, int y, int cx, int cz) {
        flatRect(ow, s, u0, u1, v0, v1, y, cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15, new BlockPos.MutableBlockPos());
    }

    /** The unbuilt site of an unsold claim pad; null for any other claim, a sold pad or a site with blocks of ours. */
    static MineSites.Site unbuilt(Data data, net.indcomplex.property.Claim c) {
        if (c.owner != null || !("mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind))) return null;
        for (MineSites.Site s : MineSites.all()) for (MineSites.Pad p : s.pads()) if (c.key.equals(p.id()))
            return data.complete.contains(s.id) || !data.done.getOrDefault(s.id, Set.of()).isEmpty() ? null : s;
        return null;
    }

    /** For boards and the tablet: the last look found something standing. Loads nothing. */
    public static boolean shut(ServerLevel ow, net.indcomplex.property.Claim c) {
        Data data = Data.get(ow);
        MineSites.Site s = unbuilt(data, c);
        return s != null && data.stopped.contains(s.id);
    }

    /** At a purchase: null = go on, else why not (the ground is still loading, or something stands there). See {@link MineSale}. */
    public static String refuseSale(ServerPlayer p, ServerLevel ow, net.indcomplex.property.Claim c) { return MineSale.refuse(p, ow, c); }

    /** The yes/no form, kept for callers with their own line: true also while the ground is still loading. */
    public static boolean refuseSale(ServerLevel ow, net.indcomplex.property.Claim c) {
        Data data = Data.get(ow);
        MineSites.Site s = unbuilt(data, c);
        if (s == null) return false;
        int[] b = s.bounds();
        return !ChunkGate.ready(ow, b[0], b[1], b[2], b[3]) || !look(ow, data, s);
    }

    /** Test/command: rebuild a site's chunks that are loaded right now, ignoring the done list. Returns chunks built. */
    public static int forceBuild(ServerLevel ow, MineSites.Site s) {
        int n = 0;
        for (long c : chunks(s)) if (ChunkGate.hasChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) { buildChunk(ow, s, ChunkPos.getX(c), ChunkPos.getZ(c)); Data.get(ow).done.computeIfAbsent(s.id, k -> new HashSet<>()).add(c); Data.get(ow).setDirty(); n++; }
        return n;
    }

    // ---------------------------------------------------------------- blocks
    private static BlockState b(Block bl) { return bl.defaultBlockState(); }
    static final BlockState AIR = b(Blocks.AIR), STONE = b(Blocks.STONE), BRICK = b(Blocks.STONE_BRICKS), COBBLE = b(Blocks.COBBLESTONE), COARSE = b(Blocks.COARSE_DIRT),
            DIRT = b(Blocks.DIRT), ANDESITE = b(Blocks.ANDESITE), PANDE = b(Blocks.POLISHED_ANDESITE), SPLANK = b(Blocks.SPRUCE_PLANKS), OLOG = b(Blocks.OAK_LOG), SLOG = b(Blocks.SPRUCE_LOG),
            LANTERN = b(Blocks.LANTERN), GRAVEL = b(Blocks.GRAVEL), CWALL = b(Blocks.COBBLESTONE_WALL), SSLAB = b(Blocks.SPRUCE_SLAB), MOSSY = b(Blocks.MOSSY_STONE_BRICKS), CRACKED = b(Blocks.CRACKED_STONE_BRICKS);
    private static final Direction[] DIR_U = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};   // world direction of +u per rot

    static int hash(int x, int y, int z, int salt) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L ^ salt * 2654435761L;
        h ^= (h >>> 29); h *= 0xBF58476D1CE4E5B9L; h ^= (h >>> 32);
        return (int) (h & 0x7fffffff);
    }

    private static BlockState rock(String type, int h) {
        int k = h % 100;
        return switch (type) {
            case "granite" -> k < 55 ? b(Blocks.GRANITE) : k < 75 ? STONE : k < 90 ? ANDESITE : b(Blocks.DIORITE);
            case "sandstone" -> k < 60 ? b(Blocks.SANDSTONE) : k < 85 ? b(Blocks.RED_SANDSTONE) : b(Blocks.SMOOTH_SANDSTONE);
            case "basalt" -> k < 50 ? b(Blocks.BASALT) : k < 70 ? b(Blocks.TUFF) : k < 85 ? b(Blocks.SMOOTH_BASALT) : b(Blocks.BLACKSTONE);
            case "gneiss" -> k < 45 ? STONE : k < 70 ? ANDESITE : k < 90 ? b(Blocks.TUFF) : b(Blocks.DEEPSLATE);
            default -> k < 50 ? STONE : k < 75 ? b(Blocks.CALCITE) : k < 90 ? b(Blocks.DIORITE) : ANDESITE;   // limestone
        };
    }

    private static BlockState oreBlock(String key) {
        String id = MineSites.ORES.get(key);
        if (id == null) return null;
        var o = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id));
        return o.map(Block::defaultBlockState).orElse(null);
    }

    /** Weighted ore pick from the nation's profile; deep=true favours the last (rare) entries. */
    static BlockState pickOre(MineSites.Site s, int h, boolean deep) {
        List<Object[]> pr = MineSites.PROFILES.get(s.profile);
        if (pr == null || pr.isEmpty()) return null;
        int tot = 0; for (Object[] e : pr) tot += (Integer) e[1];
        int k = h % tot;
        String key = (String) pr.get(0)[0];
        for (Object[] e : pr) { k -= (Integer) e[1]; if (k < 0) { key = (String) e[0]; break; } }
        if (deep && (h >> 8) % 100 < 28) {
            if (!s.quarry() && s.rare != null && (h >> 12) % 3 == 0) key = s.rare;
            else key = (String) pr.get(pr.size() - 1 - (h >> 4) % Math.min(2, pr.size()))[0];
        }
        return oreBlock(key);
    }

    // ---------------------------------------------------------------- one chunk
    static void buildChunk(ServerLevel ow, MineSites.Site s, int cx, int cz) {
        int[] bd = s.bounds();
        int x0 = Math.max(cx << 4, bd[0]), x1 = Math.min((cx << 4) + 15, bd[2]), z0 = Math.max(cz << 4, bd[1]), z1 = Math.min((cz << 4) + 15, bd[3]);
        if (x1 < x0 || z1 < z0) return;
        net.indcomplex.world.Fresh.clear(ow, x0, z0, x1, z1);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (s.quarry()) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) quarryColumn(ow, s, x, z, m);
            for (MineSites.Pad p : s.pads()) padColumns(ow, s, p, x0, z0, x1, z1, m, p.y());
            quarryBuildings(ow, s, x0, z0, x1, z1, m);
        } else {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) yardColumn(ow, s, x, z, m);
            veins(ow, s, x0, z0, x1, z1, m);
            for (Op op : ops(s)) op.apply(ow, x0, z0, x1, z1, m);
            for (MineSites.Pad p : s.pads()) padColumns(ow, s, p, x0, z0, x1, z1, m, s.y);
            mineBuildings(ow, s, x0, z0, x1, z1, m);
        }
    }

    private static void set(ServerLevel ow, BlockPos p, BlockState st) { if (ow.getBlockState(p) != st) ow.setBlock(p, st, 2); }

    /** Top solid ground block of a column (skips air, plants, leaves, logs, snow cover). */
    private static int ground(ServerLevel ow, int x, int z, BlockPos.MutableBlockPos m) {
        int top = ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        int y = Math.min(top, ow.getMaxBuildHeight() - 2);
        while (y > ow.getMinBuildHeight() + 5) {
            BlockState st = ow.getBlockState(m.set(x, y, z));
            if (st.isAir() || st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.canBeReplaced() && st.getFluidState().isEmpty() || st.is(BlockTags.FLOWERS) || st.is(Blocks.SNOW) || st.is(BlockTags.REPLACEABLE_BY_TREES)) y--;
            else break;
        }
        return y;
    }

    // ---------------------------------------------------------------- mine yard + trench
    private static void yardColumn(ServerLevel ow, MineSites.Site s, int x, int z, BlockPos.MutableBlockPos m) {
        int[] l = s.local(x, z); int u = l[0], v = l[1];
        int F = s.y, tl = trenchLen(s), drop = s.y - s.y1;
        // distance outside the yard rectangle u -36..-1, v -26..26 (a ring of 10 blends it into the land)
        int du = u < -36 ? -36 - u : u > -1 ? u + 1 : 0, dv = Math.abs(v) > 26 ? Math.abs(v) - 26 : 0;
        int d = Math.max(du, dv);
        boolean trench = u >= 0 && u <= tl && Math.abs(v) <= 3, wall = u >= 0 && u <= tl + 1 && Math.abs(v) == 4;
        if (d > 10 && !trench && !wall) return;
        int g = ground(ow, x, z, m);
        if (ow.getFluidState(m.set(x, g + 1, z)).is(net.minecraft.tags.FluidTags.WATER)) return;
        int top = Math.max(g, ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE, x, z) - 1);
        if (trench) {   // the cutting down to the portal: stairs of stone brick
            int tf = drop > 0 ? F - Math.min(u, drop) : F;
            for (int y = tf; y <= Math.min(top, tf + 40); y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, AIR, 2);
            BlockState st = drop > 0 && u > 0 && u < drop ? b(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, DIR_U[s.rot & 3].getOpposite()) : (drop > 0 ? BRICK : PANDE);
            set(ow, m.set(x, tf - 1, z), st);
            return;
        }
        int t = d > 10 ? g : d == 0 ? F : (int) Math.round(F + (g - F) * (d / 11.0));
        if (d <= 10) {
            for (int y = g + 1; y < t; y++) set(ow, m.set(x, y, z), y < t - 3 ? STONE : DIRT);
            if (t != g || d == 0) set(ow, m.set(x, t - 1, z), d == 0 ? (hash(x, 0, z, 3) % 5 == 0 ? GRAVEL : COARSE) : COARSE);
            for (int y = t; y <= Math.min(top, t + 30); y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, AIR, 2);
            if (d == 0 && u == -2 && Math.abs(v) % 12 == 8) lampPost(ow, x, t, z, m);
        }
        if (wall) { int base = drop > 0 ? F - Math.min(u, drop) : F; for (int y = base - 1; y <= Math.max(t, g) - 1; y++) set(ow, m.set(x, y, z), BRICK); }
    }

    static int trenchLen(MineSites.Site s) { return s.y - s.y1 > 0 ? (s.y - s.y1) : Math.max(4, s.cut); }

    private static void lampPost(ServerLevel ow, int x, int t, int z, BlockPos.MutableBlockPos m) {
        set(ow, m.set(x, t, z), CWALL); set(ow, m.set(x, t + 1, z), CWALL); set(ow, m.set(x, t + 2, z), CWALL);
        set(ow, m.set(x, t + 3, z), LANTERN);
    }

    // ---------------------------------------------------------------- claim pads
    private static void padColumns(ServerLevel ow, MineSites.Site s, MineSites.Pad p, int cx0, int cz0, int cx1, int cz1, BlockPos.MutableBlockPos m, int y) {
        int ring = 6;
        int ax0 = Math.max(cx0, p.x0() - ring), ax1 = Math.min(cx1, p.x1() + ring), az0 = Math.max(cz0, p.z0() - ring), az1 = Math.min(cz1, p.z1() + ring);
        if (ax1 < ax0 || az1 < az0) return;
        for (int x = ax0; x <= ax1; x++) for (int z = az0; z <= az1; z++) {
            int dx = Math.max(Math.max(p.x0() - x, x - p.x1()), 0), dz = Math.max(Math.max(p.z0() - z, z - p.z1()), 0), d = Math.max(dx, dz);
            boolean inside = d == 0;
            if (!s.quarry() && inside) { /* mine pads are inside the flat yard already */ }
            else if (!inside) { if (s.quarry()) blendCol(ow, s, x, z, y, d, ring, m); continue; }
            else if (s.quarry()) flattenCol(ow, x, z, y, m);
            // pad surface: polished andesite with a stone brick edge
            boolean edge = x == p.x0() || x == p.x1() || z == p.z0() || z == p.z1();
            set(ow, m.set(x, y - 1, z), edge ? BRICK : PANDE);
        }
        // furniture: the desk at the centre, four lamp posts, a roofed bay over the desk (only in the chunk that owns the position)
        int cxm = (p.x0() + p.x1()) / 2, czm = (p.z0() + p.z1()) / 2;
        BlockState desk = Mining.DESK.get().defaultBlockState().setValue(MineDeskBlock.FACING, DIR_U[s.rot & 3].getOpposite());
        for (int[] c : new int[][]{{p.x0() + 1, p.z0() + 1}, {p.x1() - 1, p.z0() + 1}, {p.x0() + 1, p.z1() - 1}, {p.x1() - 1, p.z1() - 1}})
            if (c[0] >= cx0 && c[0] <= cx1 && c[1] >= cz0 && c[1] <= cz1) lampPost(ow, c[0], y, c[1], m);
        if (cxm >= cx0 && cxm <= cx1 && czm >= cz0 && czm <= cz1) {
            set(ow, m.set(cxm, y, czm), desk);
            if (ow.getBlockEntity(m.set(cxm, y, czm)) instanceof MineDeskBE be) { be.siteId = s.id; be.padId = p.id(); be.setChanged(); }
        }
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int x = cxm + dx, z = czm + dz;
            if (x < cx0 || x > cx1 || z < cz0 || z > cz1) continue;
            boolean post = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            if (post) for (int k = 0; k < 3; k++) set(ow, m.set(x, y + k, z), SLOG);
            set(ow, m.set(x, y + 3, z), post ? SLOG : SSLAB);
        }
        // a stockpile pile of crates beside the desk
        if (cxm + 2 >= cx0 && cxm + 2 <= cx1 && czm >= cz0 && czm <= cz1) set(ow, m.set(cxm + 2, y, czm), b(Blocks.BARREL));
        if (cxm - 2 >= cx0 && cxm - 2 <= cx1 && czm >= cz0 && czm <= cz1) set(ow, m.set(cxm - 2, y, czm), b(Blocks.BARREL));
    }

    /** Pad ground: cut or fill straight to y. */
    private static void flattenCol(ServerLevel ow, int x, int z, int y, BlockPos.MutableBlockPos m) {
        int g = ground(ow, x, z, m);
        for (int k = g + 1; k < y; k++) set(ow, m.set(x, k, z), k < y - 3 ? STONE : DIRT);
        int top = Math.max(g, ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE, x, z) - 1);
        for (int k = y; k <= Math.min(top, y + 30); k++) if (!ow.getBlockState(m.set(x, k, z)).isAir()) ow.setBlock(m, AIR, 2);
    }

    private static void blendCol(ServerLevel ow, MineSites.Site s, int x, int z, int y, int d, int ring, BlockPos.MutableBlockPos m) {
        for (MineSites.Pad p : s.pads()) if (x >= p.x0() && x <= p.x1() && z >= p.z0() && z <= p.z1()) return;
        int g = ground(ow, x, z, m);
        int t = (int) Math.round(y + (g - y) * (d / (double) (ring + 1)));
        if (t == g) return;
        for (int k = g + 1; k < t; k++) set(ow, m.set(x, k, z), k < t - 3 ? STONE : DIRT);
        set(ow, m.set(x, t - 1, z), COARSE);
        int top = Math.max(g, ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE, x, z) - 1);
        for (int k = t; k <= Math.min(top, t + 30); k++) if (!ow.getBlockState(m.set(x, k, z)).isAir()) ow.setBlock(m, AIR, 2);
    }

    // ---------------------------------------------------------------- quarry
    /** Target floor of a quarry column (top block y) or Integer.MIN_VALUE when outside the pit. */
    static int pitFloor(MineSites.Site s, int u, int v) {
        double dd = Math.sqrt((double) u * u / ((double) s.a * s.a) + (double) v * v / ((double) s.b * s.b));
        if (dd >= 1.0) return Integer.MIN_VALUE;
        double inward = (1.0 - dd) * Math.min(s.a, s.b);        // blocks in from the rim
        int bench = (int) Math.ceil(inward / 7.0);                // 7 wide benches
        return s.rim - Math.min(s.depth, 5 * bench);
    }

    private static int rampFloor(MineSites.Site s, int u) {
        int start = Math.max(-s.a + 8, s.a - 4 * s.depth);
        if (u < start) return s.rim - s.depth;
        double f = (u - start) / (double) Math.max(1, s.a - start);
        return s.rim - s.depth + (int) Math.round(Math.min(1.0, f) * s.depth);
    }

    private static void quarryColumn(ServerLevel ow, MineSites.Site s, int x, int z, BlockPos.MutableBlockPos m) {
        int[] l = s.local(x, z); int u = l[0], v = l[1];
        int T = pitFloor(s, u, v);
        boolean ramp = v >= -5 && v <= 4 && u >= -s.a + 6 && u <= s.a + 6;
        if (T == Integer.MIN_VALUE && !(ramp && u <= s.a + 6)) return;
        int g = ground(ow, x, z, m);
        int rim = s.rim;
        if (ramp) {
            int R = rampFloor(s, u);
            boolean kerb = v == -5 || v == 4;
            if (u > s.a - 1) { R = rim; }
            int tt = T == Integer.MIN_VALUE ? Math.min(g, R) : T;
            if (tt > R) {          // cutting through a bench
                for (int y = R; y <= Math.min(Math.max(g, tt), R + 40); y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, AIR, 2);
                rockFill(ow, s, x, z, R - 8, R - 1, m, false);
            } else {               // embankment
                for (int y = Math.max(g, tt - 8); y < R; y++) set(ow, m.set(x, y, z), rock(s.rock, hash(x, y, z, 5)));
                for (int y = R; y <= Math.min(Math.max(g, R) + 2, R + 30); y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, AIR, 2);
            }
            set(ow, m.set(x, R - 1, z), kerb ? COBBLE : (hash(x, 1, z, 7) % 4 == 0 ? GRAVEL : COARSE));
            if (kerb) {
                set(ow, m.set(x, R, z), COBBLE);
                if (Math.floorMod(u, 16) == 0 && v == -5) { set(ow, m.set(x, R + 1, z), CWALL); set(ow, m.set(x, R + 2, z), LANTERN); }
            }
            return;
        }
        if (T >= g) {   // terrain is already below the bench: leave it, only paint the top as rock where it is a bench edge
            return;
        }
        // carve air above the bench
        int top = Math.max(g, ChunkGate.height(ow, Heightmap.Types.WORLD_SURFACE, x, z) - 1);
        for (int y = T + 1; y <= Math.min(top, T + 60); y++) if (!ow.getBlockState(m.set(x, y, z)).isAir()) ow.setBlock(m, AIR, 2);
        rockFill(ow, s, x, z, T - 7, T, m, true);
    }

    /** Rock (with ore blobs) in a column between y0..y1; replaces only natural ground. */
    private static void rockFill(ServerLevel ow, MineSites.Site s, int x, int z, int y0, int y1, BlockPos.MutableBlockPos m, boolean ores) {
        for (int y = y0; y <= y1; y++) {
            BlockState cur = ow.getBlockState(m.set(x, y, z));
            if (cur.isAir() && y != y1) continue;
            if (!(cur.is(BlockTags.DIRT) || cur.is(BlockTags.SAND) || cur.is(BlockTags.BASE_STONE_OVERWORLD) || cur.is(Blocks.GRAVEL) || cur.is(Blocks.CLAY) || cur.isAir() || cur.is(BlockTags.TERRACOTTA) || cur.is(Blocks.SANDSTONE) || cur.is(Blocks.RED_SANDSTONE) || cur.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || cur.is(Blocks.SNOW_BLOCK))) continue;
            BlockState st = rock(s.rock, hash(x >> 1, y >> 1, z >> 1, 11) % 100 < 70 ? hash(x >> 2, y >> 2, z >> 2, 9) : hash(x, y, z, 9));
            if (ores) {
                int cell = hash(x / 4, y / 4, z / 4, 21);
                if (cell % 100 < (s.quarry() ? 20 : 12) && hash(x, y, z, 23) % 100 < 45) { BlockState o = pickOre(s, cell >> 3, y < s.rim - s.depth / 2); if (o != null) st = o; }
            }
            set(ow, m, st);
        }
    }

    private static final Direction[] DIR_V = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};   // world direction of +v per rot

    /** Level a local rectangle to y (ring of 6 blends it into the land), only the columns of this chunk. */
    private static void flatRect(ServerLevel ow, MineSites.Site s, int u0, int u1, int v0, int v1, int y, int cx0, int cz0, int cx1, int cz1, BlockPos.MutableBlockPos m) {
        for (int x = cx0; x <= cx1; x++) for (int z = cz0; z <= cz1; z++) {
            int[] l = s.local(x, z);
            int du = Math.max(Math.max(u0 - l[0], l[0] - u1), 0), dv = Math.max(Math.max(v0 - l[1], l[1] - v1), 0), d = Math.max(du, dv);
            if (d > 6) continue;
            if (d == 0) { flattenCol(ow, x, z, y, m); set(ow, m.set(x, y - 1, z), hash(x, 0, z, 3) % 5 == 0 ? GRAVEL : COARSE); }
            else blendCol(ow, s, x, z, y, d, 6, m);
        }
    }

    /** One template, its box centred on local (cu,cv) (or its mark 'align' put on that spot), front facing front, only the blocks of the chunk x0..x1 / z0..z1. */
    private static void tpl(ServerLevel ow, MineSites.Site s, String name, int cu, int cv, Direction front, int y, String align, int x0, int z0, int x1, int z1) {
        String cl = s.climate();
        int[] sz = net.indcomplex.world.Arch.landmarkSize(cl, name);
        if (sz == null) return;       // no template: nothing ugly is placed (hook)
        boolean turned = front == Direction.EAST || front == Direction.WEST;
        int ex = turned ? sz[1] : sz[0], ez = turned ? sz[0] : sz[1];
        int[] c = s.w(cu, cv);
        int ox = c[0] - ex / 2, oz = c[1] - ez / 2;
        if (align != null) {
            int[][] hit = new int[1][];
            var pl = net.indcomplex.world.Arch.landmark((px, py, pz, st) -> {}, cl, name, 0, y, 0, front);
            if (pl != null) for (var mk : pl.marks()) if (mk.kind().equals(align)) { hit[0] = new int[]{mk.pos().getX(), mk.pos().getZ()}; break; }
            if (hit[0] != null) { ox = c[0] - hit[0][0]; oz = c[1] - hit[0][1]; }
        }
        if (ox + ex + 2 < x0 || ox - 2 > x1 || oz + ez + 2 < z0 || oz - 2 > z1) return;
        BlockPos.MutableBlockPos mm = new BlockPos.MutableBlockPos();
        net.indcomplex.world.Arch.landmark((px, py, pz, st) -> { if (px >= x0 && px <= x1 && pz >= z0 && pz <= z1) { mm.set(px, py, pz); if (ow.getBlockState(mm) != st) ow.setBlock(mm, st, 2); } }, cl, name, ox, y, oz, front);
    }

    private static void mineBuildings(ServerLevel ow, MineSites.Site s, int x0, int z0, int x1, int z1, BlockPos.MutableBlockPos m) {
        int F = s.y;
        BlockState lad = b(Blocks.LADDER).setValue(LadderBlock.FACING, DIR_U[s.rot & 3].getOpposite());
        // BLEND: headframe lot u 76..100, v -16..16 on the mine ground level F; the yard is levelled here, the pit is never touched
        flatRect(ow, s, 76, 100, -16, 16, F, x0, z0, x1, z1, m);
        tpl(ow, s, "mine_headframe_timber", 88, 0, DIR_U[s.rot & 3].getOpposite(), F - 1, "hoist_cage", x0, z0, x1, z1);
        // the real shaft goes on up through the collar
        List<Op> up = new ArrayList<>();
        box(up, s, 87, 89, -1, 1, s.y1 + 3, F - 1, AIR, Mode.CARVE);
        box(up, s, 89, 89, 0, 0, s.y1 + 2, F - 1, lad, Mode.FILL);
        for (Op op : up) op.apply(ow, x0, z0, x1, z1, m);
        // BLEND: bunkhouse lot u -18..-3, v 4..24 inside the yard (already level at F)
        tpl(ow, s, "mine_bunkhouse", -10, 14, DIR_U[s.rot & 3].getOpposite(), F - 1, null, x0, z0, x1, z1);
    }

    private static void quarryBuildings(ServerLevel ow, MineSites.Site s, int x0, int z0, int x1, int z1, BlockPos.MutableBlockPos m) {
        int y = s.padUV.get(0)[2], a = s.a;
        // BLEND: quarry office lot u a+7..a+33, v -53..-31 (access side), levelled to the pad ground
        flatRect(ow, s, a + 7, a + 33, -53, -31, y, x0, z0, x1, z1, m);
        tpl(ow, s, "quarry_office", a + 20, -42, DIR_V[s.rot & 3], y - 1, null, x0, z0, x1, z1);
        // BLEND: explosives magazine lot u a+11..a+29, v 33..55, berm on levelled ground
        flatRect(ow, s, a + 11, a + 29, 33, 55, y, x0, z0, x1, z1, m);
        tpl(ow, s, "quarry_magazine", a + 20, 44, DIR_V[s.rot & 3].getOpposite(), y - 1, null, x0, z0, x1, z1);
    }

    // ---------------------------------------------------------------- mine veins
    private record Vein(int x, int y, int z, int r, BlockState ore) {}
    private static final Map<String, List<Vein>> VEINS = new HashMap<>();

    private static List<Vein> veinList(MineSites.Site s) {
        return VEINS.computeIfAbsent(s.id, k -> {
            List<Vein> out = new ArrayList<>();
            int F3 = s.y1 - 24;
            for (int cu = -2; cu <= 20; cu++) for (int cv = -9; cv <= 9; cv++) for (int cy = (F3 - 8) / 5 - 1; cy <= (s.y1 + 8) / 5; cy++) {
                int h = hash(cu, cy, cv, s.id.hashCode());
                if (h % 100 >= 34) continue;
                int u = cu * 5 + (h >> 5) % 5, v = cv * 5 + (h >> 9) % 5, y = cy * 5 + (h >> 13) % 5;
                int[] w = s.w(u, v);
                boolean deep = y < s.y1 - 14;
                BlockState o = pickOre(s, h >> 4, deep);
                if (o != null) out.add(new Vein(w[0], y, w[1], 1 + (h >> 17) % 3, o));
            }
            return out;
        });
    }

    private static void veins(ServerLevel ow, MineSites.Site s, int x0, int z0, int x1, int z1, BlockPos.MutableBlockPos m) {
        for (Vein vn : veinList(s)) {
            if (vn.x + vn.r < x0 || vn.x - vn.r > x1 || vn.z + vn.r < z0 || vn.z - vn.r > z1) continue;
            for (int dx = -vn.r; dx <= vn.r; dx++) for (int dy = -vn.r; dy <= vn.r; dy++) for (int dz = -vn.r; dz <= vn.r; dz++) {
                int x = vn.x + dx, y = vn.y + dy, z = vn.z + dz;
                if (x < x0 || x > x1 || z < z0 || z > z1 || dx * dx + dy * dy + dz * dz > vn.r * vn.r + 1) continue;
                if (hash(x, y, z, 31) % 100 >= 62) continue;
                if (ow.getBlockState(m.set(x, y, z)).is(BlockTags.BASE_STONE_OVERWORLD)) ow.setBlock(m, vn.ore, 2);
            }
        }
    }

    // ---------------------------------------------------------------- mine tunnels as box operations
    enum Mode { CARVE, FILL, SOFT }
    record Op(int ax, int ay, int az, int bx, int by, int bz, BlockState st, Mode mode) {
        void apply(ServerLevel ow, int x0, int z0, int x1, int z1, BlockPos.MutableBlockPos m) {
            int xa = Math.max(ax, x0), xb = Math.min(bx, x1), za = Math.max(az, z0), zb = Math.min(bz, z1);
            if (xb < xa || zb < za) return;
            for (int x = xa; x <= xb; x++) for (int z = za; z <= zb; z++) for (int y = ay; y <= by; y++) {
                m.set(x, y, z);
                BlockState cur = ow.getBlockState(m);
                if (mode == Mode.CARVE) { if (!cur.isAir() && !cur.is(Blocks.BEDROCK)) ow.setBlock(m, st, 2); }
                else if (mode == Mode.SOFT) { if (cur.isAir() || cur.canBeReplaced()) ow.setBlock(m, st, 2); }
                else if (cur != st) ow.setBlock(m, st, 2);
            }
        }
    }

    private static final Map<String, List<Op>> OPS = new HashMap<>();
    static List<Op> ops(MineSites.Site s) { return OPS.computeIfAbsent(s.id, k -> buildOps(s)); }

    private static void box(List<Op> o, MineSites.Site s, int u0, int u1, int v0, int v1, int y0, int y1, BlockState st, Mode mode) {
        int[] p = s.w(u0, v0), q = s.w(u1, v1);
        o.add(new Op(Math.min(p[0], q[0]), y0, Math.min(p[1], q[1]), Math.max(p[0], q[0]), y1, Math.max(p[1], q[1]), st, mode));
    }

    /** A timbered drift (or crosscut) at floor y: s runs a0..a1 along u (alongU) or along v, c = lateral centre. gaps = centres of crossings where no posts stand. */
    private static void tunnel(List<Op> o, MineSites.Site s, boolean alongU, int a0, int a1, int c, int y, int... gaps) {
        int lo = Math.min(a0, a1), hi = Math.max(a0, a1);
        if (alongU) {
            box(o, s, lo, hi, c - 2, c + 2, y - 1, y - 1, ANDESITE, Mode.FILL);
            box(o, s, lo, hi, c - 2, c + 2, y, y + 2, AIR, Mode.CARVE);
            box(o, s, lo, hi, c - 2, c + 2, y + 3, y + 3, STONE, Mode.FILL);
        } else {
            box(o, s, c - 2, c + 2, lo, hi, y - 1, y - 1, ANDESITE, Mode.FILL);
            box(o, s, c - 2, c + 2, lo, hi, y, y + 2, AIR, Mode.CARVE);
            box(o, s, c - 2, c + 2, lo, hi, y + 3, y + 3, STONE, Mode.FILL);
        }
        boolean xAxis = (alongU == (s.rot % 2 == 0));   // tunnel runs along world x?
        BlockState rail = b(Blocks.RAIL).setValue(RailBlock.SHAPE, xAxis ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);
        if (alongU) box(o, s, lo, hi, c, c, y, y, rail, Mode.FILL);
        for (int a = lo + 2; a <= hi - 1; a += 4) {
            boolean skip = false;
            for (int g : gaps) if (Math.abs(a - g) <= 3) skip = true;
            if (skip) continue;
            if (alongU) {
                box(o, s, a, a, c - 2, c - 2, y, y + 2, SLOG, Mode.FILL); box(o, s, a, a, c + 2, c + 2, y, y + 2, SLOG, Mode.FILL);
                box(o, s, a, a, c - 2, c + 2, y + 3, y + 3, SPLANK, Mode.FILL);
                if (((a - lo) / 4) % 2 == 1) box(o, s, a, a, c, c, y + 2, y + 2, LANTERN.setValue(LanternBlock.HANGING, true), Mode.FILL);
            } else {
                box(o, s, c - 2, c - 2, a, a, y, y + 2, SLOG, Mode.FILL); box(o, s, c + 2, c + 2, a, a, y, y + 2, SLOG, Mode.FILL);
                box(o, s, c - 2, c + 2, a, a, y + 3, y + 3, SPLANK, Mode.FILL);
                if (((a - lo) / 4) % 2 == 1) box(o, s, c, c, a, a, y + 2, y + 2, LANTERN.setValue(LanternBlock.HANGING, true), Mode.FILL);
            }
        }
    }

    private static List<Op> buildOps(MineSites.Site s) {
        List<Op> o = new ArrayList<>();
        int F = s.y, F1 = s.y1, F2 = F1 - 12, F3 = F1 - 24;
        int t = trenchLen(s);
        // portal masonry: pillars either side, lintel
        box(o, s, t + 1, t + 1, -3, -3, F1, F1 + 4, BRICK, Mode.FILL); box(o, s, t + 1, t + 1, 3, 3, F1, F1 + 4, BRICK, Mode.FILL);
        // L1: main drift and crosscuts, L2, L3
        tunnel(o, s, true, t + 1, 89, 0, F1, 36, 70, 88);
        tunnel(o, s, false, -34, 34, 36, F1, 0);
        tunnel(o, s, false, -26, 26, 70, F1, 0);
        tunnel(o, s, true, 24, 89, 0, F2, 40, 60, 88);
        tunnel(o, s, false, -24, 24, 40, F2, 0);
        tunnel(o, s, false, -24, 24, 60, F2, 0);
        tunnel(o, s, true, 44, 89, 0, F3, 66, 88);
        tunnel(o, s, false, -20, 20, 66, F3, 0);
        // winze (3x3) from L1 down to L3, ladder on the far wall (cut last: it goes through the floors and ceilings of every level)
        box(o, s, 87, 89, -1, 1, F3, F1 + 2, AIR, Mode.CARVE);
        box(o, s, 87, 89, -1, 1, F3 - 1, F3 - 1, ANDESITE, Mode.FILL);
        box(o, s, 89, 89, 0, 0, F3, F1 + 1, b(Blocks.LADDER).setValue(LadderBlock.FACING, DIR_U[s.rot & 3].getOpposite()), Mode.FILL);
        return o;
    }

    // ---------------------------------------------------------------- done list
    static final class Data extends SavedData {
        final Map<String, Set<Long>> done = new HashMap<>();
        final Set<String> complete = new HashSet<>();
        final Set<String> stopped = new HashSet<>();   // saved, so Realty and the boards agree after a restart; looked at again once a minute
        static Data get(ServerLevel ow) { return ow.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indcomplex_mine_build"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag c = new ListTag(); for (String s : complete) c.add(StringTag.valueOf(s)); t.put("complete", c);
            CompoundTag d = new CompoundTag();
            for (var e : done.entrySet()) d.put(e.getKey(), new LongArrayTag(e.getValue().stream().mapToLong(Long::longValue).toArray()));
            t.put("done", d);
            ListTag st = new ListTag(); for (String s : stopped) st.add(StringTag.valueOf(s)); t.put("stopped", st);
            return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data x = new Data();
            for (Tag s : t.getList("complete", Tag.TAG_STRING)) x.complete.add(s.getAsString());
            for (Tag s : t.getList("stopped", Tag.TAG_STRING)) x.stopped.add(s.getAsString());
            CompoundTag d = t.getCompound("done");
            for (String k : d.getAllKeys()) { Set<Long> s = new HashSet<>(); for (long l : d.getLongArray(k)) s.add(l); x.done.put(k, s); }
            return x;
        }
    }
}
