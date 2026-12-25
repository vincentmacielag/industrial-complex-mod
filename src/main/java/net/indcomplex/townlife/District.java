/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Plans streets and lots around a settlement and queues buildings one per tick. */
public final class District {
    public enum Type {
        COTTAGE(7, 8, 3), HOUSE(9, 10, 4), ROW(15, 10, 3), APART(13, 12, 0), STORE(9, 9, 0), CAFE(11, 9, 0), LAUNDRY(7, 9, 4), PARK(17, 17, 0);
        final int w, d, back; Type(int w, int d, int back) { this.w = w; this.d = d; this.back = back; }
    }
    /** Dev: every building placed this session, so `/indctown tour <i> <lx> <ly> <lz> [out]` can step inside it. */
    public record Tour(String type, Plot plot, int w, int d) {}
    public static final List<Tour> TOUR = new ArrayList<>();
    static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    final ServerLevel lv; final BlockPos center; final String nation, kind, townName; final Style.Set set;
    final List<BoundingBox> claimed = new ArrayList<>();
    final int target; final int halfRoad;
    int built = 0, builtOnAvenue = 0, fails = 0, avenueIdx = 0, side = 0; double cursor; int parkCount = 0;
    final List<int[]> avenues = new ArrayList<>();
    int avStart, avLen, nAv; boolean chosen = false; int roadAv = -1, gateWait = 0; Type held;
    long seed; boolean finished, announced;
    BiConsumer<District, String> onFinish;
    final Rand rnd;
    /** resume034: counts its draws, so a planner taken up again goes on with the very numbers the first one would have had. */
    static final class Rand extends java.util.Random {
        long draws;
        Rand(long seed) { super(seed); }
        @Override protected int next(int bits) { draws++; return super.next(bits); }
    }
    int idle = 0;

    public District(ServerLevel lv, BlockPos center, String nation, String kind, long seed, int radius, String townName) {
        this.lv = lv; this.center = center; this.nation = nation; this.kind = kind; this.seed = seed; this.townName = townName;
        this.rnd = new Rand(seed);
        Style.init();
        this.set = Style.forNation(nation, biomeStyle(lv, center));
        boolean capital = kind.equals("capital"), spawn = kind.equals("spawn");
        target = capital ? 20 : spawn ? 20 : kind.equals("village") ? 4 : 8;
        halfRoad = spawn ? 3 : 1;
        avStart = capital ? 76 : spawn ? 62 : radius + 4;
        avLen = capital ? 70 : spawn ? 64 : kind.equals("village") ? 40 : 56;
        nAv = capital ? 4 : spawn ? 3 : kind.equals("village") ? 1 : 2;
        onRoad = spawn && net.indcomplex.world.SpawnRoads.active(lv);
        if (onRoad) { avStart = net.indcomplex.world.SpawnRoads.HOUSES_START; avLen = net.indcomplex.world.SpawnRoads.HOUSES_LEN; nAv = 1; }
    }
    /** The spawn town's houses stand along the west road (world/SpawnRoads), which is there already. */
    private final boolean onRoad;

    /** Picks the avenue directions by terrain at their starts (try all four, keep the best). False while those chunks are still generating. */
    boolean chooseAvenues() {
        boolean spawn = kind.equals("spawn"), ready = true;
        for (int d = 0; d < 4; d++) {
            if (spawn && d == 0 || onRoad && DIRS[d][0] != -1) continue;
            int bx = center.getX() + DIRS[d][0] * avStart, bz = center.getZ() + DIRS[d][1] * avStart;
            if (!net.indcomplex.core.ChunkGate.ready(lv, bx - 3, bz - 3, bx + 3, bz + 3)) ready = false;
        }
        if (!ready && ++gateWait < 1200) return false;
        gateWait = 0;
        List<int[]> opts = new ArrayList<>();
        for (int d = 0; d < 4; d++) {
            if (spawn && d == 0 || onRoad && DIRS[d][0] != -1) continue;               // east is reserved for the industrial park
            int bx = center.getX() + DIRS[d][0] * avStart, bz = center.getZ() + DIRS[d][1] * avStart;
            Builder.Site s = Builder.checkRect(lv, bx - 3, bz - 3, bx + 3, bz + 3, 4);
            opts.add(new int[]{d, avStart, avLen, s == null ? 1 : 0});
        }
        opts.sort((a, b) -> Integer.compare(a[3], b[3]));
        for (int[] o : opts) { if (avenues.size() >= nAv) break; if (o[3] == 0) avenues.add(o); }
        if (avenues.isEmpty() && !opts.isEmpty()) avenues.add(opts.get(0));
        if (!avenues.isEmpty()) cursor = avenues.get(0)[1] + 3;
        chosen = true;
        return true;
    }

