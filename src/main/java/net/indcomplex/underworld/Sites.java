/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.crime.CrimeData;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.FenceDeskBlock;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.NetworkData;
import net.indcomplex.townlife.Plot;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/** Builds faction stash sites (stash house / warehouse / compound), retrofits existing syndicate houses, pawn shops and insurgent camps, and places new sites lazily near players. */
public final class Sites {
    private Sites() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    public static void init() { }

    public static int width(int tier) { return tier == 1 ? 15 : tier == 2 ? 27 : 33; }
    public static int depth(int tier) { return tier == 1 ? 13 : tier == 2 ? 19 : 25; }
    static final Map<String, String[]> TPL = Map.of(
        "black_ledger", new String[]{"ironhaven", "counting_house_stash", "bonded_warehouse", "bonded_yard"},
        "sol_negro", new String[]{"verdant", "finca_stash", "coffee_mill_warehouse", "walled_hacienda"},
        "castellan", new String[]{"valemont", "circolo_stash", "olive_oil_warehouse", "lemon_villa"},
        "iron_street", new String[]{"ostmark", "chop_shop_stash", "salvage_warehouse", "scrapyard"},
        "tidewater", new String[]{"brinehold", "net_loft_stash", "pier_shed_warehouse", "quay_yard"},
        "dust_reckoning", new String[]{"dust_reckoning", "mud_house_stash", "mud_hall_warehouse", "desert_fort"});
    /** {nation, name, w, d} of the hand-drawn building for this faction and tier, or null. */
    static Object[] tplOf(Fac f, int tier) {
        String[] t = f == null ? null : TPL.get(f.id()); if (t == null) return null;
        try { int[] sz = net.indcomplex.world.Arch.landmarkSize(t[0], t[tier]); if (sz == null) return null; return new Object[]{t[0], t[tier], sz[0], sz[1]}; } catch (Throwable ex) { return null; }
    }
    /** Footprint {w, d}: the template's, else the old code building's. */
    public static int[] dims(Fac f, int tier) { Object[] t = tplOf(f, tier); return t != null ? new int[]{(Integer) t[2], (Integer) t[3]} : new int[]{width(tier), depth(tier)}; }
    static String kindOf(int tier) { return tier == 1 ? "stash_house" : tier == 2 ? "warehouse" : "compound"; }
    static String kindLabel(int tier) { return tier == 1 ? "stash house" : tier == 2 ? "warehouse" : "compound"; }

    static BlockState crate(boolean cash, Direction f) { return Underworld.CRATE.get().defaultBlockState().setValue(StashCrateBlock.FACING, f).setValue(StashCrateBlock.CASH, cash); }
    static BlockState desk(Direction f) { return SecBlocks.FENCE_DESK.get().defaultBlockState().setValue(FenceDeskBlock.FACING, f); }

