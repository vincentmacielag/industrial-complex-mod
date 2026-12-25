/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.oil.Oil;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.land.PlotLand;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.indcomplex.property.Claim;
import net.indcomplex.world.Natural;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

public final class OilClear {
    private OilClear() {}

    private static final long BUDGET_NANOS = 3_000_000L;
    /** blocks around anything built in which plants stay */
    private static final int KEEP = 5;
    /** this many ground blocks in a row end the walk down a column */
    private static final int GROUND = 6;
    /** how far past the box a tree that stands on it is followed */
    private static final int OUT = 6;
    /** how high above its floor the refinery builders clear: trunks higher up were cut off under */
    private static final int CUT = 48;
    private static final int MOST_LOGS = 4000, FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static void tick(ServerTickEvent.Post e) {
        boolean oil = Lanes.on("oil"), land = Lanes.on("landall");
        if (!oil && !land) return;
        MinecraftServer server = e.getServer();
        Passes passes = Passes.get(server);
        ServerLevel ow = server.overworld();
        if (server.getTickCount() % 20 == 7 && oil) sales(server, ow, passes);
        if (server.getTickCount() % 100 == 47 && land) landSales(server, passes);
        long deadline = System.nanoTime() + BUDGET_NANOS;
        for (Map.Entry<String, Pass> x : passes.plots.entrySet()) {
            Pass p = x.getValue();
            if (x.getKey().startsWith(LAND)) {
                if (!land || p.done || server.getTickCount() < p.retry) continue;
                Claim c = owned.get(x.getKey());
                if (c == null) continue;
                if (work(ow, new OilPlots.Rect(c.x0, c.z0, c.x1, c.z1), null, ow.getMinBuildHeight(), p, deadline)) passes.setDirty();
                else p.retry = server.getTickCount() + 20;
                if (System.nanoTime() >= deadline) break;
                continue;
            }
            if (!oil) continue;
            OilPlots.Plot plot = OilPlots.plot(x.getKey());
            RefinerySite site = OilSites.get(server).sites.get(x.getKey());
            if (plot == null || site == null) continue;
            Integer floor = p.padDone || !site.facility || server.getTickCount() < p.padRetry ? null : Facility.floor(server, plot.id());
            if (floor != null) {
                if (sweep(ow, plot.pad(), floor, own(ow, plot.box()), p, deadline)) passes.setDirty();
                else p.padRetry = server.getTickCount() + 20;
            }
            if (p.done || server.getTickCount() < p.retry) continue;
            boolean padUsed = Facility.ordered(server, plot.id()) || Facility.started(server, plot.id());
            // nothing loaded to work on: look again in a second
            if (work(ow, plot.box(), padUsed ? plot.pad() : null, ow.getMinBuildHeight(), p, deadline)) passes.setDirty();
            else p.retry = server.getTickCount() + 20;
            if (System.nanoTime() >= deadline) break;
        }
    }

    private static final String LAND = "claim:";
    /** the owned plots of empty land, as last listed (every 5 s) */
    private static final Map<String, Claim> owned = new HashMap<>();

    /** The same crew on every other plot sold as empty land (land/PlotLand). Plots held before this version are left alone when somebody uses them. */
    private static void landSales(MinecraftServer server, Passes passes) {
        owned.clear();
        for (Claim c : PlotLand.owned(server)) {
            String key = LAND + c.id;
            owned.put(key, c);
            Pass p = passes.plots.get(key);
            if (p == null) {
                passes.plots.put(key, p = new Pass(c.id));
                p.old = !passes.seeded;
                passes.setDirty();
            }
            if (p.done ? p.saidDone : p.told) continue;
            boolean heard = false;
            for (ServerPlayer pl : server.getPlayerList().getPlayers()) {
                if (!c.isMember(pl.getUUID())) continue;
                if (!p.old) pl.sendSystemMessage(Component.literal(p.done ? "[Land] Your land is cleared."
                        : "[Land] A crew is clearing your land. Stay near and it goes on."));
                heard = true;
            }
            if (!heard) continue;
            if (p.done) p.saidDone = true;
            p.told = true;
            passes.setDirty();
        }
        if (!passes.seeded) { passes.seeded = true; passes.setDirty(); }
    }

