/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.indcomplex.property.Property;
import net.indcomplex.property.PropertyData;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.world.Blend;
import net.indcomplex.world.Natural;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

public final class AirCheck {
    /** how far the blend ring of an airstrip can reach (Airports.blendSpec) */
    static final int RING = 56;
    private static final int WINDOW = 12;
    private static final long BUDGET = 6_000_000L;

    final Ap a;
    private final LongArrayList todo = new LongArrayList();
    private final int total;
    private final LongOpenHashSet ownBoards = new LongOpenHashSet();
    private final List<Claim> claims = new ArrayList<>();
    private int ticks;
    /** what lies below the build and is nature's: kept over the whole check for its count */
    private AirGen deep;
    /** lowest y the plan writes, per column */
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap plan;
    /** set when something stands in the way */
    String held;

    AirCheck(ServerLevel lv, AirData d, Ap a) {
        this.a = a;
        plan = Airports.planDepth(a);
        LongOpenHashSet have = d.of(a.id);
        for (long k : area(a)) if (!have.contains(k)) todo.add(k);
        todo.sort(null);
        total = todo.size();
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (Claim c : pd.exts) {
            if (c.owner != null && !Airports.mine(c, a)) claims.add(c);
        }
        for (Claim c : pd.lots.values()) if (c.owner != null) claims.add(c);
        for (Claim c : pd.deeds) if (c.owner != null) claims.add(c);
        ownBoards.addAll(d.drop);
    }

    private static LongOpenHashSet area(Ap a) {
        LongOpenHashSet s = new LongOpenHashSet(Airports.chunks(a));
        if (Airports.blendOn(a)) {
            int e = RING + 2;
            for (int cx = (a.fp[0] - e) >> 4; cx <= (a.fp[2] + e) >> 4; cx++) for (int cz = (a.fp[1] - e) >> 4; cz <= (a.fp[3] + e) >> 4; cz++) s.add(ChunkPos.asLong(cx, cz));
        }
        return s;
    }

    /** one tick of work; true = finished (held tells which way) */
    boolean tick(ServerLevel lv, AirData d) {
        long t0 = System.nanoTime();
        for (int i = 0; i < Math.min(WINDOW, todo.size()) && held == null; i++) {
            long k = todo.getLong(i);
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            // the chunk and its 8 neighbours: a boulder or a wall can cross the edge
            if (!ChunkGate.ready(lv, cx * 16 - 16, cz * 16 - 16, cx * 16 + 31, cz * 16 + 31)) continue;
            if (System.nanoTime() - t0 > BUDGET) continue;
            chunk(lv, d, cx, cz);
            todo.removeLong(i--);
        }
        if (++ticks % 600 == 0) IndComplex.LOG.info("[air] {} check: {} of {} chunks looked at", a.id, total - todo.size(), total);
        boolean done = held != null || todo.isEmpty();
        if (done && deep != null && deep.chamberBlocks + deep.pouredBlocks > 0)
            IndComplex.LOG.info("[air] {} below the build, left alone: {} trial chamber blocks, {} cobblestone made by water and lava",
                    a.id, deep.chamberBlocks, deep.pouredBlocks);
        return done;
    }

    private void hold(String what, int x, int y, int z) { held = what + " at " + x + " " + y + " " + z; }

    /** a sale board of one of this airport's lots (looked up live: a board can go up while the check runs) */
    private boolean ownBoard(ServerLevel lv, long pos) {
        if (ownBoards.contains(pos)) return true;
        for (Claim c : PropertyData.get(lv.getServer().overworld()).exts) if (c.signPos == pos && Airports.mine(c, a)) return true;
        return false;
    }