    boolean roadReady(int[] av) {
        int[] a = pos(av[0], av[1] - 8, -(halfRoad + 6)), b = pos(av[0], av[1] + av[2] + 4, halfRoad + 6);
        return net.indcomplex.core.ChunkGate.ready(lv, a[0], a[1], b[0], b[1]);
    }

    static String biomeStyle(ServerLevel lv, BlockPos p) {
        String id = lv.getBiome(p).unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (id.contains("desert")) return "desert";
        if (id.contains("badlands") || id.contains("mesa")) return "mesa";
        if (id.contains("snow") || id.contains("ice") || id.contains("frozen") || id.contains("taiga") || id.contains("grove")) return "snow";
        if (id.contains("swamp") || id.contains("mangrove")) return "swamp";
        if (id.contains("jungle")) return "jungle";
        if (id.contains("beach") || id.contains("ocean") || id.contains("river")) return "coast";
        return "temperate";
    }

    // world position on an avenue
    int[] pos(int dir, double u, double v) {
        int[] d = DIRS[dir]; int sx = -d[1], sz = d[0];
        return new int[]{(int) Math.floor(center.getX() + d[0] * u + sx * v), (int) Math.floor(center.getZ() + d[1] * u + sz * v)};
    }

    Type pick() {
        int r = rnd.nextInt(100);
        boolean big = !kind.equals("village");
        if (parkCount == 0 && built >= 3 && (kind.equals("capital") || kind.equals("spawn") || kind.equals("town"))) { return Type.PARK; }
        if (big && r < 12) return Type.APART;
        if (r < 24) return Type.ROW;
        if (r < 34) return Type.STORE;
        if (r < 42) return Type.CAFE;
        if (r < 48) return Type.LAUNDRY;
        if (r < 70) return Type.HOUSE;
        return Type.COTTAGE;
    }