    /** A pass for every sold plot that has none for its present sale, and the two messages to the owner's side. */
    private static void sales(MinecraftServer server, ServerLevel ow, Passes passes) {
        for (RefinerySite s : OilSites.get(server).sites.values()) {
            OilPlots.Plot plot = OilPlots.plot(s.plot);
            Claim c = plot == null ? null : OilLand.claim(ow, plot);
            if (c == null) continue;
            Pass p = passes.plots.get(s.plot);
            if (p == null || p.claim != c.id) {
                passes.plots.put(s.plot, p = new Pass(c.id));
                passes.setDirty();
            }
            if (p.done ? p.saidDone : p.told) continue;
            boolean heard = false;
            for (ServerPlayer pl : server.getPlayerList().getPlayers()) {
                if (!OilStaff.member(pl, s)) continue;
                pl.sendSystemMessage(Component.literal(p.done ? "[Oil plot] Your land is cleared."
                        : "[Oil plot] A crew is clearing your land. Stay near and it goes on."));
                heard = true;
            }
            if (!heard) continue;
            if (p.done) p.saidDone = true;
            p.told = true;
            passes.setDirty();
        }
    }

    /** Works on the box until the deadline. skip = columns left alone. False when no loaded chunk had anything to do. */
    private static boolean work(ServerLevel lv, OilPlots.Rect box, OilPlots.Rect skip, int minY, Pass p, long deadline) {
        int cx0 = box.x0() >> 4, cz0 = box.z0() >> 4, nx = (box.x1() >> 4) - cx0 + 1, nz = (box.z1() >> 4) - cz0 + 1;
        Job job = new Job(lv, box, skip, minY);
        job.building = own(lv, box);
        boolean did = false;
        for (int i = 0; i < nx * nz; i++) {
            if (p.rest.get(i) || p.later.get(i)) continue;
            int cx = cx0 + i % nx, cz = cz0 + i / nx;
            BlockPos mid = new BlockPos((cx << 4) + 8, 0, (cz << 4) + 8);
            if (!ChunkGate.around(lv, mid)) continue;
            if (p.old && PlayerThings.find(lv, new BoundingBox(Math.max(cx << 4, box.x0()), lv.getMinBuildHeight(), Math.max(cz << 4, box.z0()),
                    Math.min((cx << 4) + 15, box.x1()), lv.getMaxBuildHeight(), Math.min((cz << 4) + 15, box.z1()))).things()) {
                p.done = p.saidDone = true;   // somebody uses this land: it stays as it is
                return true;
            }
            boolean logs = !p.logs.get(i);
            if (!logs && !around(p.logs, i, nx, nz)) continue;
            int step = i * 2 + (logs ? 0 : 1);
            if (p.step != step) { p.step = step; p.column = 0; p.waited = false; }
            did = true;
            // the second round also does the strip just outside the box's edge
            int out = logs ? 0 : OUT, x0 = cx << 4, z0 = cz << 4, x1 = x0 + 15, z1 = z0 + 15;
            if (x0 <= box.x0()) x0 -= out;
            if (z0 <= box.z0()) z0 -= out;
            if (x1 >= box.x1()) x1 += out;
            if (z1 >= box.z1()) z1 += out;
            int wide = x1 - x0 + 1;
            while (p.column < wide * (z1 - z0 + 1)) {
                if (System.nanoTime() >= deadline) return true;
                int x = x0 + p.column % wide, z = z0 + p.column / wide;
                p.column++;
                if (job.ours(x, z)) {
                    if (logs) p.waited |= !job.logs(x, z);
                    else job.rest(x, z);
                } else if (!logs && !box.has(x, z) && near(box, x, z) && !job.theirs(x, z)) job.fringe(x, z);
            }
            p.step = -1;
            if (!logs) p.rest.set(i);
            else if (!p.waited) p.logs.set(i);
            else p.later.set(i);                    // a tree reaches into unloaded land: the others first, then this chunk again
        }
        if (p.rest.cardinality() == nx * nz) { p.done = true; return true; }
        if (!did) p.later.clear();
        return did;
    }