    // ------------------------------------------------------------------ layouts (local x,z; y = 1 is the first air layer; the front faces south = +z)
    private static void layout(Plot p, Fac f, int tier, int w, int d, List<int[]> goods, List<int[]> cash, List<int[]> posts, int[] fence) {
        Block acc = f.accent();
        if (tier == 1) {
            p.fill(0, 0, 0, w - 1, 0, d - 1, Blocks.COBBLESTONE);
            p.fill(1, 0, 1, 13, 0, 11, Blocks.SMOOTH_STONE);
            p.walls(1, 1, 1, 13, 4, 11, Blocks.STONE_BRICKS);
            p.walls(1, 4, 1, 13, 4, 11, acc);
            for (int x : new int[]{1, 13}) for (int z : new int[]{1, 11}) p.fill(x, 1, z, x, 4, z, acc);
            p.fill(1, 5, 1, 13, 5, 11, Blocks.SMOOTH_STONE);
            p.air(7, 1, 11); p.air(7, 2, 11); p.door(7, 1, 11, Blocks.DARK_OAK_DOOR, S, false);
            for (int[] b : new int[][]{{4, 11}, {10, 11}, {4, 1}, {10, 1}, {1, 6}, {13, 6}}) p.set(b[0], 2, b[1], Blocks.IRON_BARS);
            p.wallSign(7, 3, 12, S, Blocks.DARK_OAK_WALL_SIGN, f.name(), "PRIVATE", "Keep out", "");
            p.set(5, 3, 12, Lamps.wall(S)); p.set(9, 3, 12, Lamps.wall(S));
            for (int x : new int[]{4, 10}) for (int z : new int[]{4, 8}) p.set(x, 4, z, Lamps.ceiling());
            for (int x : new int[]{3, 5, 9, 11}) goods.add(new int[]{x, 2});
            cash.add(new int[]{7, 2});
            p.set(2, 1, 9, Blocks.BARREL); p.set(12, 1, 9, Blocks.BARREL); p.set(2, 1, 8, Blocks.BARREL);
            p.fill(5, 1, 5, 9, 1, 7, Blocks.GRAY_CARPET);
            fence[0] = 7; fence[1] = 5;
            posts.add(new int[]{4, 7}); posts.add(new int[]{10, 7}); posts.add(new int[]{7, 9});
        } else {
            int bx1 = 4, bx2 = w - 5, bz1 = 3, bz2 = d - 6, H = tier == 2 ? 5 : 6, mx = w / 2;
            p.fill(0, 0, 0, w - 1, 0, d - 1, Blocks.GRAVEL);
            p.walls(0, 1, 0, w - 1, 3, d - 1, Blocks.IRON_BARS);
            for (int x = mx - 2; x <= mx + 2; x++) for (int y = 1; y <= 3; y++) p.air(x, y, d - 1);
            for (int x : new int[]{mx - 3, mx + 3}) { p.fill(x, 1, d - 1, x, 4, d - 1, acc); p.set(x, 5, d - 1, Blocks.LANTERN); }
            for (int x : new int[]{1, w - 2}) for (int z : new int[]{1, d - 2}) {
                p.fill(x, 1, z, x, tier == 3 ? 6 : 4, z, Blocks.STONE_BRICK_WALL); p.set(x, tier == 3 ? 7 : 5, z, Blocks.LANTERN);
            }
            p.fill(bx1, 0, bz1, bx2, 0, bz2, Blocks.SMOOTH_STONE);
            p.walls(bx1, 1, bz1, bx2, H, bz2, Blocks.LIGHT_GRAY_CONCRETE);
            p.walls(bx1, H, bz1, bx2, H, bz2, acc);
            for (int x : new int[]{bx1, bx2}) for (int z : new int[]{bz1, bz2}) p.fill(x, 1, z, x, H, z, acc);
            p.fill(bx1, H + 1, bz1, bx2, H + 1, bz2, Blocks.SMOOTH_STONE);
            p.air(mx, 1, bz2); p.air(mx, 2, bz2); p.door(mx, 1, bz2, Blocks.DARK_OAK_DOOR, S, false);
            for (int x = bx1 + 3; x < bx2; x += 4) { if (Math.abs(x - mx) > 1) { p.set(x, 3, bz2, Blocks.IRON_BARS); } p.set(x, 3, bz1, Blocks.IRON_BARS); }
            p.wallSign(mx, 3, bz2 + 1, S, Blocks.DARK_OAK_WALL_SIGN, f.name(), "PRIVATE", "Keep out", "");
            p.set(mx - 2, 3, bz2 + 1, Lamps.wall(S)); p.set(mx + 2, 3, bz2 + 1, Lamps.wall(S));
            for (int x = bx1 + 3; x < bx2; x += 5) for (int z = bz1 + 3; z < bz2; z += 4) p.set(x, H, z, Lamps.ceiling());
            int ng = tier == 2 ? 6 : 8;
            for (int i = 0; i < ng; i++) goods.add(new int[]{bx1 + 2 + i * 2, bz1 + 1});
            cash.add(new int[]{bx2 - 1, bz1 + 1}); cash.add(new int[]{bx2 - 1, bz1 + 3});
            for (int x = bx1 + 2; x <= bx1 + 8; x += 2) p.set(x, 1, bz2 - 1, Blocks.BARREL);
            p.fill(mx - 3, 1, bz1 + 5, mx + 3, 1, bz1 + 7, Blocks.GRAY_CARPET);
            fence[0] = mx; fence[1] = bz1 + 6;
            posts.add(new int[]{bx1 + 3, bz1 + 6}); posts.add(new int[]{bx2 - 3, bz1 + 6}); posts.add(new int[]{mx, bz2 - 2});
            posts.add(new int[]{mx - 5, d - 3}); posts.add(new int[]{mx + 5, d - 3});
            if (tier == 3) { posts.add(new int[]{bx1 + 3, bz2 - 3}); posts.add(new int[]{bx2 - 3, bz2 - 3}); }
        }
        furnish(p, tier, goods, cash, fence);
    }