    /** One planning step (one building attempt). Returns false when done. */
    public boolean step() {
        if (finished) return false;
        if (!chosen) { chooseAvenues(); return true; }
        if (built >= target || avenueIdx >= avenues.size() || fails > 120) { finish(); return false; }
        int[] av = avenues.get(avenueIdx);
        int dir = av[0], end = av[1] + av[2];
        int perAv = (target + 2 * avenues.size() - 1) / (2 * avenues.size());   // per avenue SIDE, so every avenue gets buildings
        if (cursor > end || builtOnAvenue >= perAv) {
            if (side == 0) { side = 1; builtOnAvenue = 0; cursor = av[1] + 3; } else { side = 0; builtOnAvenue = 0; avenueIdx++; if (avenueIdx < avenues.size()) cursor = avenues.get(avenueIdx)[1] + 3; }
            return true;
        }
        if (cursor == av[1] + 3 && side == 0 && roadAv != avenueIdx) {
            if (!roadReady(av) && ++gateWait < 1200) return true;
            gateWait = 0; buildRoad(av); roadAv = avenueIdx;
        }
        Type t = held != null ? held : pick(); held = null;
        int sgn = side == 0 ? 1 : -1;
        int fr = halfRoad + 5;                     // |v| of the facade line
        int u0 = (int) Math.round(cursor), u1 = u0 + t.w - 1;
        int v0 = fr, v1 = fr + t.d - 1;
        if (t == Type.PARK) { fr = halfRoad + 2; v0 = fr; v1 = fr + t.d - 1; }
        // body rectangle in world coordinates
        int[] a = pos(dir, u0, sgn * v0), b = pos(dir, u1, sgn * v1);
        int bminX = Math.min(a[0], b[0]), bmaxX = Math.max(a[0], b[0]), bminZ = Math.min(a[1], b[1]), bmaxZ = Math.max(a[1], b[1]);
        // local +z points away from the street: world normal n = side vector * sgn
        int nx = -DIRS[dir][1] * sgn, nz = DIRS[dir][0] * sgn;
        int rot = nz > 0 ? 0 : nx < 0 ? 1 : nz < 0 ? 2 : 3;
        int ox = rot == 0 ? bminX : rot == 1 ? bmaxX : rot == 2 ? bmaxX : bminX;
        int oz = rot == 0 ? bminZ : rot == 1 ? bminZ : rot == 2 ? bmaxZ : bmaxZ;
        int front = t == Type.PARK ? 0 : 3;
        // full footprint (yards) in world coordinates
        BoundingBox fp = new BoundingBox(bminX - 2, 0, bminZ - 2, bmaxX + 2, 0, bmaxZ + 2);
        // extend toward the street by the front yard and away by the back yard
        BoundingBox full = ext(fp, nx, nz, front - 3, t.back + 1);
        BoundingBox res = new BoundingBox(full.minX(), -64, full.minZ(), full.maxX(), 320, full.maxZ());
        boolean bad = Hooks.reserved(res) || net.indcomplex.core.Planned.onLand(res) || net.indcomplex.core.Planned.taken(lv, res);   // planned airport, park and yard land stays free
        for (BoundingBox c : claimed) if (c.intersects(res)) { bad = true; break; }
        if (!bad && TownData.get(lv).overlaps(res)) bad = true;
        // also keep out of the other avenues' road corridors
        if (!bad && !net.indcomplex.core.ChunkGate.ready(lv, full.minX(), full.minZ(), full.maxX(), full.maxZ()) && ++gateWait < 1200) { held = t; return true; }
        gateWait = 0;
        Builder.Site site = bad ? null : Builder.checkRect(lv, full.minX(), full.minZ(), full.maxX(), full.maxZ(), onRoad ? 20 : 3);
        if (site == null) { if (fails < 40) net.indcomplex.IndComplex.LOG.info("townlife: lot rejected {} {} bad={} why={} res={}", kind, t, bad, Builder.lastReason, res); cursor += 4; fails++; return true; }
        // an off-by-one on the road side: keep the kerb-side yard on the road's ground level
        claimed.add(res);
        long s2 = seed * 31 + built * 7919L + u0;
        net.minecraft.nbt.CompoundTag spec = Unfinished.site("house", center, nation);
        spec.putString("kind", t.name()); spec.putString("town", townName);
        spec.putInt("ox", ox); spec.putInt("by", site.baseY()); spec.putInt("oz", oz); spec.putInt("rot", rot);
        spec.putLong("seed", s2); spec.putInt("built", built);
        Plot p = housePlot(lv, spec);
        if (t == Type.PARK) parkCount++;
        Builder.submit(lv, p, full, spec);
        TownData.get(lv).addBox(full);
        TOUR.add(new Tour(t.name(), p, t.w, t.d));
        built++; builtOnAvenue++;
        net.indcomplex.IndComplex.LOG.info("townlife: BUILT #{} {} av={} dir={} side={} origin=({},{},{}) rot={} body=[{},{} .. {},{}]", built, t, avenueIdx, dir, side, ox, site.baseY(), oz, rot, bminX, bminZ, bmaxX, bmaxZ);
        cursor += t.w + (t == Type.PARK ? 2 : 2 + rnd.nextInt(2));
        return true;
    }

    /** The one place a house plan is made, for a new one and for one taken up again after a restart. */
    static Plot housePlot(ServerLevel lv, net.minecraft.nbt.CompoundTag s) {
        Style.init();
        BlockPos center = BlockPos.of(s.getLong("c"));
        String nation = Unfinished.nation(s);
        Style.Set set = Style.forNation(nation, biomeStyle(lv, center));
        Plot p = new Plot(lv, s.getInt("ox"), s.getInt("by"), s.getInt("oz"), s.getInt("rot"), s.getLong("seed"));
        Houses.Ctx ctx = new Houses.Ctx(set, set.pick(p.h(3, 5) + s.getInt("built")), nation, s.getString("town"));
        switch (Type.valueOf(s.getString("kind"))) {
            case COTTAGE -> Houses.cottage(p, ctx);
            case HOUSE -> Houses.house2(p, ctx);
            case ROW -> Houses.townhouses(p, ctx);
            case APART -> Houses.apartments(p, ctx);
            case STORE -> Houses.store(p, ctx);
            case CAFE -> Houses.cafe(p, ctx);
            case LAUNDRY -> Houses.laundromat(p, ctx);
            case PARK -> Houses.park(p, ctx);
        }
        return p;
    }