    private static boolean near(OilPlots.Rect r, int x, int z) {
        return x >= r.x0() - OUT && x <= r.x1() + OUT && z >= r.z0() - OUT && z <= r.z1() + OUT;
    }

    /** The site's own blocks: the refinery, its units and drums, and the pumpjacks on the plot. Plants near them are not kept. */
    static BiPredicate<BlockPos, BlockState> own(ServerLevel lv, OilPlots.Rect box) {
        return (q, s) -> {
            if (Facility.part(lv, q, s) || s.is(OilPlant.PART.get()) || s.is(OilPlant.CORE.get()) || s.is(OilPlant.DRUM.get())) return true;
            if (s.is(Oil.PUMPJACK.get())) return box.has(q.getX(), q.getZ());
            if (!(lv.getBlockEntity(q) instanceof MachinePartBlockEntity m)) return false;
            BlockPos c = m.controller();
            return c != null && box.has(c.getX(), c.getZ()) && ChunkGate.has(lv, c) && lv.getBlockState(c).is(Oil.PUMPJACK.get());
        };
    }

    /**
     * Wild plants that float above the floor of a finished pad. ours = the building's own blocks: never removed, and no reason to keep
     * a plant near them. False when no loaded chunk had anything to do.
     */
    private static boolean sweep(ServerLevel lv, OilPlots.Rect pad, int floor, BiPredicate<BlockPos, BlockState> ours, Pass p, long deadline) {
        // also the tree tops the builders left high up, above the height they clear
        int cx0 = pad.x0() >> 4, cz0 = pad.z0() >> 4, nx = (pad.x1() >> 4) - cx0 + 1, nz = (pad.z1() >> 4) - cz0 + 1;
        Job job = new Job(lv, pad, null, floor + 1);
        job.building = ours;
        boolean did = false;
        for (int i = 0; i < nx * nz && System.nanoTime() < deadline; i++) {
            if (p.pad.get(i)) continue;
            int cx = cx0 + i % nx, cz = cz0 + i / nx;
            if (!ChunkGate.around(lv, new BlockPos((cx << 4) + 8, 0, (cz << 4) + 8))) continue;
            did = true;
            for (int c = 0; c < 256; c++) {
                int x = (cx << 4) + (c & 15), z = (cz << 4) + (c >> 4);
                if (pad.has(x, z)) job.floating(x, z);
            }
            p.pad.set(i);
        }
        if (p.pad.cardinality() == nx * nz) { p.padDone = true; return true; }
        return did;
    }

