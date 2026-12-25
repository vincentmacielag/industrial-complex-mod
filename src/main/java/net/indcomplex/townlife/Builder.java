/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Terrain checks + the tick-spread job runner that replays a Plot's ops. */
public final class Builder {
    private Builder() {}
    public static final int OPS_PER_TICK = 450;

    // ------------------------------------------------------------------ terrain
    public static boolean passable(BlockState s) {
        Block b = s.getBlock();
        return s.isAir() || b instanceof BushBlock || b instanceof LeavesBlock || s.is(BlockTags.LOGS) || b instanceof SnowLayerBlock || b instanceof VineBlock
                || b instanceof CactusBlock || b instanceof SugarCaneBlock || b instanceof BambooStalkBlock || b instanceof BambooSaplingBlock || b == Blocks.SNOW || b instanceof MushroomBlock
                || b instanceof FlowerBlock || b instanceof TallGrassBlock || b instanceof DoublePlantBlock || b instanceof SweetBerryBushBlock || b instanceof CocoaBlock
                || b instanceof HugeMushroomBlock || s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.WART_BLOCKS) || b instanceof MangroveRootsBlock || b instanceof AzaleaBlock || b instanceof PinkPetalsBlock;
    }
    public static boolean natural(BlockState s) {
        Block b = s.getBlock();
        if (!s.getFluidState().isEmpty()) return false;
        if (b.builtInRegistryHolder().key().location().getNamespace().equals("indcomplex")) return false;
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || b == Blocks.SANDSTONE || b == Blocks.RED_SANDSTONE
                || b == Blocks.SNOW_BLOCK || b == Blocks.GRAVEL || b == Blocks.CLAY || b == Blocks.MUD || b == Blocks.PACKED_ICE || b == Blocks.COARSE_DIRT
                || b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM || b == Blocks.MOSS_BLOCK || b == Blocks.CALCITE || b == Blocks.TUFF || b == Blocks.DRIPSTONE_BLOCK
                || b == Blocks.SMOOTH_BASALT || b == Blocks.COPPER_ORE || b == Blocks.IRON_ORE || b == Blocks.COAL_ORE;
    }
    /** y of the natural ground block at (x,z), or Integer.MIN_VALUE if the column holds water or anything built. */
    public static int ground(ServerLevel lv, int x, int z) {
        int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (int guard = 0; guard < 40 && y > lv.getMinBuildHeight() + 2; guard++) {
            m.setY(y);
            BlockState s = lv.getBlockState(m);
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (passable(s)) { y--; continue; }
            if (wildMelon(lv, m, s)) { y--; continue; }
            return natural(s) || natureOre(lv, m, s) ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    public static boolean wildMelon(ServerLevel lv, BlockPos p, BlockState s) {
        return lv.getBiome(p).is(net.minecraft.tags.BiomeTags.IS_JUNGLE) && lonelyMelon(lv, p, s);
    }

    /** The same without the biome. */
    public static boolean lonelyMelon(ServerLevel lv, BlockPos p, BlockState s) {
        if (!s.is(Blocks.MELON) || !lv.getBlockState(p.below()).is(Blocks.GRASS_BLOCK)) return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-5, -2, -5), p.offset(5, 2, 5))) {
            BlockState n = lv.getBlockState(q);
            if (n.is(Blocks.FARMLAND) || n.is(Blocks.MELON_STEM) || n.is(Blocks.ATTACHED_MELON_STEM)) return false;
            boolean beside = Math.abs(q.getX() - p.getX()) <= 3 && Math.abs(q.getZ() - p.getZ()) <= 3 && q.getY() >= p.getY();
            if (beside && !(n.is(Blocks.MELON) || passable(n) || natural(n) || !n.getFluidState().isEmpty())) return false;
        }
        return true;
    }

    public static boolean natureOre(ServerLevel lv, BlockPos p, BlockState s) {
        if (!s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || !grounded(lv.getBlockState(p.below()))) return false;
        int solid = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = lv.getBlockState(p.relative(d));
            if (grounded(n)) solid++;
            else if (!(passable(n) || !n.getFluidState().isEmpty())) return false;   // something built beside it
        }
        return solid >= 2;
    }

    private static boolean grounded(BlockState s) { return natural(s) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES); }

    public static volatile String lastReason = "";
    public record Site(int baseY, int slope) {}
    /** Checks a world rectangle: all natural, no water, slope <= maxSlope. Returns null if unsuitable. */
    public static Site checkRect(ServerLevel lv, int x1, int z1, int x2, int z2, int maxSlope) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) lv.getChunk(cx, cz);
        List<Integer> hs = new ArrayList<>();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = x1; x <= x2; x += (x == x2 ? 1 : Math.min(2, x2 - x))) {
            for (int z = z1; z <= z2; z += (z == z2 ? 1 : Math.min(2, z2 - z))) {
                int g = ground(lv, x, z);
                if (g == Integer.MIN_VALUE) { lastReason = "ground not natural/water at " + x + "," + z; return null; }
                hs.add(g); lo = Math.min(lo, g); hi = Math.max(hi, g);
            }
        }
        if (hi - lo > maxSlope) { lastReason = "slope " + (hi - lo); return null; }
        hs.sort(Comparator.naturalOrder());
        return new Site(hs.get(hs.size() / 2), hi - lo);
    }

    // ------------------------------------------------------------------ jobs
    public static final class Job {
        final java.util.Set<Long> gaps = new java.util.HashSet<>();
        final ServerLevel lv; final Plot plot; final int baseY; final BoundingBox box;
        final List<Plot.Op> all = new ArrayList<>();
        int idx = 0, phase = 0; int clearIdx = 0;
        final List<int[]> columns = new ArrayList<>();
        int top;
        int bx1, bz1, bx2, bz2, gateWait = 0, sinceGate = 0;
        net.minecraft.nbt.CompoundTag spec;
        /** Taken up again after a restart: writes only over nature and over its own blocks. */
        boolean careful;
        net.indcomplex.factions.PlayerThings keep;
        java.util.Map<Long, List<Block>> plan;
        Job(ServerLevel lv, Plot p, BoundingBox box) {
            this.lv = lv; this.plot = p; this.baseY = p.oy; this.box = box;
            p.fixDoors();
            all.addAll(p.pre); all.addAll(p.ops);
            int mx = 0;
            for (Plot.Op o : p.ops) mx = Math.max(mx, o.pos().getY());
            top = Math.max(mx, baseY + 4) + 3; if (box == null) top = 0;
            if (box != null) for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) columns.add(new int[]{x, z});
            int x1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE, x2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
            if (box != null) { x1 = box.minX(); z1 = box.minZ(); x2 = box.maxX(); z2 = box.maxZ(); }
            for (Plot.Op o : all) { int x = o.pos().getX(), z = o.pos().getZ(); if (x < x1) x1 = x; if (x > x2) x2 = x; if (z < z1) z1 = z; if (z > z2) z2 = z; }
            bx1 = x1; bz1 = z1; bx2 = x2; bz2 = z2;
        }
    }
    static final ArrayDeque<Job> queue = new ArrayDeque<>();
    public static boolean busy() { return !queue.isEmpty(); }
    public static int pending() { return queue.size(); }

    public static void submitRaw(ServerLevel lv, Plot p) { queue.add(new Job(lv, p, null)); }
    public static void submit(ServerLevel lv, Plot p, BoundingBox box) { queue.add(new Job(lv, p, box)); }

    static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    // ------------------------------------------------------------------ resume034: kept over a restart
    public static void submit(ServerLevel lv, Plot p, BoundingBox box, net.minecraft.nbt.CompoundTag spec) {
        Job j = new Job(lv, p, box);
        if (lv.dimension() == net.minecraft.world.level.Level.OVERWORLD) j.spec = spec;
        queue.add(j);
    }
    static void resume(ServerLevel lv, Plot p, BoundingBox box, net.minecraft.nbt.CompoundTag spec) {
        Job j = new Job(lv, p, box);
        j.spec = spec; j.careful = true;
        j.phase = spec.getInt("phase"); j.idx = spec.getInt("idx"); j.clearIdx = spec.getInt("clear");
        queue.add(j);
    }
    static void snapshot(net.minecraft.nbt.ListTag out) {
        for (Job j : queue) {
            if (j.spec == null) continue;
            net.minecraft.nbt.CompoundTag c = j.spec.copy();
            if (j.box != null) c.putIntArray("box", Unfinished.ints(j.box));
            c.putInt("phase", j.phase); c.putInt("idx", j.idx); c.putInt("clear", j.clearIdx);
            out.add(c);
        }
    }

    /** A plain block list (roads, and what a builder added after reading the ground): positions and states only. */
    public static void writeOps(net.minecraft.nbt.CompoundTag tag, String name, List<Plot.Op> ops) {
        net.minecraft.nbt.ListTag palette = new net.minecraft.nbt.ListTag();
        java.util.Map<BlockState, Integer> ids = new java.util.HashMap<>();
        long[] pos = new long[ops.size()]; int[] st = new int[ops.size()];
        for (int i = 0; i < ops.size(); i++) {
            BlockState s = ops.get(i).st();
            Integer id = ids.get(s);
            if (id == null) { id = palette.size(); ids.put(s, id); palette.add(net.minecraft.nbt.NbtUtils.writeBlockState(s)); }
            pos[i] = ops.get(i).pos().asLong(); st[i] = id;
        }
        net.minecraft.nbt.CompoundTag c = new net.minecraft.nbt.CompoundTag();
        c.put("palette", palette); c.putLongArray("pos", pos); c.putIntArray("st", st);
        tag.put(name, c);
    }
    public static void readOps(ServerLevel lv, net.minecraft.nbt.CompoundTag tag, String name, List<Plot.Op> into) {
        net.minecraft.nbt.CompoundTag c = tag.getCompound(name);
        var blocks = lv.holderLookup(net.minecraft.core.registries.Registries.BLOCK);
        List<BlockState> palette = new ArrayList<>();
        for (var e : c.getList("palette", 10)) palette.add(net.minecraft.nbt.NbtUtils.readBlockState(blocks, (net.minecraft.nbt.CompoundTag) e));
        long[] pos = c.getLongArray("pos"); int[] st = c.getIntArray("st");
        for (int i = 0; i < pos.length; i++) into.add(new Plot.Op(BlockPos.of(pos[i]), palette.get(st[i]), null));
    }
    static Plot readPlot(ServerLevel lv, net.minecraft.nbt.CompoundTag spec) {
        Plot p = new Plot(lv, 0, spec.getInt("by"), 0, 0, 1);
        readOps(lv, spec, "ops", p.ops);
        return p;
    }

    private static BlockState skinned(Job j, Plot.Op o) {
        return net.indcomplex.world.Skin.of(o.st(), "town", "", o.pos().getY() - j.baseY);
    }
    private static Block plain(BlockState s) { return net.indcomplex.routines.Switcher.plain(s.getBlock()); }

    /** The first tick of a building taken up again, its chunks loaded. False: it was never started and its lot is gone. */
    private static boolean prepare(Job j) {
        BoundingBox area = new BoundingBox(j.bx1, -64, j.bz1, j.bx2, 320, j.bz2);
        for (int cx = j.bx1 >> 4; cx <= j.bx2 >> 4; cx++) for (int cz = j.bz1 >> 4; cz <= j.bz2 >> 4; cz++) j.lv.getChunk(cx, cz);   // the look below skips a chunk that is not there
        j.keep = net.indcomplex.factions.PlayerThings.find(j.lv, area);
        if (j.box != null && j.phase == 0 && j.clearIdx == 0
                && (j.keep.land() || checkRect(j.lv, j.box.minX(), j.box.minZ(), j.box.maxX(), j.box.maxZ(), 20) == null)) return false;
        j.plan = new java.util.HashMap<>();
        for (Plot.Op o : j.all) {
            List<Block> l = j.plan.computeIfAbsent(o.pos().asLong(), k -> new ArrayList<>(2));
            l.add(net.indcomplex.routines.Switcher.plain(skinned(j, o).getBlock()));
        }
        return true;
    }
    public static boolean besideLamp(ServerLevel lv, BlockPos p) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (lampFoot(lv, p.relative(d))) return true;
        return false;
    }

    public static boolean lampFoot(net.minecraft.world.level.BlockGetter lv, BlockPos p) {
        return lv.getBlockState(p).getBlock() instanceof FenceBlock && !(lv.getBlockState(p.below()).getBlock() instanceof FenceBlock)
                && lv.getBlockState(p.above()).getBlock() instanceof FenceBlock && lv.getBlockState(p.above(2)).getBlock() instanceof FenceBlock
                && lv.getBlockState(p.above(3)).is(Blocks.LANTERN);
    }

    /** May the job write here? A new job always; one taken up again only over nature or its own blocks, never player things. */
    private static boolean free(Job j, BlockPos p, BlockState cur) {
        if (!j.careful) return true;
        if (j.keep.keeps(p)) return false;
        if (net.indcomplex.factions.PlayerThings.natural(cur)) return true;
        List<Block> l = j.plan.get(p.asLong());
        return l != null && l.contains(plain(cur));
    }

    public static void tick() {
        Job j = queue.peek();
        if (j == null) return;
        // a building not begun yet stays off a player's land claim, also one made after the site was picked; one taken up again after a restart goes on
        if (!j.careful && j.phase == 0 && j.idx == 0 && j.clearIdx == 0 && j.box != null && j.lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && net.indcomplex.core.Hooks.claimed.test(j.box)) {
            queue.poll();
            net.indcomplex.IndComplex.LOG.info("townlife: building at {} {} to {} {} not built, a player's land claim is there", j.box.minX(), j.box.minZ(), j.box.maxX(), j.box.maxZ());
            return;
        }
        if (j.bx1 <= j.bx2 && j.sinceGate-- <= 0) {
            j.sinceGate = 100;
            if (!net.indcomplex.core.ChunkGate.ready(j.lv, j.bx1, j.bz1, j.bx2, j.bz2) && j.gateWait < 2400) { j.gateWait++; j.sinceGate = 0; return; }
        }
        if (j.careful && j.keep == null && !prepare(j)) {
            net.indcomplex.IndComplex.LOG.info("resume: not built, the lot at {} {} is no longer free", j.bx1, j.bz1);
            queue.poll();
            return;
        }
        int budget = OPS_PER_TICK;
        ServerLevel lv = j.lv;
        if (j.phase == 0) {                       // clear + foundation
            while (budget > 0 && j.clearIdx < j.columns.size()) {
                int[] c = j.columns.get(j.clearIdx++);
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(c[0], 0, c[1]);
                for (int y = j.baseY + 1; y <= j.top; y++) { m.setY(y); BlockState s = lv.getBlockState(m); if (!s.isAir() && free(j, m, s)) { lv.setBlock(m, Blocks.AIR.defaultBlockState(), 2); budget--; } }
                // foundation down to solid ground
                for (int y = j.baseY; y > lv.getMinBuildHeight() + 2 && y > j.baseY - 12; y--) {
                    m.setY(y); BlockState s = lv.getBlockState(m);
                    if (j.careful && j.keep.keeps(m)) break;
                    if (y == j.baseY) { if (s.isAir() || !s.getFluidState().isEmpty() || passable(s)) lv.setBlock(m, DIRT, 2); else continue; budget--; }
                    else if (s.isAir() || !s.getFluidState().isEmpty() || passable(s)) { lv.setBlock(m, DIRT, 2); budget--; } else break;
                }
                budget -= 2;
            }
            if (j.clearIdx >= j.columns.size()) j.phase = 1;
            return;
        }
        if (j.phase == 1) {
            while (budget-- > 0 && j.idx < j.all.size()) {
                Plot.Op o = j.all.get(j.idx++);
                if (j.careful && !free(j, o.pos(), lv.getBlockState(o.pos()))) continue;
                BlockState put = skinned(j, o);
                if (put.getBlock() instanceof FenceBlock && besideLamp(lv, o.pos())) { j.gaps.add(o.pos().above().asLong()); continue; }
                if (put.is(Blocks.LANTERN) && j.gaps.contains(o.pos().asLong())) continue;
                lv.setBlock(o.pos(), put, 2);
            }
            if (j.idx >= j.all.size()) { j.phase = 2; j.idx = 0; }
            return;
        }
        if (j.phase == 2) {                       // neighbour fixups (fences, panes, walls, stairs, bars)
            while (budget-- > 0 && j.idx < j.all.size()) {
                Plot.Op o = j.all.get(j.idx++);
                if (j.careful && j.keep.keeps(o.pos())) continue;   // not even a fence's or stair's shape on somebody's land
                BlockState cur = lv.getBlockState(o.pos());
                Block b = cur.getBlock();
                if (b instanceof FenceBlock || b instanceof IronBarsBlock || b instanceof WallBlock || b instanceof StairBlock || b instanceof CrossCollisionBlock) {
                    BlockState n = Block.updateFromNeighbourShapes(cur, lv, o.pos());
                    if (n != cur) lv.setBlock(o.pos(), n, 2);
                }
                if (o.post() != null && (!j.careful || plain(lv.getBlockState(o.pos())) == net.indcomplex.routines.Switcher.plain(skinned(j, o).getBlock()) && !j.keep.keeps(o.pos()))) { try { o.post().accept(lv); } catch (Exception ignored) { } }
            }
            if (j.idx >= j.all.size()) j.phase = 3;
            return;
        }
        queue.poll();
        // the lamp pass writes on its own: in a building taken up again it too leaves player things and owned land alone
        net.indcomplex.factions.PlayerThings keep = j.keep;
        if (j.box != null) try { net.indcomplex.world.AutoLight.run(lv, lv::getBlockState, (p, s) -> { if (keep == null || !keep.keeps(p)) lv.setBlock(p, s, 2); },
                Integer.MIN_VALUE, j.box.minX(), j.box.minZ(), j.box.maxX(), j.box.maxZ(), j.baseY - 1, false); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("townlife lighting failed", e); }
        try { for (Runnable r : j.plot.done) r.run(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("townlife done hook failed", e); }
        for (Plot.NpcSpec n : j.plot.npcs) { try { Residents.spawnFromPlot(lv, n); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("townlife npc spawn failed", e); } }
        lv.getServer().overworld().getDataStorage();
    }
}