    /**
     * Where the access road meets the road or street it was drawn to: within 24 blocks of the link's last point (and off the pad) a column that
     * holds nothing made but one layer of paving on solid ground and lamp posts is that road. It does not hold the airport, and the builder
     * leaves the column as it is.
     */
    static boolean joins(Ap a, int x, int z) {
        if (a.link == null || a.link.length < 2) return false;
        int[] e = a.link[a.link.length - 1], f = a.fp;
        double dx = Math.max(Math.max(f[0] - x, x - f[2]), 0), dz = Math.max(Math.max(f[1] - z, z - f[3]), 0);
        return Math.hypot(x - e[0], z - e[1]) <= 24 && Math.hypot(dx, dz) > Airports.MARGIN;
    }
    private static boolean paving(BlockState s) {
        return s.is(Blocks.DIRT_PATH) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.STONE_BRICK_SLAB)
                || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.SPRUCE_PLANKS) || s.is(Blocks.SPRUCE_SLAB) || s.is(Blocks.POLISHED_ANDESITE) || s.is(Blocks.GRAY_CONCRETE)
                || s.is(Blocks.BLACK_CONCRETE) || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.YELLOW_CONCRETE) || s.is(Blocks.LIGHT_GRAY_CONCRETE);
    }
    private static boolean lamp(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(Blocks.CHAIN) || s.is(Blocks.SEA_LANTERN) || id.endsWith("lantern") || id.endsWith("_lamp") || id.equals("street_light") || id.equals("light");
    }
    /** true when the column has paving or a lamp and nothing else that is made */
    public static boolean roadColumn(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, floor = Math.max(lv.getMinBuildHeight(), lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 12);
        int paved = 0; boolean any = false;
        for (int y = top; y >= floor; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir()) continue;
            if (paving(s)) {
                if (++paved > 1 || lv.getBlockState(m.set(x, y - 1, z)).isAir()) return false;   // a wall is stacked, a roof or floor hangs
                any = true;
            } else if (lamp(s)) any = true;
            else if (!Natural.natural(s)) return false;
        }
        return any;
    }

    private boolean inArea(int x, int z) {
        int[] f = a.fp;
        double dx = Math.max(Math.max(f[0] - x, x - f[2]), 0), dz = Math.max(Math.max(f[1] - z, z - f[3]), 0);
        return Math.hypot(dx, dz) <= (Airports.blendOn(a) ? RING : Airports.MARGIN) || Airports.weight(a, x, z)[0] >= 0.03;
    }

    private void chunk(ServerLevel lv, AirData d, int cx, int cz) {
        int x0 = cx << 4, z0 = cz << 4;
        List<Claim> here = new ArrayList<>();
        for (Claim c : claims) if (c.x1 >= x0 && c.x0 <= x0 + 15 && c.z1 >= z0 && c.z0 <= z0 + 15) here.add(c);
        for (VehicleBase v : lv.getEntitiesOfClass(VehicleBase.class, new AABB(x0, lv.getMinBuildHeight(), z0, x0 + 16, lv.getMaxBuildHeight(), z0 + 16), v -> v.owned))
            if (inArea(v.getBlockX(), v.getBlockZ())) { hold("a player's vehicle", v.getBlockX(), v.getBlockY(), v.getBlockZ()); return; }
        boolean ringOwn = Airports.blendOn(a) && (d.done.contains("blend:" + a.id) || !d.of(a.id).isEmpty());   // the airport's own ring fence
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        AirGen gen = new AirGen(lv);
        if (deep == null) deep = new AirGen(lv);
        gen.beside = (s, p) -> s.is(Property.FOR_SALE_SIGN.get()) && ownBoard(lv, p.asLong()) || joins(a, p.getX(), p.getZ()) && paving(s);
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            int x = x0 + i, z = z0 + j;
            if (!inArea(x, z)) continue;
            for (Claim c : here) if (c.contains(x, z)) { hold("an owned " + (c.lotKind.isEmpty() ? "claim" : c.lotKind + " lot") + " of " + c.ownerName, x, a.y, z); return; }
            // the road the access road runs into is left as it is; what lies under it is read like everywhere else
            int road = joins(a, x, z) && roadColumn(lv, x, z) ? lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 13 : Integer.MAX_VALUE;
            BiPredicate<BlockState, BlockPos> own = (s, p) -> s.is(Property.FOR_SALE_SIGN.get()) && ownBoard(lv, p.asLong()) || ringOwn && s.is(BlockTags.FENCES)
                    || p.getY() >= road && (paving(s) || lamp(s));
            // as deep as the build really digs, fills or places in this column
            int cut = Math.max(lv.getMinBuildHeight(), Math.min(Airports.lowestCut(lv, a, x, z), plan.get(BlockPos.asLong(x, 0, z))));
            BlockPos bad = foreign(lv, x, z, Integer.MAX_VALUE, cut, own, gen);
            if (bad != null) { hold(id(lv.getBlockState(bad)), bad.getX(), bad.getY(), bad.getZ()); return; }
            // below that nothing is touched; it is still read to bedrock, so a room somebody dug there is seen, logged and respected
            bad = foreign(lv, x, z, cut - 1, lv.getMinBuildHeight(), (s, p) -> own.test(s, p) || deep.untouched(p, s, a.id), gen);
            if (bad != null) {
                IndComplex.LOG.warn("[air] {} below the build: {} at {} {} {} (the build stops at y {})", a.id, id(lv.getBlockState(bad)), bad.getX(), bad.getY(), bad.getZ(), cut);
                hold(id(lv.getBlockState(bad)) + " below the build", bad.getX(), bad.getY(), bad.getZ()); return;
            }
        }
    }

    /** The first block of a column, read from the top down to floor, that neither the world generator nor the caller ({@code own}) placed;
     *  null when there is none. Plot districts and site checks: the generator's underground works pass by depth alone. */
    public static BlockPos foreign(ServerLevel lv, int x, int z, int floor, BiPredicate<BlockState, BlockPos> own) {
        return foreign(lv, x, z, Integer.MAX_VALUE, floor, own, null);
    }

    /** as above, reading from y {@code from} at most; with gen (airports and parks) the underground works pass only where {@link AirGen} knows them */
    private static BlockPos foreign(ServerLevel lv, int x, int z, int from, int floor, BiPredicate<BlockState, BlockPos> own, AirGen gen) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int cover = 0;   // natural solid blocks above the one being read
        for (int y = Math.min(from, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1); y >= floor; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir() || own.test(s, m)) continue;
            if (s.hasBlockEntity() && !s.is(Blocks.BEE_NEST) && !s.is(Blocks.SUSPICIOUS_SAND) && !s.is(Blocks.SUSPICIOUS_GRAVEL) && !BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("sculk")) {
                BlockEntity be = lv.getBlockEntity(m);
                // the world's own dungeon and mineshaft things under the ground
                boolean loot = s.is(Blocks.SPAWNER) || be instanceof RandomizableContainer r && r.getLootTable() != null;
                if (loot && (gen == null ? cover >= 3 : gen.passes(m, s))) continue;
                if (net.indcomplex.world.Fresh.generated(lv, m, s)) continue;
                return m.immutable();
            }
            if (Natural.natural(s)) { if (s.canOcclude() && !s.is(BlockTags.LOGS)) cover++; continue; }
            if (gen == null ? underground(s) && (cover >= 3 || y < noise(lv, x, z) - 12) : gen.passes(m, s)) continue;
            if (Natural.rock(s) && (gen == null ? Natural.boulder(lv, m.immutable()) : Natural.boulder(lv, m.immutable(), gen.beside))) continue;
            if (s.is(Blocks.SANDSTONE_SLAB) && desertWell(lv, m.immutable())) continue;
            if (net.indcomplex.world.Fresh.generated(lv, m, s)) continue;
            return m.immutable();
        }
        return null;
    }

    /** the generator's desert well (a feature, not a structure): its sandstone slabs stand by its water */
    private static boolean desertWell(ServerLevel lv, BlockPos p) {
        for (BlockPos n : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 0, 2)))
            if (ChunkGate.has(lv, n) && lv.getBlockState(n).is(Blocks.WATER)) return true;
        return false;
    }

    private static int noise(ServerLevel lv, int x, int z) {
        var cs = lv.getChunkSource();
        return cs.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lv, cs.randomState());
    }

    private static String id(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }

    /** what mineshafts and dungeons are made of: only under the ground */
    private static boolean underground(BlockState s) {
        return s.is(Blocks.OAK_PLANKS) || s.is(Blocks.DARK_OAK_PLANKS) || s.is(BlockTags.FENCES) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE)
                || s.is(BlockTags.LOGS) || s.is(Blocks.RAIL) || s.is(Blocks.COBWEB) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.CHAIN) || s.is(Blocks.BONE_BLOCK);
    }
}