    private static boolean around(BitSet done, int i, int nx, int nz) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                int x = i % nx + dx, z = i / nx + dz;
                if (x >= 0 && x < nx && z >= 0 && z < nz && !done.get(z * nx + x)) return false;
            }
        return true;
    }

    /** The clearing crew of this sale is through. */
    static boolean done(MinecraftServer server, String plot, int claim) {
        Pass p = Passes.get(server).plots.get(plot);
        return p != null && p.claim == claim && p.done;
    }

    /** Loose leaves and hanging vines of one column beyond the plot. */
    static void fringe(ServerLevel lv, OilPlots.Rect box, int x, int z) {
        Job job = new Job(lv, box, null, lv.getMinBuildHeight());
        job.building = own(lv, box);
        job.fringe(x, z);
    }

    // ------------------------------------------------------------------ what is what

    static boolean log(BlockState s) { return s.is(BlockTags.OVERWORLD_NATURAL_LOGS); }

    private static boolean wildLeaves(BlockState s) {
        return s.is(BlockTags.LEAVES) && !(s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT));
    }

    /** Undergrowth that goes, besides the logs. */
    static boolean plant(BlockState s) {
        return wildLeaves(s) || s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.BAMBOO_SAPLING) || s.is(Blocks.COCOA) || s.is(Blocks.MELON)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.AZALEA) || s.is(Blocks.FLOWERING_AZALEA)
                || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
                || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MANGROVE_PROPAGULE);
    }

    /** A block a player could have placed (or anything that holds something): plants near it stay. */
    static boolean built(BlockState s) {
        if (s.isAir()) return false;
        if (s.hasBlockEntity() || s.is(BlockTags.LEAVES) && !wildLeaves(s)) return true;
        if (PlayerThings.natural(s) || plant(s)) return false;
        return s.is(BlockTags.LOGS) || !Natural.natural(s);      // Natural also knows the mod's own ground and ore
    }

    private static boolean ground(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Tags.Blocks.GRAVELS)
                || s.is(Tags.Blocks.ORES) || s.is(BlockTags.TERRACOTTA);
    }

    // ------------------------------------------------------------------ one tick's work

    private static final class Job {
        private final ServerLevel lv;
        private final OilPlots.Rect box, skip;
        private final int minY;
        /** chunk sections that hold a built block; only good for this tick */
        private final Map<Long, Boolean> sections = new HashMap<>();
        private final Set<Long> judged = new HashSet<>();
        /** set for a finished pad: blocks that do not count as somebody's */
        private BiPredicate<BlockPos, BlockState> building = (q, s) -> false;

        Job(ServerLevel lv, OilPlots.Rect box, OilPlots.Rect skip, int minY) { this.lv = lv; this.box = box; this.skip = skip; this.minY = minY; }

        boolean ours(int x, int z) { return box.has(x, z) && (skip == null || !skip.has(x, z)) && !PlotLand.never(x, z); }

        private List<Claim> around;

        /** Outside the box: somebody's claim (or one of the three never touched). Nothing is taken off there. */
        boolean theirs(int x, int z) {
            if (PlotLand.never(x, z)) return true;
            if (around == null) {
                var d = net.indcomplex.property.PropertyData.get(lv.getServer().overworld());
                around = new ArrayList<>();
                for (var list : List.of(d.lots.values(), d.deeds, d.exts))
                    for (Claim c : list) if (c.owner != null && c.x1 >= box.x0() - OUT && c.x0 <= box.x1() + OUT && c.z1 >= box.z0() - OUT && c.z0 <= box.z1() + OUT) around.add(c);
            }
            for (Claim c : around) if (c.contains(x, z)) return true;
            return false;
        }

        /** The trees that have a log in this column. False when one of them could not be seen whole. */
        boolean logs(int x, int z) {
            boolean all = true;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, earth = 0; y >= minY && earth < GROUND; y--) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                earth = ground(s) ? earth + 1 : 0;
                if (log(s) && !judged.contains(at.asLong())) all &= tree(at.immutable());
            }
            return all;
        }

        private boolean tree(BlockPos start) {
            List<BlockPos> wood = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            wood.add(start);
            seen.add(start.asLong());
            boolean leaves = false;
            for (int i = 0; i < wood.size(); i++) {
                BlockPos at = wood.get(i);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            BlockPos q = at.offset(dx, dy, dz);
                            if (seen.contains(q.asLong()) || q.getY() < minY) continue;
                            if (!ChunkGate.around(lv, q)) return false;
                            BlockState s = lv.getBlockState(q);
                            if (wildLeaves(s)) leaves = true;
                            if (!log(s)) continue;
                            seen.add(q.asLong());
                            wood.add(q);
                        }
                if (wood.size() > MOST_LOGS) break;          // a whole forest grown together: what is left is looked at again
            }
            for (BlockPos at : wood) judged.add(at.asLong());
            if (!leaves) return true;                        // no leaves: somebody's stack of logs
            int low = Integer.MAX_VALUE;
            for (BlockPos at : wood) low = Math.min(low, at.getY());
            boolean standing = false;                        // its foot is on our land: it goes whole, past the edge too
            for (BlockPos at : wood) standing |= at.getY() == low && ours(at.getX(), at.getZ());
            for (BlockPos at : wood) {
                if (!ours(at.getX(), at.getZ()) && !(standing && !box.has(at.getX(), at.getZ()) && OilClear.near(box, at.getX(), at.getZ())
                        && !theirs(at.getX(), at.getZ()))) continue;
                if (near(at)) continue;                      // within KEEP of something built
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos q = at.relative(d);
                    if (ours(q.getX(), q.getZ()) && lv.getBlockState(q).is(Blocks.COCOA) && !near(q)) remove(q, lv.getBlockState(q));
                }
                remove(at, lv.getBlockState(at));
            }
            return true;
        }

        /** Just outside the box: leaves no trunk holds any more, and vines left hanging on nothing. */
        void fringe(int x, int z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, earth = 0; y >= minY && earth < GROUND; y--) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                earth = ground(s) ? earth + 1 : 0;
                if ((wildLeaves(s) && orphan(at.immutable()) || s.is(Blocks.VINE) && loose(at, s)) && !near(at)) remove(at.immutable(), s);
            }
        }

        /** No log within six steps through leaves: the game itself would let such a leaf decay. */
        private boolean orphan(BlockPos leaf) {
            List<BlockPos> todo = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            todo.add(leaf);
            seen.add(leaf.asLong());
            for (int step = 0, i = 0; step < 6; step++)
                for (int end = todo.size(); i < end; i++)
                    for (Direction d : Direction.values()) {
                        BlockPos q = todo.get(i).relative(d);
                        if (!seen.add(q.asLong())) continue;
                        if (!ChunkGate.has(lv, q)) return false;
                        BlockState s = lv.getBlockState(q);
                        if (s.is(BlockTags.LOGS)) return false;
                        if (s.is(BlockTags.LEAVES)) todo.add(q);
                    }
            return true;
        }

        /** From the floor up, so that what stood on a removed plant floats too. */
        void floating(int x, int z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = minY, top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y < top; y++) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                if ((plant(s) && loose(at, s) || y >= minY + CUT && log(s)) && !building.test(at, s) && !near(at)) remove(at.immutable(), s);
            }
        }

        /** Nothing holds it that somebody could have planted it on. */
        private boolean loose(BlockPos at, BlockState s) {
            if (wildLeaves(s)) return true;
            if (s.is(Blocks.COCOA)) return !log(lv.getBlockState(at.relative(s.getValue(CocoaBlock.FACING))));
            if (s.is(Blocks.VINE)) {
                for (Direction d : Direction.values()) {
                    if (d == Direction.DOWN) continue;
                    BlockState n = lv.getBlockState(at.relative(d));
                    if (!n.isAir() && !plant(n)) return false;
                }
                return true;
            }
            return lv.getBlockState(at.below()).isAir();
        }

        /** Leaves and plants of this column, from the top down. */
        void rest(int x, int z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, earth = 0; y >= minY && earth < GROUND; y--) {
                BlockState s = lv.getBlockState(at.set(x, y, z));
                earth = ground(s) ? earth + 1 : 0;
                if (plant(s) && !near(at)) remove(at.immutable(), s);
            }
        }

        private void remove(BlockPos at, BlockState was) {
            lv.setBlock(at, was.getFluidState().createLegacyBlock(), FLAGS);
            BlockPos up = at.above();          // snow or moss that lay on it
            BlockState top = lv.getBlockState(up);
            if (top.is(Blocks.SNOW) || top.is(Blocks.MOSS_CARPET)) lv.setBlock(up, Blocks.AIR.defaultBlockState(), FLAGS);
        }

        private boolean near(BlockPos p) {
            boolean any = false;
            for (int sx = (p.getX() - KEEP) >> 4; sx <= (p.getX() + KEEP) >> 4; sx++)
                for (int sz = (p.getZ() - KEEP) >> 4; sz <= (p.getZ() + KEEP) >> 4; sz++)
                    for (int sy = (p.getY() - KEEP) >> 4; sy <= (p.getY() + KEEP) >> 4; sy++) any |= section(sx, sy, sz);
            if (!any) return false;
            for (BlockPos q : BlockPos.betweenClosed(p.getX() - KEEP, p.getY() - KEEP, p.getZ() - KEEP, p.getX() + KEEP, p.getY() + KEEP, p.getZ() + KEEP))
            {
                BlockState s = lv.getBlockState(q);
                if (built(s) && !building.test(q, s)) return true;
            }
            return false;
        }

        private boolean section(int sx, int sy, int sz) {
            return sections.computeIfAbsent(SectionPos.asLong(sx, sy, sz), k -> {
                var chunk = lv.getChunkSource().getChunkNow(sx, sz);
                int i = lv.getSectionIndexFromSectionY(sy);
                return chunk != null && i >= 0 && i < chunk.getSections().length && chunk.getSections()[i].maybeHas(OilClear::built);
            });
        }
    }

    // ------------------------------------------------------------------ saved passes

    static final class Pass {
        final int claim;
        final BitSet logs = new BitSet(), rest = new BitSet(), pad = new BitSet();
        boolean told, done, saidDone, padDone, old;
        /** not saved: where the last tick stopped, and when to look again */
        private int step = -1, column;
        private boolean waited;
        private final BitSet later = new BitSet();
        private int retry, padRetry;

        Pass(int claim) { this.claim = claim; }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putInt("claim", claim);
            c.putLongArray("logs", logs.toLongArray());
            c.putLongArray("rest", rest.toLongArray());
            c.putBoolean("told", told);
            c.putBoolean("done", done);
            c.putBoolean("saidDone", saidDone);
            c.putLongArray("pad", pad.toLongArray());
            c.putBoolean("padDone", padDone);
            c.putBoolean("old", old);
            return c;
        }

        static Pass load(CompoundTag c) {
            Pass p = new Pass(c.getInt("claim"));
            p.logs.or(BitSet.valueOf(c.getLongArray("logs")));
            p.rest.or(BitSet.valueOf(c.getLongArray("rest")));
            p.told = c.getBoolean("told");
            p.done = c.getBoolean("done");
            p.saidDone = c.getBoolean("saidDone");
            p.pad.or(BitSet.valueOf(c.getLongArray("pad")));
            p.padDone = c.getBoolean("padDone");
            p.old = c.getBoolean("old");
            return p;
        }
    }

    /** overworld saved data "indc_oil_clearing": plot -> how far its crew is */
    private static final class Passes extends SavedData {
        final Map<String, Pass> plots = new LinkedHashMap<>();
        boolean seeded;

        static Passes get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Passes::new, Passes::load, null), "indc_oil_clearing");
        }

        static Passes load(CompoundTag t, HolderLookup.Provider reg) {
            Passes d = new Passes();
            for (String plot : t.getAllKeys()) if (!plot.equals("#seeded")) d.plots.put(plot, Pass.load(t.getCompound(plot)));
            d.seeded = t.getBoolean("#seeded");
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            plots.forEach((plot, p) -> t.put(plot, p.save()));
            t.putBoolean("#seeded", seeded);
            return t;
        }
    }

    /** /indc check landall: one whole pass over a box whose chunks are loaded. */
    public static String trial(ServerLevel lv, int x0, int z0, int x1, int z1) {
        Pass p = new Pass(0);
        for (int n = 0; n < 200 && !p.done; n++) work(lv, new OilPlots.Rect(x0, z0, x1, z1), null, lv.getMinBuildHeight(), p, System.nanoTime() + 1_000_000_000L);
        return p.done ? "done" : "not finished";
    }

    // ------------------------------------------------------------------ /indc check oil

    /** A few trees high above spawn, cleared by the same code, then taken away again. */
    static void check(Checks.Report r) {
        Pass saved = new Pass(7);
        saved.logs.set(3);
        saved.rest.set(200);
        saved.told = true;
        Pass back = Pass.load(saved.save());
        r.check("clearing: progress is saved", back.claim == 7 && back.logs.equals(saved.logs) && back.rest.equals(saved.rest) && back.told && !back.done);
        ServerLevel lv = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld();
        BlockPos spawn = lv.getSharedSpawnPos();
        int x = (spawn.getX() >> 4) << 4, z = (spawn.getZ() >> 4) << 4, y = 240;
        boolean free = ChunkGate.around(lv, new BlockPos(x + 8, y, z + 8));
        for (BlockPos q : BlockPos.betweenClosed(x - 6, y - 6, z - 6, x + 38, y + 12, z + 22)) free = free && lv.getBlockState(q).isAir();
        r.check("clearing: room for the trial above spawn", free);
        if (!free) return;
        List<BlockPos> placed = new ArrayList<>();
        java.util.function.BiConsumer<BlockPos, BlockState> put = (at, st) -> { lv.setBlock(at, st, FLAGS); placed.add(at); };
        BlockState log = Blocks.JUNGLE_LOG.defaultBlockState(), leaf = Blocks.JUNGLE_LEAVES.defaultBlockState();
        BlockPos tree = new BlockPos(x + 2, y, z + 2), stack = new BlockPos(x + 13, y, z + 2), hut = new BlockPos(x + 2, y, z + 13),
                by = hut.east(3), out = new BlockPos(x + 16, y, z + 2);
        for (BlockPos base : List.of(tree, by)) {
            for (int h = 0; h < 4; h++) put.accept(base.above(h), log);
            put.accept(base.above(4), leaf);
        }
        for (int h = 0; h < 3; h++) put.accept(stack.above(h), log);
        put.accept(hut, Blocks.CHEST.defaultBlockState());
        put.accept(tree.east(2), leaf.setValue(LeavesBlock.PERSISTENT, true));
        put.accept(tree.south(), Blocks.SHORT_GRASS.defaultBlockState());
        put.accept(out, leaf);
        put.accept(out.east(), log);          // a trunk outside the box that holds that leaf
        BlockPos pod = new BlockPos(x + 9, y + 3, z + 9), kept = hut.east(2).above(1), shoot = new BlockPos(x + 12, y, z + 9);
        put.accept(shoot.below(), Blocks.DIRT.defaultBlockState());
        put.accept(shoot, Blocks.BAMBOO.defaultBlockState());
        put.accept(pod, Blocks.COCOA.defaultBlockState());
        put.accept(kept, Blocks.COCOA.defaultBlockState());
        try {
            Pass q = new Pass(0);
            for (int n = 0; n < 5 && !q.padDone; n++) sweep(lv, new OilPlots.Rect(x, z, x + 15, z + 15), y - 1, (a, b) -> false, q, System.nanoTime() + 1_000_000_000L);
            r.check("pad sweep: floating cocoa goes", q.padDone && lv.getBlockState(pod).isAir());
            r.check("pad sweep: planted bamboo and cocoa by a chest stay", lv.getBlockState(shoot).is(Blocks.BAMBOO) && lv.getBlockState(kept).is(Blocks.COCOA));
            BlockPos crown = new BlockPos(x + 14, y, z + 9), stray = new BlockPos(x + 18, y, z + 13);
            for (int h = 0; h < 4; h++) put.accept(crown.above(h), log);
            for (int e = 0; e < 4; e++) put.accept(crown.above(4).east(e), leaf);
            put.accept(stray, leaf);
            Pass p = new Pass(0);
            for (int n = 0; n < 20 && !p.done; n++) work(lv, new OilPlots.Rect(x, z, x + 15, z + 15), null, y - 1, p, System.nanoTime() + 1_000_000_000L);
            r.check("clearing: the pass ends", p.done);
            r.check("clearing: the persistent leaf keeps the tree within 5 blocks of it", lv.getBlockState(tree).is(Blocks.JUNGLE_LOG));
            lv.setBlock(tree.east(2), Blocks.AIR.defaultBlockState(), FLAGS);
            p = new Pass(0);
            for (int n = 0; n < 20 && !p.done; n++) work(lv, new OilPlots.Rect(x, z, x + 15, z + 15), null, y - 1, p, System.nanoTime() + 1_000_000_000L);
            r.check("clearing: a tree goes, logs and leaves", lv.getBlockState(tree).isAir() && lv.getBlockState(tree.above(4)).isAir());
            r.check("clearing: a stack of logs without leaves stays", lv.getBlockState(stack).is(Blocks.JUNGLE_LOG));
            r.check("clearing: a tree near a chest stays", lv.getBlockState(by).is(Blocks.JUNGLE_LOG) && lv.getBlockState(by.above(4)).is(Blocks.JUNGLE_LEAVES));
            r.check("clearing: a crown past the edge goes with its tree, loose leaves there too",
                    lv.getBlockState(crown.above(4).east(3)).isAir() && lv.getBlockState(stray).isAir());
            r.check("clearing: short grass stays, and a tree outside keeps its leaves", lv.getBlockState(tree.south()).is(Blocks.SHORT_GRASS)
                    && lv.getBlockState(out).is(Blocks.JUNGLE_LEAVES));
        } finally {
            for (BlockPos at : placed) lv.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
        }
    }
}