    // ------------------------------------------------------------------ resume034: the planner, kept over a restart
    int radius;
    net.minecraft.nbt.CompoundTag state() {
        net.minecraft.nbt.CompoundTag t = Unfinished.site("plan", center, nation);
        t.putString("kind", kind); t.putString("town", townName); t.putLong("seed", seed); t.putInt("radius", radius);
        t.putBoolean("chosen", chosen);
        int[] av = new int[avenues.size() * 4];
        for (int i = 0; i < avenues.size(); i++) System.arraycopy(avenues.get(i), 0, av, i * 4, 4);
        t.putIntArray("avenues", av);
        t.putInt("avenueIdx", avenueIdx); t.putInt("side", side); t.putDouble("cursor", cursor);
        t.putInt("onAvenue", builtOnAvenue); t.putInt("built", built); t.putInt("fails", fails);
        t.putInt("roadAv", roadAv); t.putInt("parks", parkCount);
        t.putLong("draws", rnd.draws);
        if (held != null) t.putString("held", held.name());
        return t;
    }
    void load(net.minecraft.nbt.CompoundTag t) {
        chosen = t.getBoolean("chosen");
        int[] av = t.getIntArray("avenues");
        for (int i = 0; i + 3 < av.length; i += 4) avenues.add(new int[]{av[i], av[i + 1], av[i + 2], av[i + 3]});
        avenueIdx = t.getInt("avenueIdx"); side = t.getInt("side"); cursor = t.getDouble("cursor");
        builtOnAvenue = t.getInt("onAvenue"); built = t.getInt("built"); fails = t.getInt("fails");
        roadAv = t.getInt("roadAv"); parkCount = t.getInt("parks");
        while (rnd.draws < t.getLong("draws")) rnd.nextInt();
        if (t.contains("held")) held = Type.valueOf(t.getString("held"));
        // the streets already laid stay closed to houses
        if (!onRoad) for (int i = 0; i <= roadAv && i < avenues.size(); i++) claimed.add(corridor(avenues.get(i)));
    }
    private BoundingBox corridor(int[] av) {
        int[] a = pos(av[0], av[1] - 4, -halfRoad), b = pos(av[0], av[1] + av[2], halfRoad);
        return new BoundingBox(Math.min(a[0], b[0]), -64, Math.min(a[1], b[1]), Math.max(a[0], b[0]), 320, Math.max(a[1], b[1]));
    }

    static BoundingBox ext(BoundingBox b, int nx, int nz, int toStreet, int away) {
        int minX = b.minX(), maxX = b.maxX(), minZ = b.minZ(), maxZ = b.maxZ();
        // away direction = (nx,nz); street direction = -(nx,nz)
        if (nx > 0) { maxX += away; minX -= toStreet; } else if (nx < 0) { minX -= away; maxX += toStreet; }
        if (nz > 0) { maxZ += away; minZ -= toStreet; } else if (nz < 0) { minZ -= away; maxZ += toStreet; }
        return new BoundingBox(minX, 0, minZ, maxX, 0, maxZ);
    }

