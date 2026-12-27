/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.GroundWork;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.LandData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class Flat {
    private Flat() {}
    static final String PRESET = "works:flat+water";
    /** ground is filled solid this deep, open holes further; the edges slope over at most BAND blocks */
    private static final int DEEP = 8, HOLE = 32, BAND = 24;
    /** ground this far round what stays keeps its height, further round a building of the builders (its doors and gates) */
    private static final int APRON = 4, DOORS = 6;
    private static final int NONE = Integer.MIN_VALUE;
    /** set by the builders' app: how a building order that waited for the ground goes in */
    public static BiConsumer<ServerPlayer, CompoundTag> build = (p, t) -> {};

    /** "" when this plot can be made flat for free, else why not. */
    public static String why(ServerLevel lv, Claim c) {
        if (!Works.on() || !Campus.on()) return "Site works are switched off on this server.";
        if (c == null || c.kind != Claim.Kind.DEED || !LandData.get(lv.getServer()).isParcel(c.id)) return "Only land bought as an open plot is made flat.";
        if (net.indcomplex.oil.site.OilLand.isOilPlot(c)) return "This is an oil plot.";
        for (var a : net.indcomplex.area.AreaData.all()) for (var p : a.plots()) if (p.id().equals(c.key)) return "The ground of an industrial park is flat already.";
        CampusData d = CampusData.get(lv.getServer());
        var site = net.indcomplex.estate.EstateData.get(lv.getServer()).holding(c.id);
        if (d.flat.containsKey(c.id) || site != null && site.bought.contains("level:" + c.id)) return "This plot has been levelled already.";
        for (ConstructData.Site s : ConstructData.get(lv).sites.values())
            if (s.x1b >= c.x0 && s.x0b <= c.x1 && s.z1b >= c.z0 && s.z0b <= c.z1 && s.what.matches("(mine_|quarry_|oil_|refinery).*")) return "There is a mine, quarry or refinery on this plot.";
        if (Campus.orderOn(lv.getServer(), c.kind, c.id) != null) return "The builders are working on this plot already.";
        if (Campus.fortPending(lv, c.x0, c.z0, c.x1, c.z1)) return "The defense builders have not finished on this ground.";
        return "";
    }

    /** About how long it takes. */
    public static int minutes(Claim c) {
        long cols = (long) (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1);
        return (int) Math.max(2, 1 + cols * 15 / CrewRates.BLOCKS_PER_TICK / 1200);
    }

    /** Starts it. "" or why not. */
    public static String order(ServerLevel lv, Claim c, UUID owner) {
        String no = why(lv, c);
        if (!no.isEmpty()) return no;
        List<Catalogue.Firm> firms = Campus.firms();
        if (firms.isEmpty()) return "There is no builder firm on this server.";
        CampusData d = CampusData.get(lv.getServer());
        Order o = new Order();
        o.id = d.nextId++;
        o.claimKind = c.kind; o.claimId = c.id; o.firm = firms.get(0).id(); o.preset = PRESET;
        o.account = new Account(owner, "");
        o.x0 = c.x0; o.z0 = c.z0; o.x1 = c.x1; o.z1 = c.z1;
        d.orders.put(o.id, o);
        d.setDirty();
        return "";
    }

    private static boolean same(Claim a, Claim b) { return b.kind == Claim.Kind.DEED && Objects.equals(a.owner, b.owner) && Objects.equals(a.biz, b.biz); }
    /** How many blocks of border two plots share. */
    private static int border(Claim a, Claim b) {
        if (a.x1 + 1 == b.x0 || b.x1 + 1 == a.x0) return Math.max(0, Math.min(a.z1, b.z1) - Math.max(a.z0, b.z0) + 1);
        if (a.z1 + 1 == b.z0 || b.z1 + 1 == a.z0) return Math.max(0, Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0) + 1);
        return 0;
    }
    private static List<Claim> beside(ServerLevel lv, Claim c) {
        List<Claim> out = new ArrayList<>();
        for (Claim n : PropertyData.get(lv).deeds) if (n.id != c.id && same(c, n) && border(c, n) > 0) out.add(n);
        out.sort((a, b) -> border(c, b) - border(c, a));
        return out;
    }

    /** This plot and all that hang together with it by a shared border; with a height: only over plots that are flat at it. */
    private static List<Claim> joined(ServerLevel lv, Claim c, Integer level) {
        List<Claim> out = new ArrayList<>(List.of(c));
        var flat = CampusData.get(lv.getServer()).flat;
        for (int i = 0; i < out.size(); i++) for (Claim n : beside(lv, out.get(i)))
            if ((level == null || level.equals(flat.get(n.id))) && out.stream().noneMatch(q -> q.id == n.id)) out.add(n);
        return out;
    }

    /** Before the survey: false while a plot of the same land is still being made flat, for this one takes its height. */
    static boolean prepare(ServerLevel lv, Order o) {
        if (!o.slots.isEmpty()) return true;
        Claim c = Campus.claim(lv.getServer(), o.claimKind, o.claimId);
        if (c == null) return false;
        CampusData d = CampusData.get(lv.getServer());
        List<Claim> next = beside(lv, c);
        for (Claim n : joined(lv, c, null)) if (n.id != c.id) { Order w = Campus.orderOn(lv.getServer(), n.kind, n.id); if (w != null && w.flat() && w.id < o.id) return false; }
        List<int[]> rects = new ArrayList<>();
        rects.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        List<Integer> land = new ArrayList<>();
        o.slots.add(slot("level:" + c.id, new Area(c.x0, c.z0, c.x1, c.z1)));
        int level = Integer.MIN_VALUE;
        for (Claim n : next) {
            Integer y = d.flat.get(n.id);
            if (y == null || level != Integer.MIN_VALUE && y != level) continue;
            level = y;
            if (Campus.orderOn(lv.getServer(), n.kind, n.id) != null) continue;
            // the slope its edge had towards this plot is levelled too
            Area s = new Area(Math.max(n.x0, c.x0 - BAND), Math.max(n.z0, c.z0 - BAND), Math.min(n.x1, c.x1 + BAND), Math.min(n.z1, c.z1 + BAND));
            o.slots.add(slot("flatedge:" + n.id, s));
            land.add(n.id);
            o.x0 = Math.min(o.x0, s.x0()); o.z0 = Math.min(o.z0, s.z0()); o.x1 = Math.max(o.x1, s.x1()); o.z1 = Math.max(o.z1, s.z1());
        }
        // plots further on that are flat with these too: a strip that is done again must not slope down towards them
        if (level != Integer.MIN_VALUE) for (Claim n : joined(lv, c, level)) if (n.id != c.id) rects.add(new int[]{n.x0, n.z0, n.x1, n.z1});
        o.land = land.stream().mapToInt(Integer::intValue).toArray();
        o.level = new int[2 + rects.size() * 4];
        o.level[0] = Integer.MIN_VALUE; o.level[1] = level;
        for (int i = 0; i < rects.size(); i++) System.arraycopy(rects.get(i), 0, o.level, 2 + i * 4, 4);
        return true;
    }
    private static Slot slot(String key, Area a) {
        Slot s = Campus.ground("level", a.x0(), a.z0(), a.x1(), a.z1());
        s.piece = key; s.price = 0;
        return s;
    }

    static int floor(ServerLevel lv, Order o) {
        int sea = ChunkGate.sea(lv), wet = 0;
        List<Integer> dry = new ArrayList<>();
        for (int g : o.gen) if (g < sea - 1) wet++; else dry.add(g);
        // on the coast the sea stays, also beside the strips on the plots next door; a pond or a stream is filled
        boolean coast = false;
        for (int id : Arrays.copyOf(o.land, o.land.length + 1)) { var p = LandData.get(lv.getServer()).parcel(id == 0 ? o.claimId : id); coast |= p != null && p.coast(); }
        if (wet > 0 && (coast || wet * 7 > o.gen.length || openWater(lv, o, sea))) o.level[0] = sea - 1;
        if (o.level[1] != Integer.MIN_VALUE) return o.level[1];
        int[] m = {o.level[2], o.level[3], o.level[4], o.level[5]};
        int[] y = ConstructData.get(lv).sites.values().stream().filter(b -> !b.wall && b.x1b >= m[0] && b.x0b <= m[2] && b.z1b >= m[1] && b.z0b <= m[3]).mapToInt(b -> b.floorY).sorted().toArray();
        if (y.length > 0) return y[y.length / 2];
        List<int[]> road = net.indcomplex.land.PlotRoads.route(lv.getServer(), "claim:" + o.claimId);
        if (!road.isEmpty() && road.get(0).length > 2) return Math.max(sea, road.get(0)[2] / 2 - 1);
        dry.sort(null);
        return Math.max(sea, dry.isEmpty() ? sea : dry.get(dry.size() / 2));
    }

    /** Does water of this ground go on outside as open sea? For land that has no coast mark. One look out from the middle of each stretch of wet border. */
    private static boolean openWater(ServerLevel lv, Order o, int sea) {
        for (int i = 2; i + 3 < o.level.length; i += 4) for (int side = 0; side < 4; side++) {
            boolean across = side < 2;
            int a = o.level[across ? i + 1 : i], b = o.level[across ? i + 3 : i + 2], line = o.level[side == 0 ? i : side == 1 ? i + 2 : side == 2 ? i + 1 : i + 3], out = side % 2 == 0 ? -1 : 1, from = NONE;
            for (int k = a; k <= b + 1; k++) {
                int x = across ? line : k, z = across ? k : line;
                boolean wet = k <= b && Work.inBox(o, x, z) && Work.gen(o, x, z) < sea - 1;
                if (wet && from == NONE) from = k;
                if (wet || from == NONE) continue;
                int m = (from + k - 1) / 2, n = 0;
                from = NONE;
                x = across ? line : m; z = across ? m : line;
                if (GroundWork.trial == null && lv.getUncachedNoiseBiome(x >> 2, sea >> 2, z >> 2).is(net.minecraft.tags.BiomeTags.IS_OCEAN)) return true;
                for (int s = 8; s <= 48; s += 8) if (GroundWork.gen(lv, across ? x + out * s : x, across ? z : z + out * s) < sea - 1) n++;
                if (n >= 5) return true;
            }
        }
        return false;
    }

    static boolean sea(Order o, int x, int z) { return o.level.length > 0 && o.level[0] != Integer.MIN_VALUE && Work.inBox(o, x, z) && Work.gen(o, x, z) < o.level[0]; }
    private static boolean in(Order o, int x, int z) {
        for (int i = 2; i + 3 < o.level.length; i += 4) if (x >= o.level[i] && x <= o.level[i + 2] && z >= o.level[i + 1] && z <= o.level[i + 3]) return !sea(o, x, z);
        return false;
    }
    /** Flat, but level with what stays where something stays, and from there up or down one block a block. */
    static int target(Order o, int x, int z) {
        int t = plain(o, x, z);
        if (o.stands.length == 0 || !Work.inBox(o, x, z)) return t;
        if (o.ease == null) o.ease = ease(o);
        int i = Work.index(o, x, z), hi = o.ease[0][i], lo = o.ease[1][i];
        return lo > hi ? Math.floorDiv(lo + hi, 2) : Math.max(lo, Math.min(hi, t));
    }
    /** The highest and the lowest the ground of each column may be. */
    private static int[][] ease(Order o) {
        int w = o.x1 - o.x0 + 1, h = o.z1 - o.z0 + 1, far = 1 << 20;
        int[] hi = new int[w * h], lo = new int[w * h];
        Arrays.fill(hi, far); Arrays.fill(lo, -far);
        for (int k = 0; k + 2 < o.stands.length; k += 3) {
            int cx = o.stands[k] % w, cz = o.stands[k] / w, y = o.stands[k + 1], r = o.stands[k + 2];
            for (int z = Math.max(0, cz - r); z <= Math.min(h - 1, cz + r); z++) for (int x = Math.max(0, cx - r); x <= Math.min(w - 1, cx + r); x++) {
                int i = z * w + x;
                hi[i] = Math.min(hi[i], y); lo[i] = Math.max(lo[i], y);
            }
        }
        for (int pass = 0; pass < 2; pass++) for (int n = 0; n < w * h; n++) {
            int i = pass == 0 ? n : w * h - 1 - n, x = i % w, z = i / w, s = pass == 0 ? -1 : 1;
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? s : k - 2), nz = k == 0 ? z : z + s;
                if (nx < 0 || nz < 0 || nx >= w || nz >= h) continue;
                hi[i] = Math.min(hi[i], hi[nz * w + nx] + 1); lo[i] = Math.max(lo[i], lo[nz * w + nx] - 1);
            }
        }
        return new int[][]{hi, lo};
    }

    static final class Look {
        final int[] top, ground, stand, lo, hi;
        final java.util.BitSet his = new java.util.BitSet(), lava = new java.util.BitSet();
        Look(int n) { top = new int[n]; ground = new int[n]; stand = new int[n]; lo = new int[n]; hi = new int[n]; }
    }

    /** Water that keeps a field wet. */
    static boolean farmWater(ServerLevel lv, BlockPos q, BlockState s) {
        if (!s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || !lv.getFluidState(q.above()).isEmpty()) return false;
        for (BlockPos p : BlockPos.betweenClosed(q.offset(-4, 0, -4), q.offset(4, 1, 4))) if (lv.getBlockState(p).is(Blocks.FARMLAND)) return true;
        return false;
    }
    /** A path laid flat in the ground: one layer of stone, gravel or the like on earth, and not the rim of a lava pool (the Builders list asks about the same). */
    private static boolean path(ServerLevel lv, BlockPos q, BlockState s) {
        if (!s.is(BlockTags.BASE_STONE_OVERWORLD) && !s.is(net.neoforged.neoforge.common.Tags.Blocks.GRAVELS) && !s.is(BlockTags.TERRACOTTA) && !s.is(Blocks.SANDSTONE)
                && !s.is(Blocks.RED_SANDSTONE) && !s.is(Blocks.CALCITE) && !s.is(Blocks.SMOOTH_BASALT)) return false;
        BlockState over = lv.getBlockState(q.above());
        if (!over.canBeReplaced() || !over.getFluidState().isEmpty() || !lv.getBlockState(q.below()).is(BlockTags.DIRT)) return false;
        for (BlockPos p : BlockPos.betweenClosed(q.offset(-3, -2, -3), q.offset(3, 1, 3))) if (lv.getBlockState(p).is(Blocks.LAVA)) return false;
        return true;
    }

    /** The survey of one column. True: it stays as it is (a path, a road, a field's water). */
    static boolean look(ServerLevel lv, Order o, int x, int z) {
        Look l = o.look;
        int i = Work.index(o, x, z), g = o.gen[i], end = Math.max(lv.getMinBuildHeight(), Math.min(g, o.floorY) - HOLE);
        boolean stays = false, wet = false;
        l.top[i] = l.ground[i] = l.stand[i] = l.lo[i] = l.hi[i] = NONE;
        l.his.clear(i); l.lava.clear(i);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y >= end; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (Ground.soft(s)) {
                if (s.is(Blocks.LAVA)) l.lava.set(i);
                if (!wet && !s.getFluidState().isEmpty()) { wet = true; if (farmWater(lv, q, s)) { stays = true; l.stand[i] = y; } }
                if (l.top[i] != NONE && y <= g) { if (l.hi[i] == NONE) l.hi[i] = y; l.lo[i] = y; }   // a hollow with a roof
                continue;
            }
            if (s.is(BlockTags.LOGS) && y >= g - 1) continue;
            boolean earth = Ground.earth(s);
            if (l.top[i] == NONE) {
                l.top[i] = y;
                boolean road = net.indcomplex.land.PlotRoads.laidBlock(s) && net.indcomplex.land.PlotRoads.onRoad(lv, x, z) || net.indcomplex.living.road.LivingRoads.covers(x, z);
                if (road || path(lv, q, s)) { stays = true; l.stand[i] = y; }
            }
            if (l.stand[i] == NONE && (s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH))) { stays = true; l.stand[i] = y; }
            if (l.ground[i] == NONE && earth) l.ground[i] = y;
            if (!earth && y < g) { l.his.set(i); if (l.hi[i] == NONE) l.hi[i] = y; l.lo[i] = y; }
        }
        return stays;
    }

    private static void settle(ServerLevel lv, Order o) {
        Look l = o.look;
        if (l == null) return;
        int w = o.x1 - o.x0 + 1, h = o.z1 - o.z0 + 1, n = w * h;
        int[] rim = new int[n], part = new int[n];
        for (int i = 0; i < n; i++) {
            if (l.ground[i] == NONE || l.lava.get(i) || o.hard.get(i)) { rim[i] = NONE; continue; }
            int x = i % w, z = i / w;
            int[] up = {NONE, NONE, NONE, NONE};
            for (int k = 1; k <= 6; k++) {
                if (x >= k) up[0] = Math.max(up[0], l.ground[i - k]);
                if (x + k < w) up[1] = Math.max(up[1], l.ground[i + k]);
                if (z >= k) up[2] = Math.max(up[2], l.ground[i - k * w]);
                if (z + k < h) up[3] = Math.max(up[3], l.ground[i + k * w]);
            }
            int r = Math.max(Math.min(up[0], up[1]), Math.min(up[2], up[3]));
            rim[i] = r >= l.ground[i] + 2 ? r : NONE;
        }
        java.util.BitSet pit = new java.util.BitSet(), keep = new java.util.BitSet();
        java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
        for (int s = 0; s < n; s++) {
            if (rim[s] == NONE || part[s] != 0) continue;
            List<Integer> all = new ArrayList<>(List.of(s));
            part[s] = 1;
            boolean close = false;
            for (int k = 0; k < all.size(); k++) {
                int i = all.get(k);
                for (int j : around(i, w, h)) if (rim[j] != NONE && part[j] == 0) { part[j] = 1; all.add(j); }
                close |= all.size() <= 60 && near(o, o.x0 + i % w, o.z0 + i / w);
            }
            if (all.size() > 60) continue;
            for (int i : all) {
                pit.set(i);
                l.lo[i] = l.lo[i] == NONE ? l.ground[i] : Math.min(l.lo[i], l.ground[i]);
                l.hi[i] = Math.max(l.hi[i], rim[i]);
                if (close) { keep.set(i); todo.add(i); }
            }
        }
        for (int i = l.his.nextSetBit(0); i >= 0; i = l.his.nextSetBit(i + 1)) if (!keep.get(i)) { keep.set(i); todo.add(i); }
        while (!todo.isEmpty()) {
            int i = todo.poll();
            for (int j : around(i, w, h)) if (!keep.get(j) && l.hi[j] != NONE && l.lo[j] <= l.hi[i] + 1 && l.hi[j] >= l.lo[i] - 1) { keep.set(j); todo.add(j); }
        }
        for (int i = keep.nextSetBit(0); i >= 0; i = keep.nextSetBit(i + 1)) {
            // deep under everything the levelling does nothing
            if (l.hi[i] < Math.min(o.floorY, l.ground[i] == NONE ? o.floorY : l.ground[i]) - DEEP - 1) continue;
            o.hard.set(i);
            if (pit.get(i)) for (int j : around(i, w, h)) if (rim[i] - l.ground[j] == 1 && l.ground[j] != NONE) o.hard.set(j);   // the first step down
        }
        int[] site = new int[n];
        Arrays.fill(site, NONE);
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (!b.wall)
            for (int x = Math.max(o.x0, b.x0b); x <= Math.min(o.x1, b.x1b); x++) for (int z = Math.max(o.z0, b.z0b); z <= Math.min(o.z1, b.z1b); z++) site[Work.index(o, x, z)] = b.floorY;
        List<Integer> out = new ArrayList<>();
        for (int i = o.hard.nextSetBit(0); i >= 0; i = o.hard.nextSetBit(i + 1)) {
            if (sea(o, o.x0 + i % w, o.z0 + i / w)) continue;
            int y = site[i] != NONE ? site[i] : l.stand[i];
            if (y == NONE && !pit.get(i) && l.top[i] != NONE && l.top[i] == l.ground[i]) y = l.top[i];   // it is under the ground, or grows on it
            if (y == NONE) {
                int[] near = around(i, w, h).stream().filter(j -> !o.hard.get(j) && l.ground[j] != NONE).mapToInt(j -> l.ground[j]).sorted().toArray();
                if (near.length == 0) continue;
                y = near[near.length / 2];
            }
            out.add(i); out.add(y); out.add(site[i] != NONE ? DOORS : APRON);
        }
        o.stands = out.stream().mapToInt(Integer::intValue).toArray();
        o.ease = null;
        o.look = null;
    }
    private static List<Integer> around(int i, int w, int h) {
        List<Integer> out = new ArrayList<>(8);
        int x = i % w, z = i / w;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if ((dx != 0 || dz != 0) && x + dx >= 0 && x + dx < w && z + dz >= 0 && z + dz < h) out.add(i + dz * w + dx);
        return out;
    }

    /** Towards other people's land down or up to nature's height, never steeper than one block a block. */
    private static int plain(Order o, int x, int z) {
        int g = Work.gen(o, x, z), band = Math.max(CrewRates.SLOPE, Math.min(BAND, Math.abs(g - o.floorY))), d = 0;
        while (d < band && in(o, x + d + 1, z) && in(o, x - d - 1, z) && in(o, x, z + d + 1) && in(o, x, z - d - 1)) d++;
        return d >= band ? o.floorY : (int) Math.round(g + (o.floorY - g) * (d / (double) band));
    }

    /** Fills a column solid under its new surface: caves close to it, and holes that are open to the sky further down. */
    static int fill(ServerLevel lv, Order o, int x, int t, int z) {
        int n = 0;
        boolean open = true;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = t; y > t - HOLE && y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.hasBlockEntity()) break;
            if (!Ground.soft(s)) { open = false; if (y < t - DEEP) break; continue; }
            if (!open && near(o, x, z)) break;
            if (!open && y < t - DEEP) break;
            lv.setBlock(q, (y == t ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Work.FLAGS);
            n++;
        }
        BlockState top = lv.getBlockState(q.set(x, t, z));
        if (Ground.earth(top) && !top.is(BlockTags.DIRT) && !top.is(BlockTags.SAND) && !top.is(Blocks.BEDROCK)) { lv.setBlock(q, Blocks.GRASS_BLOCK.defaultBlockState(), Work.FLAGS); n++; }
        return n;
    }
    private static boolean near(Order o, int x, int z) {
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) if (Work.inBox(o, x + dx, z + dz) && o.hard.get(Work.index(o, x + dx, z + dz))) return true;
        return false;
    }

    /** The survey is done: it starts by itself. */
    static void start(MinecraftServer server, Order o) {
        settle(server.overworld(), o);
        o.state = Order.State.ACTIVE; o.cursor = 0; o.waiting = ""; o.seen = true;
        CampusData.get(server).setDirty();
    }

    static void finished(MinecraftServer server, Order o, String left) {
        CampusData d = CampusData.get(server);
        d.flat.put(o.claimId, o.floorY);
        CompoundTag t = new CompoundTag();
        t.putString("say", "Your land at " + (o.level[2] + o.level[4]) / 2 + ", " + (o.level[3] + o.level[5]) / 2 + " is flat and filled in now. " + left);
        t.putUUID("who", o.account.player());
        d.later.add(0, t);
        d.setDirty();
    }

    /** The open order that makes this ground flat, or null. */
    public static Order on(ServerLevel lv, int x0, int z0, int x1, int z1) {
        for (Order o : CampusData.get(lv.getServer()).orders.values()) if (o.open() && o.flat() && o.x1 >= x0 && o.x0 <= x1 && o.z1 >= z0 && o.z0 <= z1) return o;
        return null;
    }
    public static String status(Order o) {
        if (o.state == Order.State.SURVEY) return "looking at the ground";
        long all = 0, done = 0;
        for (Slot s : o.slots) { long n = (long) (s.x1 - s.x0 + 1) * (s.z1 - s.z0 + 1); all += n; done += s.state == Slot.State.DONE ? n : s.cursor; }
        return (all == 0 ? 0 : done * 100 / all) + "% done";
    }

    /** A building ordered on ground that is still being made flat: goes in when that is done. */
    public static void wait(ServerPlayer p, Order o, CompoundTag request) {
        CampusData d = CampusData.get(p.server);
        CompoundTag t = new CompoundTag();
        t.put("build", request.copy()); t.putUUID("who", p.getUUID()); t.putInt("order", o.id);
        // the same spot again replaces the first try
        d.later.removeIf(e -> e.contains("build") && e.getUUID("who").equals(p.getUUID()) && e.getCompound("build").getInt("x") == request.getInt("x") && e.getCompound("build").getInt("z") == request.getInt("z"));
        d.later.add(t);
        d.setDirty();
    }

    /** Now and then: land that was sold is left at once, stuck 100%-done flat orders finish immediately, and what waited for flat ground goes on for whoever is here. */
    static void tick(MinecraftServer server, CampusData d) {
        for (Order o : List.copyOf(d.orders.values())) if (o.open() && o.flat() && o.state == Order.State.ACTIVE && !o.slots.isEmpty()) {
            boolean allAtEnd = true;
            for (Slot s : o.slots) {
                if (s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED) continue;
                long total = (long) (s.x1 - s.x0 + 1) * (s.z1 - s.z0 + 1);
                if (s.cursor < total) { allAtEnd = false; break; }
            }
            if (allAtEnd) { Stepper.finishFlatNow(server, o); continue; }
        }
        for (Order o : List.copyOf(d.orders.values())) if (o.open() && o.flat() && !Stepper.ownsStill(server.overworld(), o)) {
            Claim c = Campus.claim(server, o.claimKind, o.claimId);
            if (c != null && Objects.equals(c.owner, o.account.player()) && o.state == Order.State.ACTIVE && o.slots.stream().anyMatch(s -> s.piece.startsWith("flatedge") && s.state != Slot.State.DONE && s.state != Slot.State.SKIPPED)) {
                // only the plot next door is gone: its strip is left out
                List<Claim> land = PropertyData.get(server.overworld()).deeds;
                o.land = Arrays.stream(o.land).filter(id -> land.stream().anyMatch(n -> n.id == id && n.isMember(o.account.player()))).toArray();
                for (Slot s : o.slots) if (s.piece.startsWith("flatedge:") && Arrays.stream(o.land).noneMatch(id -> s.piece.endsWith(":" + id))) s.state = Slot.State.SKIPPED;
                d.setDirty();
                if (Stepper.ownsStill(server.overworld(), o)) continue;
            }
            Crew.takeDown(server.overworld(), o);
            Crew.dismiss(server.overworld(), o);
            d.orders.remove(o.id);
            d.setDirty();
        }
        for (CompoundTag t : List.copyOf(d.later)) {
            ServerPlayer p = server.getPlayerList().getPlayer(t.getUUID("who"));
            Order o = d.orders.get(t.getInt("order"));
            if (p == null || o != null && o.open()) continue;
            d.later.remove(t);
            d.setDirty();
            if (t.contains("say")) p.sendSystemMessage(Component.literal("[Builders] " + t.getString("say").trim()).withStyle(ChatFormatting.GREEN));
            else build.accept(p, t.getCompound("build"));
        }
    }
}