    /** One place that puts the functional pieces at local positions (x, z; y = 1): goods crates, cash safes, the fence desk. Guard posts are passed to Underworld.spawnGuards by build(). A hand-made template can call this with its own positions in place of layout(). */
    static void furnish(Plot p, int tier, List<int[]> goods, List<int[]> cash, int[] fence) {
        for (int[] g : goods) p.set(g[0], 1, g[1], crate(false, S));
        for (int[] c : cash) p.set(c[0], 1, c[1], crate(true, tier == 1 ? S : W));
        p.set(fence[0], 1, fence[1], desk(S));
    }

    /** The blocks of the site of this tier centred on {@code at}, drawn but not built (KeepOut takes down what matches). */
    static Plot drawing(ServerLevel lv, Fac f, int tier, BlockPos at) {
        Object[] tp = tplOf(f, tier);
        int[] dm = dims(f, tier);
        Plot p = new Plot(lv, at.getX() - dm[0] / 2, at.getY(), at.getZ() - dm[1] / 2, 0, at.asLong());
        draw(p, f, tier, tp, dm[0], dm[1], new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new int[2], new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        return p;
    }

    /** The blocks of a site into the plot's list; returns the template used, or null for the code building. */
    private static Object[] draw(Plot p, Fac f, int tier, Object[] tp, int w, int d, List<int[]> goods, List<int[]> cash, List<int[]> posts, int[] fence,
                                 List<BlockPos> wGoods, List<BlockPos> wCash, List<BlockPos> wPosts) {
        ServerLevel lv = p.lv; int ox = p.ox, oy = p.oy, oz = p.oz;
        if (tp != null) {
            // BLEND: hand-drawn landmark, footprint x ox..ox+w-1, z oz..oz+d-1, ground level y=oy (deck/floor = ground block), front south; built on terrain checked flat in attempt()
            // clear trees/bushes/hill above the footprint (+2 margin) and lay a dirt bed with a grass rim so the building blends with the ground
            p.clear(-2, 1, -2, w + 1, 26, d + 1);
            p.fill(-2, -3, -2, w + 1, -1, d + 1, Blocks.DIRT); p.fill(-2, 0, -2, w + 1, 0, d + 1, Blocks.GRASS_BLOCK);
            net.indcomplex.world.Arch.Placed pl = net.indcomplex.world.Arch.landmark((x, y, z, st) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), st, null)), (String) tp[0], (String) tp[1], ox, oy, oz, S);
            if (pl == null) tp = null;
            else for (var m : pl.marks()) switch (m.kind()) {
                case "crate" -> { wGoods.add(m.pos()); p.ops.add(new Plot.Op(m.pos(), crate(false, m.facing()), null)); }
                case "crate_cash" -> { wCash.add(m.pos()); p.ops.add(new Plot.Op(m.pos(), crate(true, m.facing()), null)); }
                case "fence" -> p.ops.add(new Plot.Op(m.pos(), desk(m.facing()), null));
                case "guard" -> wPosts.add(m.pos());
                case "map_marker" -> { }
                default -> { }   // door, gate, npc_fence: the template already has them; the desk is the fence
            }
        }
        if (tp == null) layout(p, f, tier, w, d, goods, cash, posts, fence);
        return tp;
    }

    /** Builds a site of this tier centred (in x/z) on {@code at}; at.getY() is the ground level. Registers it and queues the build. */
    public static UwData.Site build(ServerLevel lv, Fac f, int tier, BlockPos at, boolean city) {
        Object[] tp = tplOf(f, tier);
        int w = tp != null ? (Integer) tp[2] : width(tier), d = tp != null ? (Integer) tp[3] : depth(tier);
        int ox = at.getX() - w / 2, oz = at.getZ() - d / 2, oy = at.getY();
        Plot p = new Plot(lv, ox, oy, oz, 0, at.asLong());
        List<int[]> goods = new ArrayList<>(), cash = new ArrayList<>(), posts = new ArrayList<>(); int[] fence = new int[2];
        List<BlockPos> wGoods = new ArrayList<>(), wCash = new ArrayList<>(), wPosts = new ArrayList<>();
        tp = draw(p, f, tier, tp, w, d, goods, cash, posts, fence, wGoods, wCash, wPosts);
        UwData data = UwData.get(lv.getServer()); Random r = new Random(at.asLong());
        UwData.Site s = new UwData.Site();
        s.id = data.newId(); s.faction = f.id(); s.tier = tier; s.kind = kindOf(tier); s.city = city;
        s.centre = new BlockPos(ox + w / 2, oy + 1, oz + d / 2).asLong(); s.radius = Math.max(tier == 1 ? 9 : tier == 2 ? 15 : 19, Math.max(w, d) / 2 + 2);
        s.goodsPot = tier == 1 ? 36000 + r.nextInt(14000) : tier == 2 ? 80000 + r.nextInt(25000) : 115000 + r.nextInt(25000);
        s.cashPot = tier == 1 ? 4000 + r.nextInt(3000) : tier == 2 ? 10000 + r.nextInt(5000) : 16000 + r.nextInt(8000);
        if (tp != null) s.guards = Math.min(wPosts.size(), 6); else s.guards = posts.size();
        s.name = f.name() + " " + kindLabel(tier);
        for (int[] g : goods) { UwData.Crate c = new UwData.Crate(); c.pos = p.wp(g[0], 1, g[1]).asLong(); s.crates.add(c); }
        for (int[] g : cash) { UwData.Crate c = new UwData.Crate(); c.pos = p.wp(g[0], 1, g[1]).asLong(); c.cash = true; s.crates.add(c); }
        for (BlockPos g : wGoods) { UwData.Crate c = new UwData.Crate(); c.pos = g.asLong(); s.crates.add(c); }
        for (BlockPos g : wCash) { UwData.Crate c = new UwData.Crate(); c.pos = g.asLong(); c.cash = true; s.crates.add(c); }
        data.sites.add(s); data.setDirty();
        BoundingBox box = new BoundingBox(ox - 1, oy - 5, oz - (tp != null ? 14 : 1), ox + w, oy + (tp != null ? 26 : 14), oz + d);
        Hooks.reservedAreas.add(box);
        final List<BlockPos> postPos = new ArrayList<>(); for (int[] q : posts) postPos.add(p.wp(q[0], 1, q[1]));
        if (tp != null) { postPos.addAll(wPosts); s.posts.clear(); for (BlockPos q : wPosts) s.posts.add(q.asLong()); }
        p.then(() -> Underworld.spawnGuards(lv, s, postPos));
        Builder.submit(lv, p, box);
        IndComplex.LOG.info("underworld: {} {} at {}", f.id(), s.kind, at.toShortString());
        return s;
    }
    /** Respawns missing guards at the standard posts of a built site. */
    static void topUpGuards(ServerLevel lv, UwData.Site s) {
        if (!s.posts.isEmpty()) { List<BlockPos> tp = new ArrayList<>(); for (long q : s.posts) { BlockPos b = BlockPos.of(q); if (ChunkGate.has(lv, b)) tp.add(b); } Collections.shuffle(tp); Underworld.spawnGuards(lv, s, tp); return; }
        int w = width(s.tier), d = depth(s.tier); BlockPos c = s.pos(); List<BlockPos> out = new ArrayList<>();
        List<int[]> posts = new ArrayList<>();
        if (s.tier == 1) { posts.add(new int[]{4, 7}); posts.add(new int[]{10, 7}); posts.add(new int[]{7, 9}); }
        else {
            int bx1 = 4, bx2 = w - 5, bz1 = 3, bz2 = d - 6, mx = w / 2;
            posts.add(new int[]{bx1 + 3, bz1 + 6}); posts.add(new int[]{bx2 - 3, bz1 + 6}); posts.add(new int[]{mx, bz2 - 2}); posts.add(new int[]{mx - 5, d - 3}); posts.add(new int[]{mx + 5, d - 3});
            if (s.tier == 3) { posts.add(new int[]{bx1 + 3, bz2 - 3}); posts.add(new int[]{bx2 - 3, bz2 - 3}); }
        }
        for (int[] q : posts) { BlockPos b = c.offset(q[0] - w / 2, 0, q[1] - d / 2); if (ChunkGate.has(lv, b)) out.add(b); }
        Collections.shuffle(out);
        Underworld.spawnGuards(lv, s, out);
    }

    // ------------------------------------------------------------------ lazy placement + retrofits (HeistUpgrade style: near players, loaded chunks only)
    private static final Random RNG = new Random();
    private static boolean toldKept;   // one log line per server run, the scan comes back every few seconds
    static void scan(MinecraftServer srv, ServerLevel lv) {
        if (lv.players().isEmpty()) return;
        retrofit(srv, lv);
        if (Builder.pending() == 0) giveBack(lv, UwData.get(srv));
        if (Builder.pending() > 1) return;
        UwData d = UwData.get(srv);
        for (ServerPlayer p : lv.players()) {
            if (p.isSpectator()) continue;
            int near = 0; BlockPos pp = p.blockPosition();
            for (UwData.Site s : d.sites) { double dx = s.pos().getX() - pp.getX(), dz = s.pos().getZ() - pp.getZ(); if (dx * dx + dz * dz < 450.0 * 450.0) near++; }
            if (near >= 4) continue;
            try { if (attempt(srv, lv, d, p)) return; } catch (Exception ex) { IndComplex.LOG.warn("underworld: placement failed", ex); }
        }
    }

    /**
     * A saved stash house, warehouse or compound on planned land that nobody has touched is taken down and dropped: only blocks its own
     * drawing put there go, a players' block stays. Looted, claimed or holding anything: left as it is.
     */
    private static void giveBack(ServerLevel lv, UwData d) {
        for (UwData.Site s : new ArrayList<>(d.sites)) {
            Fac f = Fac.get(s.faction);
            if (f == null || !s.kind.equals(kindOf(s.tier)) || s.crates.stream().anyMatch(c -> c.looted)) continue;
            BlockPos k = s.pos();   // in the zone the new map keeps, what stood all along stays (nothing new is built there)
            if (k.getX() >= -512 && k.getX() <= 1023 && k.getZ() >= -1024 && k.getZ() <= 511) continue;
            Object[] tp = tplOf(f, s.tier); int[] dm = dims(f, s.tier);
            BlockPos at = s.pos().below();
            int ox = at.getX() - dm[0] / 2, oz = at.getZ() - dm[1] / 2, oy = at.getY();
            BoundingBox box = new BoundingBox(ox - 2, oy - 5, oz - 14, ox + dm[0] + 1, oy + 26, oz + dm[1] + 1);
            if (!net.indcomplex.core.Planned.taken(lv, box) || Hooks.claimed.test(box) || !ChunkGate.ready(lv, box.minX(), box.minZ(), box.maxX(), box.maxZ())) continue;
            Plot p = new Plot(lv, ox, oy, oz, 0, at.asLong());
            draw(p, f, s.tier, tp, dm[0], dm[1], new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new int[2], new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            Map<BlockPos, BlockState> ours = new HashMap<>();
            for (Plot.Op o : p.ops) ours.put(o.pos(), o.st());
            ours.entrySet().removeIf(e -> e.getValue().isAir() || !lv.getBlockState(e.getKey()).is(e.getValue().getBlock()));
            if (ours.keySet().stream().anyMatch(q -> lv.getBlockEntity(q) instanceof net.minecraft.world.Container c && !c.isEmpty())) continue;
            for (var e : ours.entrySet()) {
                BlockPos q = e.getKey(); BlockState b = e.getValue();
                if (q.getY() <= oy && (b.is(Blocks.DIRT) || b.is(Blocks.GRASS_BLOCK))) continue;
                lv.setBlock(q, (q.getY() > oy ? Blocks.AIR : q.getY() == oy ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
            }
            for (var g : Underworld.guards(lv, s)) g.discard();
            d.sites.remove(s); d.setDirty();
            // a job against this faction with no place left to do it is called off
            if (d.sites.stream().noneMatch(o -> o.faction.equals(s.faction))) d.jobs.values().removeIf(j -> j.getString("t").equals(s.faction));
            IndComplex.LOG.info("underworld: {} at {} stood on planned land, untouched: taken down ({} blocks)", s.kind, at.toShortString(), ours.size());
        }
    }

    private static boolean attempt(MinecraftServer srv, ServerLevel lv, UwData d, ServerPlayer pl) {
        double ang = RNG.nextDouble() * Math.PI * 2, dist = 55 + RNG.nextDouble() * 60;
        int cx = (int) Math.round(pl.getX() + Math.cos(ang) * dist), cz = (int) Math.round(pl.getZ() + Math.sin(ang) * dist);
        double edge = edgeDist(lv, cx, cz);
        int tier; boolean city;
        if (edge >= 70 && edge <= 240) { tier = 1; city = true; }
        else if (edge > 330) { tier = RNG.nextInt(10) < 7 ? 2 : 3; city = false; }
        else return false;
        // faction first (from the nation at the spot), because the hand-drawn buildings differ in size
        String nation = Hooks.nationAt.at(lv, new BlockPos(cx, lv.getSeaLevel(), cz));
        List<Fac> cands = new ArrayList<>();
        for (Fac f : Fac.ALL.values()) {
            boolean home = false; if (nation != null) for (String h : f.home()) if (h.equals(nation)) home = true;
            if (home) cands.add(f);
        }
        if (cands.isEmpty()) for (Fac f : Fac.ALL.values()) if (!f.id().equals("dust_reckoning")) cands.add(f);
        Fac fac = cands.get(RNG.nextInt(cands.size()));
        int[] dm = dims(fac, tier); int w = dm[0], dd = dm[1];
        int x1 = cx - w / 2 - 3, x2 = cx + w / 2 + 3, z1 = cz - dd / 2 - 3, z2 = cz + dd / 2 + 3;
        for (int a = x1 >> 4; a <= x2 >> 4; a++) for (int b = z1 >> 4; b <= z2 >> 4; b++) if (!ChunkGate.hasChunk(lv, a, b)) return false;
        for (UwData.Site s : d.sites) { double dx = s.pos().getX() - cx, dz = s.pos().getZ() - cz; if (dx * dx + dz * dz < 220.0 * 220.0) return false; }
        CrimeData cd = CrimeData.get(srv);
        for (CrimeData.Shop sh : cd.shops) { BlockPos f = BlockPos.of(sh.front); if (Math.abs(f.getX() - cx) < 100 && Math.abs(f.getZ() - cz) < 100) return false; }
        for (CrimeData.Camp c : cd.camps) { BlockPos f = BlockPos.of(c.centre); if (Math.abs(f.getX() - cx) < 110 && Math.abs(f.getZ() - cz) < 110) return false; }
        try { for (var s : net.indcomplex.heists.HeistData.get(srv).sites) { BoundingBox b = s.box(); if (b.intersects(new BoundingBox(x1 - 30, b.minY(), z1 - 30, x2 + 30, b.maxY(), z2 + 30))) return false; } } catch (Throwable ignored) { }
        try { for (var l : NetworkData.get(srv).locs) { BlockPos q = l.pad(); if (Math.abs(q.getX() - cx) < 60 && Math.abs(q.getZ() - cz) < 60) return false; } } catch (Throwable ignored) { }
        BoundingBox fp = new BoundingBox(x1, lv.getMinBuildHeight(), z1, x2, lv.getMaxBuildHeight(), z2);
        if (Hooks.reserved(fp) || KeepOut.near(lv, fp)) return false;
        BoundingBox all = new BoundingBox(x1, lv.getMinBuildHeight(), z1 - 11, x2, lv.getMaxBuildHeight(), z2);   // the template's forecourt too
        if (net.indcomplex.core.Planned.onLand(fp) || net.indcomplex.core.Planned.taken(lv, all)) {   // planned land stays free; another random spot is tried on a later scan
            if (!toldKept) { toldKept = true; IndComplex.LOG.info("underworld: the spot at {}, {} is on planned land, no site is built there", cx, cz); }
            return false;
        }
        if (nearRoad(lv, cx, cz, Math.max(w, dd) / 2 + 30)) return false;
        PropertyData pd = null; try { pd = PropertyData.get(lv); } catch (Throwable ignored) { }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE; List<Integer> hs = new ArrayList<>();
        for (int x = x1; x <= x2; x += 3) for (int z = z1; z <= z2; z += 3) {
            if (pd != null && (pd.claimAt(x, z) != null || pd.inPark(x, z))) return false;
            int g = Builder.ground(lv, x, z); if (g == Integer.MIN_VALUE) return false;
            hs.add(g); lo = Math.min(lo, g); hi = Math.max(hi, g);
        }
        if (hi - lo > (tier == 1 ? 3 : 4)) return false;
        Collections.sort(hs); int by = hs.get(hs.size() / 2);
        BlockPos at = new BlockPos(cx, by, cz);
        build(lv, fac, tier, at, city);
        return true;
    }

    /** Distance from (x,z) to the edge of the nearest settlement: map sites in the nations map, else the spawn town. */
    static double edgeDist(ServerLevel lv, int x, int z) {
        double best = 1e18;
        if (NationMap.active(lv)) { for (NationMap.Site s : NationMap.get().sites) best = Math.min(best, Math.hypot(s.x() - x, s.z() - z) - Math.max(s.w(), s.d()) / 2.0); }
        else { BlockPos t = Hooks.townCenter.get(lv); best = Math.hypot(t.getX() - x, t.getZ() - z) - 120; }
        return best;
    }
    static boolean nearRoad(ServerLevel lv, int x, int z, int r) {
        if (!NationMap.active(lv)) return false;
        NationMap m = NationMap.get();
        for (var lines : List.of(m.roads, m.rails())) for (NationMap.Line l : lines) {
            int[][] pts = l.pts(); if (pts == null) continue;
            for (int i = 0; i + 1 < pts.length; i++) {
                int[] a = pts[i], b = pts[i + 1];
                if (Math.max(a[0], b[0]) < x - r || Math.min(a[0], b[0]) > x + r || Math.max(a[1], b[1]) < z - r || Math.min(a[1], b[1]) > z + r) continue;
                double dx = b[0] - a[0], dz = b[1] - a[1], len2 = dx * dx + dz * dz;
                double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len2));
                double px = a[0] + t * dx - x, pz = a[1] + t * dz - z;
                if (px * px + pz * pz < (double) r * r) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ retrofits for worlds that already have syndicate houses / pawn shops / insurgent camps
    private static void retrofit(MinecraftServer srv, ServerLevel lv) {
        if (Builder.pending() > 0) return;
        UwData d = UwData.get(srv); CrimeData cd = CrimeData.get(srv);
        for (CrimeData.Shop sh : new ArrayList<>(cd.shops)) {
            String key = "shop:" + sh.front; if (d.retro.contains(key)) continue;
            BlockPos f = BlockPos.of(sh.front);
            if (!near(lv, f, 110) || !ChunkGate.around(lv, f)) continue;
            if (sh.type.equals("syndicate")) house(lv, d, f, key);
            else if (sh.type.equals("pawn")) pawn(lv, d, f, key);
        }
        for (CrimeData.Camp c : new ArrayList<>(cd.camps)) {
            String key = "camp:" + c.centre; if (d.retro.contains(key)) continue;
            BlockPos ce = BlockPos.of(c.centre);
            if (!near(lv, ce, 110)) continue;
            camp(lv, d, ce, key, c.name);
        }
    }
    private static boolean near(ServerLevel lv, BlockPos p, int r) { for (ServerPlayer q : lv.players()) if (q.distanceToSqr(p.getX(), p.getY(), p.getZ()) < (double) r * r) return true; return false; }
    private static boolean builtDoor(ServerLevel lv, BlockPos p) { return ChunkGate.has(lv, p) && lv.getBlockState(p).getBlock() instanceof DoorBlock; }

    private static void house(ServerLevel lv, UwData d, BlockPos f, String key) {
        if (!builtDoor(lv, new BlockPos(f.getX(), f.getY(), f.getZ() - 2))) return;
        BlockPos c = new BlockPos(f.getX(), f.getY(), f.getZ() - 8);
        UwData.Site s = new UwData.Site(); s.id = d.newId(); s.faction = "black_ledger"; s.tier = 1; s.kind = "syndicate_house"; s.city = true;
        s.centre = c.asLong(); s.radius = 12; s.guards = 0; s.name = "Black Ledger hideout";
        Random r = new Random(f.asLong()); s.goodsPot = 40000 + r.nextInt(12000); s.cashPot = 5000 + r.nextInt(3000);
        int[][] spots = {{8, 5, 0}, {10, 5, 0}, {12, 5, 0}, {6, 5, 1}};
        for (int[] q : spots) {
            BlockPos at = new BlockPos(f.getX() - 10 + q[0], f.getY(), f.getZ() - 18 + q[1]);
            if (!ChunkGate.has(lv, at) || !lv.getBlockState(at).isAir() || lv.getBlockState(at.below()).isAir()) continue;
            lv.setBlock(at, crate(q[2] == 1, S), 3);
            UwData.Crate cr = new UwData.Crate(); cr.pos = at.asLong(); cr.cash = q[2] == 1; s.crates.add(cr);
        }
        d.retro.add(key); d.setDirty();
        if (!s.crates.isEmpty()) { d.sites.add(s); IndComplex.LOG.info("underworld: retrofitted syndicate house at {} ({} crates)", f.toShortString(), s.crates.size()); }
    }
    private static void pawn(ServerLevel lv, UwData d, BlockPos f, String key) {
        if (!builtDoor(lv, new BlockPos(f.getX(), f.getY(), f.getZ() - 2))) return;
        BlockPos at = new BlockPos(f.getX() - 2, f.getY(), f.getZ() - 10);
        if (ChunkGate.has(lv, at) && lv.getBlockState(at).isAir() && !lv.getBlockState(at.below()).isAir()) lv.setBlock(at, desk(S), 3);
        d.retro.add(key); d.setDirty();
    }
    private static void camp(ServerLevel lv, UwData d, BlockPos c, String key, String name) {
        UwData.Site s = new UwData.Site(); s.id = d.newId(); s.faction = "dust_reckoning"; s.tier = 2; s.kind = "camp"; s.city = false;
        s.centre = c.asLong(); s.radius = 26; s.guards = 0; s.name = name == null || name.isEmpty() ? "Dust Reckoning camp" : name;
        Random r = new Random(c.asLong()); s.goodsPot = 75000 + r.nextInt(25000); s.cashPot = 9000 + r.nextInt(5000);
        List<BlockPos> used = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BlockPos at = freeSpot(lv, c, r, used); if (at == null) break; used.add(at);
            if (i < 4 || i == 4) { boolean cash = i == 4; lv.setBlock(at, crate(cash, S), 3); UwData.Crate cr = new UwData.Crate(); cr.pos = at.asLong(); cr.cash = cash; s.crates.add(cr); }
            else lv.setBlock(at, desk(S), 3);
        }
        d.retro.add(key); d.setDirty();
        if (!s.crates.isEmpty()) { d.sites.add(s); IndComplex.LOG.info("underworld: retrofitted insurgent camp at {} ({} crates)", c.toShortString(), s.crates.size()); }
    }
    private static BlockPos freeSpot(ServerLevel lv, BlockPos c, Random r, List<BlockPos> used) {
        for (int t = 0; t < 120; t++) {
            int dx = r.nextInt(41) - 20, dz = r.nextInt(41) - 20;
            if (Math.abs(dx) < 5 && Math.abs(dz) < 5) continue;
            BlockPos g = new BlockPos(c.getX() + dx, c.getY(), c.getZ() + dz), at = g.above();
            if (!ChunkGate.has(lv, at)) continue;
            BlockState below = lv.getBlockState(g);
            if (below.isAir() || !below.getFluidState().isEmpty() || !lv.getBlockState(at).isAir() || !lv.getBlockState(at.above()).isAir()) continue;
            boolean close = false; for (BlockPos u : used) if (u.distSqr(at) < 9) close = true;
            if (close) continue;
            return at;
        }
        return null;
    }
}