    // ------------------------------------------------------------------ road
    void buildRoad(int[] av) {
        int dir = av[0];
        int u0 = av[1] - 4, u1 = av[1] + av[2];
        if (onRoad) { net.indcomplex.traffic.RoadNet.captureStreet(lv, "town", kind + " street", net.indcomplex.world.SpawnRoads.westRoadPoints(lv, center, u0, u1), halfRoad * 2 + 1); return; }
        Block road = set.road(), walk = set.walk();
        int corridorHalf = halfRoad + 1;
        int minx = Integer.MAX_VALUE, maxx = Integer.MIN_VALUE, minz = Integer.MAX_VALUE, maxz = Integer.MIN_VALUE;
        for (int[] c : new int[][]{pos(dir, u0, -corridorHalf), pos(dir, u1, corridorHalf)}) { minx = Math.min(minx, c[0]); maxx = Math.max(maxx, c[0]); minz = Math.min(minz, c[1]); maxz = Math.max(maxz, c[1]); }
        BoundingBox corridor = new BoundingBox(minx, -64, minz, maxx, 320, maxz);
        { int[] c1 = pos(dir, u0, -halfRoad), c2 = pos(dir, u1, halfRoad); corridor = new BoundingBox(Math.min(c1[0], c2[0]), -64, Math.min(c1[1], c2[1]), Math.max(c1[0], c2[0]), 320, Math.max(c1[1], c2[1])); }
        // lay the road as its own Plot (rot 0, world frame): place blocks at the ground height per column
        Plot rp = new Plot(lv, 0, 0, 0, 0, seed + 77);
        int lastY = Integer.MIN_VALUE;
        java.util.List<int[]> trafficPts = new java.util.ArrayList<>();
        for (int u = u0; u <= u1; u++) {
            int[] mid = pos(dir, u, 0);
            for (int cx = (mid[0] - 4) >> 4; cx <= (mid[0] + 4) >> 4; cx++) for (int cz = (mid[1] - 4) >> 4; cz <= (mid[1] + 4) >> 4; cz++) lv.getChunk(cx, cz);
            int g = Builder.ground(lv, mid[0], mid[1]);
            if (g == Integer.MIN_VALUE && !lv.getFluidState(new BlockPos(mid[0], lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, mid[0], mid[1]) - 1, mid[1])).isEmpty()) {
                if (lastY == Integer.MIN_VALUE) continue;
                break;   // the street ends at the shore: it used to run on over the sea like a jetty to nowhere
            }
            if (g == Integer.MIN_VALUE) { if (lastY == Integer.MIN_VALUE) continue; g = lastY; }
            if (lastY != Integer.MIN_VALUE) g = Math.max(lastY - 1, Math.min(lastY + 1, g));
            lastY = g;
            trafficPts.add(new int[]{mid[0], mid[1], g + 1});
            for (int v = -corridorHalf; v <= corridorHalf; v++) {
                int[] w = pos(dir, u, v);
                BoundingBox cell = new BoundingBox(w[0], -64, w[1], w[0], 320, w[1]);
                if (Hooks.reserved(cell) || net.indcomplex.core.Planned.onLand(cell) || net.indcomplex.core.Planned.taken(lv, cell, false)) continue;   // a player's claim too
                int av2 = Math.abs(v);
                Block b = av2 <= halfRoad ? road : av2 == halfRoad + 1 ? walk : null;
                if (b == null) continue;
                if (av2 <= halfRoad && halfRoad >= 3 && av2 == 0 && u % 4 < 2) b = Blocks.YELLOW_CONCRETE;
                rp.ops.add(new Plot.Op(new BlockPos(w[0], g, w[1]), b.defaultBlockState(), null));
                for (int y = 1; y <= 3; y++) rp.ops.add(new Plot.Op(new BlockPos(w[0], g + y, w[1]), Blocks.AIR.defaultBlockState(), null));
            }
            if (u % 11 == 5) for (int sgn : new int[]{1, -1}) {
                if ((u / 11 % 2 == 0) != (sgn > 0)) continue;
                int[] w = pos(dir, u, sgn * (halfRoad + 1));
                if (Hooks.claimed.test(new BoundingBox(w[0], -64, w[1], w[0], 320, w[1]))) continue;   // no lamp on a player's claim
                for (int y = 1; y <= 3; y++) rp.ops.add(new Plot.Op(new BlockPos(w[0], g + y, w[1]), set.lampPost().defaultBlockState(), null));
                rp.ops.add(new Plot.Op(new BlockPos(w[0], g + 4, w[1]), Blocks.LANTERN.defaultBlockState(), null));
            }
        }
        RoadJob.queue(lv, rp);
        net.indcomplex.traffic.RoadNet.captureStreet(lv, nation == null ? "town" : nation, kind + " street", trafficPts, halfRoad * 2 + 1);
        claimed.add(corridor);
    }

    /** Roads: ops already hold absolute coordinates, no foundation phase. */
    static final class RoadJob {
        static void queue(ServerLevel lv, Plot p) {
            net.minecraft.nbt.CompoundTag spec = new net.minecraft.nbt.CompoundTag();
            spec.putString("t", "road"); spec.putInt("by", p.oy);
            Builder.writeOps(spec, "ops", p.ops);
            Builder.submit(lv, p, null, spec);
        }
    }

    void finish() {
        finished = true;
        net.indcomplex.IndComplex.LOG.info("townlife: district {} finished built={} fails={}", kind, built, fails);
        if (onFinish != null) onFinish.accept(this, kind);
    }
}
