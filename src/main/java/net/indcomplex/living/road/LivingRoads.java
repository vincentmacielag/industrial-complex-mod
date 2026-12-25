/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.road;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.map.NationMap;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LivingRoads {
    private LivingRoads() {}

    private static final int NEAR = 176, FLAGS = 2 | 16;
    private static final int[][] CLAIMS = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};
    private static final int LANE = 3, MEDIAN = 2, EDGE = 1;   // how much a column part counts where two roads meet

    private record Seg(double x0, double z0, double x1, double z1, boolean highway) {}
    private record Mark(int x, int z, boolean highway, String sign) {}
    private record Col(boolean highway, int off, double along) {}

    private static final class Data {
        final Long2ObjectOpenHashMap<List<Seg>> segs = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<List<Mark>> marks = new Long2ObjectOpenHashMap<>();
        final List<NationMap.Line> lines = new ArrayList<>();
        final Set<String> replaces = new HashSet<>();
        final Set<String> highways = new HashSet<>(); // maptrue
        final Map<Integer, Integer> groups = new HashMap<>();
        final List<int[]> nopier = new ArrayList<>();
        final LongOpenHashSet capital = new LongOpenHashSet();   // chunks of the roads of Puerto Esmeral (ids cap_*)
        BufferedImage level;
    }
    private static volatile Data data;
    /** Chunks with columns left out: not saved as done, so they are tried again after a restart. */
    private static final LongOpenHashSet later = new LongOpenHashSet();

    private static synchronized Data data() {
        if (data != null) return data;
        Data d = new Data();
        String dir = "data/indcomplex/nations_map/";
        // through the class loader: in the split server the picture sits in the oldbuildings jar (like NationMap.readGray)
        ClassLoader cl = LivingRoads.class.getClassLoader();
        try (InputStream in = cl.getResourceAsStream(dir + "highways.json");
             InputStream png = cl.getResourceAsStream(dir + "highway_level.png")) {
            if (in == null || png == null) {
                IndComplex.LOG.error("[living] no roads: {} is missing", dir + (in == null ? "highways.json" : "highway_level.png"));
                return data = d;
            }
            d.level = ImageIO.read(png);
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var g : o.getAsJsonObject("groups").entrySet()) d.groups.put(Integer.parseInt(g.getKey()), g.getValue().getAsInt());
            for (JsonElement e : o.getAsJsonArray("replaces")) d.replaces.add(e.getAsString());
            for (JsonElement e : o.getAsJsonArray("nopier")) {
                JsonArray a = e.getAsJsonArray();
                d.nopier.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()});
            }
            for (JsonElement e : o.getAsJsonArray("roads")) road(d, e.getAsJsonObject());
            for (JsonElement e : o.getAsJsonArray("signs")) {
                JsonObject s = e.getAsJsonObject();
                mark(d, new Mark(s.get("x").getAsInt(), s.get("z").getAsInt(), false, s.get("text").getAsString()));
            }
        } catch (Exception ex) { IndComplex.LOG.error("[living] highways not read", ex); }
        return data = d;
    }

    /** For the self-check: the road list and the height picture are both there. */
    static boolean read() { return data().level != null && !data().lines.isEmpty(); }

    private static void road(Data d, JsonObject r) {
        boolean hw = r.get("kind").getAsString().equals("highway");
        JsonArray a = r.getAsJsonArray("pts");
        int[][] p = new int[a.size()][];
        for (int i = 0; i < p.length; i++) p[i] = new int[]{a.get(i).getAsJsonArray().get(0).getAsInt(), a.get(i).getAsJsonArray().get(1).getAsInt()};
        d.lines.add(new NationMap.Line(r.get("id").getAsString(), "", "road", "spawn", "spawn", p));
        if (hw) d.highways.add(r.get("id").getAsString());
        int half = hw ? 8 : 4, every = hw ? 16 : 32;
        double along = 0, lamp = every / 2.0;
        for (int i = 0; i + 1 < p.length; i++) {
            Seg s = new Seg(p[i][0], p[i][1], p[i + 1][0], p[i + 1][1], hw);
            double len = Math.hypot(s.x1 - s.x0, s.z1 - s.z0);
            int m = half + 1;
            for (int cx = (int) Math.floor(Math.min(s.x0, s.x1) - m) >> 4; cx <= (int) Math.floor(Math.max(s.x0, s.x1) + m) >> 4; cx++)
                for (int cz = (int) Math.floor(Math.min(s.z0, s.z1) - m) >> 4; cz <= (int) Math.floor(Math.max(s.z0, s.z1) + m) >> 4; cz++)
                {
                    d.segs.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new ArrayList<>()).add(s);
                    if (r.get("id").getAsString().startsWith("cap_")) d.capital.add(ChunkPos.asLong(cx, cz));
                }
            // lamps: in the median of a highway, on the shoulder of a road
            for (; lamp < along + len; lamp += every) {
                double t = (lamp - along) / len, dx = (s.x1 - s.x0) / len, dz = (s.z1 - s.z0) / len, off = hw ? 0 : half;
                mark(d, new Mark((int) Math.floor(s.x0 + (s.x1 - s.x0) * t - dz * off + 0.5), (int) Math.floor(s.z0 + (s.z1 - s.z0) * t + dx * off + 0.5), hw, null));
            }
            along += len;
        }
    }

    private static void mark(Data d, Mark m) { d.marks.computeIfAbsent(ChunkPos.asLong(m.x >> 4, m.z >> 4), k -> new ArrayList<>()).add(m); }

    /** True when the new road stands in place of this road of map.json (factions/MapSites then leaves that one alone). */
    public static boolean replaces(String id) { return Lanes.on("living") && data().replaces.contains(id); }

    /** maptrue: the wide ones, for the maps. */
    public static boolean highway(String id) { return data().highways.contains(id); }
    /** maptrue check: does the road builder lay this column? */
    public static boolean lays(int x, int z) {
        List<Seg> segs = data().segs.get(ChunkPos.asLong(x >> 4, z >> 4));
        return segs != null && column(segs, x, z) != null;
    }

    /** The landmass id that trucks compare: islands of one country that a bridge joins count as one. */
    public static int group(int landmass) { return Lanes.on("living") ? data().groups.getOrDefault(landmass, landmass) : landmass; }

    /** The new roads as map lines, for the rules that keep building sites off roads. Empty when switched off. */
    public static List<NationMap.Line> lines() { return Lanes.on("living") ? data().lines : List.of(); }

    private static int part(boolean highway, int off) {
        if (highway) return off <= 1 ? MEDIAN : off <= 7 ? LANE : EDGE;
        return off == 0 ? MEDIAN : off <= 3 ? LANE : EDGE;
    }

    private static Col column(List<Seg> segs, int x, int z) {
        Col best = null;
        int score = 0;
        for (Seg s : segs) {
            double vx = s.x1 - s.x0, vz = s.z1 - s.z0, len2 = vx * vx + vz * vz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - s.x0) * vx + (z - s.z0) * vz) / len2));
            double dist = Math.hypot(x - s.x0 - vx * t, z - s.z0 - vz * t);
            if (dist > (s.highway ? 8 : 4) + 0.5) continue;
            int off = (int) Math.floor(dist + 0.5);
            off = Math.min(off, s.highway ? 8 : 4);
            int now = part(s.highway, off) * 2 + (s.highway ? 1 : 0);
            if (now > score) { score = now; best = new Col(s.highway, off, (x * vx + z * vz) / Math.max(1, Math.sqrt(len2))); }
        }
        return best;
    }

    /** Surface height in half blocks, or 0 when the field has no value there. */
    private static int level(BufferedImage img, int x, int z) {
        int rx = x - NationMap.ORG, rz = z - NationMap.ORG, i = Math.floorDiv(rx, 8), j = Math.floorDiv(rz, 8);
        if (i < 0 || j < 0 || i + 1 >= img.getWidth() || j + 1 >= img.getHeight()) return 0;
        int a = img.getRaster().getSample(i, j, 0), b = img.getRaster().getSample(i + 1, j, 0);
        int c = img.getRaster().getSample(i, j + 1, 0), e = img.getRaster().getSample(i + 1, j + 1, 0);
        if (a == 0 || b == 0 || c == 0 || e == 0) return 0;
        double fx = Math.floorMod(rx, 8) / 8.0, fz = Math.floorMod(rz, 8) / 8.0;
        return (int) Math.floor((a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + e * fx) * fz + 60 + 0.5);
    }

    public static void init() {
        Islands.init();
        CapitalInfill.init();
        NeoForge.EVENT_BUS.addListener(LivingRoads::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { later.clear(); curKeep = null; curCol = curLeft = 0; });
    }

    static final class Done extends SavedData {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        boolean capital;   // the chunks of the capital's roads were taken off the list once, so their junctions get laid
        static Done of(MinecraftServer sv) {
            return sv.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Done::new, Done::load), "indc_living_roads");
        }
        static Done load(CompoundTag t, HolderLookup.Provider r) {
            Done d = new Done();
            for (long k : t.getLongArray("chunks")) d.chunks.add(k);
            d.capital = t.getBoolean("capital");
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            t.putLongArray("chunks", chunks.toLongArray());
            t.putBoolean("capital", capital);
            return t;
        }
    }

    /** A chunk whose build ran past the budget: it goes on next time. Lost at a restart, then laid columns are only looked at. */
    private static long curKey;
    private static int curCol, curLeft;
    private static PlayerThings curKeep;
    private static final long BUDGET = 20_000_000L;

    /** At most one chunk every second tick, the nearest loaded one that a road crosses and that is not built yet. */
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        int tc = sv.getTickCount();
        if (!NationMap.mapMode || tc < 240 || tc % 2 != 0 || !Lanes.on("living")) return;
        ServerLevel lv = sv.overworld();
        if (lv.players().isEmpty()) return;
        try {
            Data d = data();
            Done done = Done.of(sv);
            if (!done.capital) {
                done.chunks.removeAll(d.capital);
                done.capital = true;
                done.setDirty();
            }
            if (curKeep != null) {
                if (ChunkGate.hasChunk(lv, ChunkPos.getX(curKey), ChunkPos.getZ(curKey))) { finish(lv, d, done, curKey); return; }
                curKeep = null;   // nobody is there any more: taken up again from the start later
                curCol = curLeft = 0;
            }
            for (ServerPlayer p : lv.players()) {
                if (p.level() != lv) continue;
                long best = 0, bd = Long.MAX_VALUE;
                int r = NEAR >> 4, px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4;
                for (int cx = px - r; cx <= px + r; cx++) for (int cz = pz - r; cz <= pz + r; cz++) {
                    long key = ChunkPos.asLong(cx, cz), far = (long) (cx - px) * (cx - px) + (long) (cz - pz) * (cz - pz);
                    if (far >= bd || !d.segs.containsKey(key) || done.chunks.contains(key) || later.contains(key) || !ChunkGate.hasChunk(lv, cx, cz)) continue;
                    best = key; bd = far;
                }
                if (bd == Long.MAX_VALUE) continue;
                finish(lv, d, done, best);
                return;
            }
        } catch (Exception ex) { IndComplex.LOG.error("[living] road step failed", ex); }
    }

    private static void finish(ServerLevel lv, Data d, Done done, long key) {
        Boolean whole = build(lv, d, ChunkPos.getX(key), ChunkPos.getZ(key));
        if (whole == null) return;
        if (whole) { done.chunks.add(key); done.setDirty(); }
        else later.add(key);
    }

    public static Boolean buildNow(ServerLevel lv, int cx, int cz) {
        Data d = data();
        if (!d.segs.containsKey(ChunkPos.asLong(cx, cz))) return true;
        curKeep = null;   // a half laid chunk of the ticking builder is taken up again from the start
        curCol = curLeft = 0;
        Boolean r;
        do r = build(lv, d, cx, cz); while (r == null);
        if (r) { Done done = Done.of(lv.getServer()); done.chunks.add(ChunkPos.asLong(cx, cz)); done.setDirty(); }
        return r;
    }

    /** null = out of time, call again; else whether every column was laid. */
    private static Boolean build(ServerLevel lv, Data d, int cx, int cz) {
        long start = System.nanoTime();
        CapitalInfill.fill(lv, cx, cz);
        List<Seg> segs = d.segs.get(ChunkPos.asLong(cx, cz));
        if (curKeep == null) {
            for (int i = 0; i < 256; i++) {   // generated buildings on fresh land under the road come down first
                int x = (cx << 4) + (i >> 4), z = (cz << 4) + (i & 15);
                if (column(segs, x, z) != null) net.indcomplex.world.Fresh.clear(lv, x, z, x, z);
            }
            curKeep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
            curKey = ChunkPos.asLong(cx, cz);
            curCol = curLeft = 0;
        }
        PlayerThings keep = curKeep;
        while (curCol < 256) {
            int x = (cx << 4) + (curCol >> 4), z = (cz << 4) + (curCol & 15);
            Col c = column(segs, x, z);
            if (c != null && !surface(lv, d, keep, c, x, z)) curLeft++;
            curCol++;
            if (curCol < 256 && System.nanoTime() - start > BUDGET) return null;
        }
        int left = curLeft;
        curKeep = null;
        curCol = curLeft = 0;
        for (Mark m : d.marks.getOrDefault(ChunkPos.asLong(cx, cz), List.of())) furnish(lv, d, keep, segs, m);
        if (left > 0) IndComplex.LOG.info("[living] road chunk {} {}: {} columns left, something built or owned stands there", cx, cz, left);
        return left == 0;
    }

    private static boolean offLimits(int x, int z) {
        for (int[] q : CLAIMS) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) return true;
        return false;
    }

    private static Block[] blocks(Col c) {
        int part = part(c.highway, c.off), dash = Math.floorMod((int) c.along, 8);
        if ((c.highway && c.off == 4 || !c.highway && c.off == 0) && dash < 4) return new Block[]{Blocks.DIORITE, Blocks.DIORITE_SLAB};
        if (part == LANE || !c.highway && part == MEDIAN) return new Block[]{Blocks.ANDESITE, Blocks.ANDESITE_SLAB};
        if (part == MEDIAN) return new Block[]{Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB};
        return new Block[]{Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB};
    }

    /** One column of road. False = left alone because of something that is not the world's own. */
    private static boolean surface(ServerLevel lv, Data d, PlayerThings keep, Col c, int x, int z) {
        if (offLimits(x, z)) return false;
        int lev = level(d.level, x, z);
        return lev != 0 && lay(lv, keep, c, x, z, lev, () -> pier(d, x, z));
    }

    /** Is this column part of a highway or road of highways.json? */
    public static boolean covers(int x, int z) {
        List<Seg> s = data().segs.get(ChunkPos.asLong(x >> 4, z >> 4));
        return s != null && column(s, x, z) != null;
    }

    /** The surface of a highways.json road here in half blocks (top of the road x 2); 0 = not known. */
    public static int levelAt(int x, int z) { return data().level == null ? 0 : level(data().level, x, z); }

    public static boolean lay(ServerLevel lv, PlayerThings keep, int off, double along, int x, int z, int lev) {
        return !offLimits(x, z) && lay(lv, keep, new Col(false, off, along), x, z, lev, () -> true);
    }

    private static boolean lay(ServerLevel lv, PlayerThings keep, Col c, int x, int z, int lev, java.util.function.BooleanSupplier pier) {
        boolean slab = (lev & 1) != 0;
        int y = slab ? (lev - 1) / 2 : lev / 2 - 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Block[] b = blocks(c);
        BlockState road = slab ? b[1].defaultBlockState() : b[0].defaultBlockState();
        if (lv.getBlockState(m.set(x, y, z)) == road) return true;   // laid before
        int top = Math.max(lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, y + 5);
        // down from the top: everything that would go must be the world's own, down to solid ground or water
        int ground = Integer.MIN_VALUE;
        boolean wet = false;
        for (int at = top; at > lv.getMinBuildHeight() + 1; at--) {
            BlockState s = lv.getBlockState(m.set(x, at, z));
            if (keep.keeps(m)) return false;
            if (!PlayerThings.natural(s) && !net.indcomplex.world.Natural.natural(s)) {   // jungle cocoa, moss, surface ore
                if (!wet || at >= y - 3) return false;
                ground = at; break;   // an ocean ruin far under the water: the bridge goes over it and leaves it
            }
            if (at > y) continue;
            if (!s.getFluidState().isEmpty()) wet = true;
            else if (!s.isAir() && !s.canBeReplaced() && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS)) { ground = at; break; }
        }
        for (int at = top; at > y; at--) if (!lv.getBlockState(m.set(x, at, z)).isAir()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), FLAGS);
        lv.setBlock(m.set(x, y, z), road, FLAGS);
        boolean bridge = wet || y - ground > 12;
        if (bridge) {
            lv.setBlock(m.set(x, y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), FLAGS);
            if (c.off <= 1 && Math.floorMod((int) c.along, 24) < 2 && pier.getAsBoolean())
                for (int at = y - 2; at > ground && at > lv.getMinBuildHeight() + 1; at--) lv.setBlock(m.set(x, at, z), Blocks.STONE_BRICKS.defaultBlockState(), FLAGS);
            if (part(c.highway, c.off) == EDGE) lv.setBlock(m.set(x, y + 1, z), Blocks.STONE_BRICK_WALL.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false), FLAGS);
        } else {
            for (int at = y - 1; at > ground; at--) lv.setBlock(m.set(x, at, z), Blocks.DIRT.defaultBlockState(), FLAGS);
        }
        return true;
    }

    private static boolean pier(Data d, int x, int z) {
        for (int[] q : d.nopier) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) return false;
        return true;
    }

    private static void furnish(ServerLevel lv, Data d, PlayerThings keep, List<Seg> segs, Mark m) {
        Col c = column(segs, m.x, m.z);
        int lev = level(d.level, m.x, m.z);
        if (c == null || part(c.highway, c.off) == LANE || lev == 0 || offLimits(m.x, m.z)) return;
        BlockPos base = new BlockPos(m.x, lev / 2 + (lev & 1), m.z);
        for (int i = 0; i < 7; i++) if (keep.keeps(base.above(i)) || !lv.getBlockState(base.above(i)).canBeReplaced() && !lv.getBlockState(base.above(i)).is(Blocks.STONE_BRICK_WALL)) return;
        if (m.sign == null) {
            Lamps.street((q, s) -> lv.setBlock(q, s, FLAGS), base, Direction.NORTH);
            return;
        }
        lv.setBlock(base, Blocks.OAK_SIGN.defaultBlockState(), FLAGS);
        if (!(lv.getBlockEntity(base) instanceof SignBlockEntity be)) return;
        SignText t = new SignText().setMessage(1, Component.literal(m.sign)).setMessage(2, Component.literal("this way"));
        be.setText(t, true);
        be.setText(t, false);
        be.setChanged();
        lv.sendBlockUpdated(base, be.getBlockState(), be.getBlockState(), 3);
    }
}
