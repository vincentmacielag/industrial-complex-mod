/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BuildSlices {
    private BuildSlices() {}
    public static final long BUDGET_NS = 15_000_000L;

    public static final class Buf {
        final Long2ObjectOpenHashMap<BlockState> map = new Long2ObjectOpenHashMap<>();
        final LongArrayList fixups = new LongArrayList();
        final List<Runnable> later = new ArrayList<>();   // block entity work (sign text), runs once the blocks stand
        public void put(BlockPos p, BlockState s) { map.put(p.asLong(), s); }
        public BlockState get(BlockPos p) { return map.get(p.asLong()); }
    }

    private record Job(ServerLevel lv, Buf buf, BoundingBox box, Runnable done) {}
    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
    private static boolean hooked;
    // active job state
    private static Job cur; private static PlayerThings keep; private static long[] keys; private static CompletableFuture<long[]> sorting; private static int i, phase; private static long[] fix; private static int fi, li;
    public static long worstSliceNs, totalBlocks;
    private static long jobStart, jobTicks, jobWorst;


    // ------------------------------------------------------------------ recording on a worker thread, advanced in time slices
    /** One site being recorded. The builder code runs on its own thread but only while the server tick grants it a slice (a green thread):
     *  everything it reads must be thread-safe (see state()/height()), everything it writes goes into the Buf. */
    private static final class Rec {
        final ServerLevel lv; final BoundingBox box; final Runnable work; final Consumer<Boolean> after;
        final Semaphore resume = new Semaphore(0), parked = new Semaphore(0);
        volatile boolean finished, failed, dead; volatile long sliceEnd; Thread th; long t0; int ticks;
        /** The box's chunks, taken on the server thread before each slice: getChunkNow answers null on any other thread. */
        volatile Long2ObjectOpenHashMap<LevelChunk> chunks;
        Rec(ServerLevel lv, BoundingBox box, Runnable work, Consumer<Boolean> after) { this.lv = lv; this.box = box; this.work = work; this.after = after; }
    }
    private static final ArrayDeque<Rec> RECQ = new ArrayDeque<>();
    private static Rec rec;
    private static final ThreadLocal<Rec> WORKER = new ThreadLocal<>();
    public static final long REC_BUDGET_NS = 8_000_000L;

    /** Run work (a builder that fills a deferred Canvas) on a worker thread in server-tick slices; after.accept(true) on the server thread when it finished. */
    public static void record(ServerLevel lv, BoundingBox box, Runnable work, Consumer<Boolean> after) {
        hook();
        RECQ.add(new Rec(lv, box, work, after));
    }
    private static void hook() {
        if (hooked) return; hooked = true;
        NeoForge.EVENT_BUS.addListener(BuildSlices::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> reset());
    }
    /** worldswitch: drop everything that belongs to the closed world. A parked recording thread is woken, unwinds and ends. */
    private static void reset() {
        Rec r = rec;
        if (r != null && r.th != null) {
            r.dead = true; r.sliceEnd = 0; r.resume.release();
        }
        rec = null; RECQ.clear(); QUEUE.clear(); cur = null; keep = null; keys = null; sorting = null; fix = null; i = 0; phase = 0; fi = 0; li = 0;
    }
    private static final class Closed extends Error { Closed() { super(null, null, false, false); } }
    /** Called by the Canvas every few hundred blocks: pause the builder thread when its slice is used up. No-op on any other thread. */
    public static void checkpoint() {
        Rec r = WORKER.get();
        if (r != null && r.dead) throw new Closed();
        if (r == null || System.nanoTime() < r.sliceEnd) return;
        r.parked.release(); r.resume.acquireUninterruptibly();
        if (r.dead) throw new Closed();
    }
    /** Block read that also works on the builder thread (where getChunkNow is null, so everything would read as air: nothing was ever cleared). */
    public static BlockState state(net.minecraft.world.level.LevelAccessor lv, BlockPos p) {
        if (!(lv instanceof ServerLevel sl)) return lv.getBlockState(p);
        var ch = chunk(sl, p.getX() >> 4, p.getZ() >> 4);
        return ch == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : ch.getBlockState(p);
    }
    /** As Level.getHeight: y of the first free cell above the highest block of that type. */
    public static int height(net.minecraft.world.level.LevelAccessor lv, net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z) {
        if (!(lv instanceof ServerLevel sl)) return lv.getHeight(t, x, z);
        var ch = chunk(sl, x >> 4, z >> 4);
        return ch == null ? sl.getMinBuildHeight() : ch.getHeight(t, x, z) + 1;
    }
    /** The builder thread only runs while the server thread waits for it, so it may read the chunks the server thread handed over. */
    private static LevelChunk chunk(ServerLevel sl, int cx, int cz) {
        Rec r = WORKER.get();
        if (r == null) return sl.getChunkSource().getChunkNow(cx, cz);
        var m = r.chunks;
        return m == null ? null : m.get(ChunkPos.asLong(cx, cz));
    }
    private static void handOver(Rec r) {
        var m = new Long2ObjectOpenHashMap<LevelChunk>();
        for (int cx = r.box.minX() >> 4; cx <= r.box.maxX() >> 4; cx++)
            for (int cz = r.box.minZ() >> 4; cz <= r.box.maxZ() >> 4; cz++) {
                var ch = r.lv.getChunkSource().getChunkNow(cx, cz);
                if (ch != null) m.put(ChunkPos.asLong(cx, cz), ch);
            }
        r.chunks = m;
    }
    private static void recTick() {
        if (rec == null) {
            rec = RECQ.poll(); if (rec == null) return;
            Rec r = rec; r.t0 = System.nanoTime();
            r.th = new Thread(() -> {
                WORKER.set(r); r.resume.acquireUninterruptibly();
                try { r.work.run(); } catch (Closed closed) { r.failed = true; } catch (Throwable t) { r.failed = true; IndComplex.LOG.error("site recording failed", t); }
                finally { r.finished = true; r.parked.release(); }
            }, "indc-site-recorder");
            r.th.setDaemon(true); r.th.setPriority(Thread.MIN_PRIORITY); r.th.start();
        }
        Rec r = rec;
        if (!r.finished && !net.indcomplex.core.ChunkGate.ready(r.lv, r.box.minX(), r.box.minZ(), r.box.maxX(), r.box.maxZ())) return;
        if (!r.finished) {
            handOver(r);
            r.ticks++;
            r.sliceEnd = System.nanoTime() + REC_BUDGET_NS;
            r.resume.release();
            try { r.parked.tryAcquire(REC_BUDGET_NS + 12_000_000L, TimeUnit.NANOSECONDS); } catch (InterruptedException ignored) { }
        }
        if (r.finished) {
            rec = null;
            IndComplex.LOG.info("site recorded in {} ms over {} ticks (worker thread)", (System.nanoTime() - r.t0) / 1_000_000, r.ticks);
            try { r.after.accept(!r.failed); } catch (Exception ex) { IndComplex.LOG.error("site follow-up failed", ex); }
        }
    }
    public static long worstRecNs;
    public static boolean busy() { return cur != null || !QUEUE.isEmpty() || rec != null || !RECQ.isEmpty(); }

    public static void enqueue(ServerLevel lv, Buf buf, BoundingBox box, Runnable done) {
        hook();
        QUEUE.add(new Job(lv, buf, box, done));
    }

    private static void tick(ServerTickEvent.Post e) {
        long r0 = System.nanoTime();
        try { recTick(); } catch (Exception ex) { IndComplex.LOG.error("recording slice failed", ex); rec = null; }
        long recNs = System.nanoTime() - r0; worstRecNs = Math.max(worstRecNs, recNs);
        if (cur == null) { cur = QUEUE.poll(); if (cur == null) return; start(); jobStart = System.nanoTime(); jobTicks = 0; jobWorst = 0; }
        long t0 = System.nanoTime(), end = t0 + BUDGET_NS - Math.min(recNs, BUDGET_NS / 2);
        jobTicks++;
        try {
            if (!step(end)) { long d = System.nanoTime() - t0; worstSliceNs = Math.max(worstSliceNs, d); jobWorst = Math.max(jobWorst, d); return; }
            Job j = cur;
            IndComplex.LOG.info("site placed: {} blocks in {} ms over {} ticks, worst slice {} ms", j.buf.map.size(), (System.nanoTime() - jobStart) / 1_000_000, jobTicks, Math.max(jobWorst, System.nanoTime() - t0) / 1_000_000); cur = null; keys = null; fix = null; keep.report(); keep = null;
            try { j.done.run(); } catch (Exception ex) { IndComplex.LOG.error("site follow-up failed", ex); }
        } catch (Exception ex) {
            IndComplex.LOG.error("site build slice failed", ex); cur = null;
        }
        worstSliceNs = Math.max(worstSliceNs, System.nanoTime() - t0);
    }

    private static void start() {
        Buf b = cur.buf;
        long[] ks = b.map.keySet().toLongArray();
        int minY = cur.lv.getMinBuildHeight();
        sorting = CompletableFuture.supplyAsync(() -> {
            long[] s = new long[ks.length];
            for (int k = 0; k < ks.length; k++) s[k] = ((long) (BlockPos.getY(ks[k]) - minY) << 40) | k;
            Arrays.sort(s);
            return s;
        });
        keys = ks; i = 0; phase = 0; fi = 0; li = 0; fix = null; keep = null;
    }

    /** One slice. True when the whole job has been placed. */
    private static boolean step(long end) {
        ServerLevel lv = cur.lv; Buf b = cur.buf; BoundingBox bx = cur.box;
        if (!net.indcomplex.core.ChunkGate.ready(lv, bx.minX(), bx.minZ(), bx.maxX(), bx.maxZ())) return false;
        if (keep == null) keep = PlayerThings.find(lv, bx);
        if (phase == 0 || phase == 1) {
            if (!sorting.isDone()) return false;
            long[] s = sorting.join();
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            int n = 0;
            while (phase < 2) {
                while (i < s.length) {
                    long k = keys[(int) (s[i] & 0xFFFFFFFFFFL)];
                    BlockState st = b.map.get(k);
                    boolean special = st.getLightEmission() > 0 || st.hasBlockEntity() || st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
                    if ((phase == 0) == special) { i++; continue; }
                    mp.set(k);
                    BlockState now = lv.getBlockState(mp);
                if (now != st && !keep.keeps(mp) && (!st.isAir() || PlayerThings.natural(now))) lv.setBlock(mp, st, 2);   // clearing takes terrain only, never a build
                    i++; totalBlocks++;
                    if ((++n & 15) == 0 && System.nanoTime() > end) return false;
                }
                phase++; i = 0;
            }
        }
        if (phase == 2) {
            if (fix == null) { fix = b.fixups.toLongArray(); }
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            while (fi < fix.length) {
                mp.set(fix[fi++]);
                if (keep.keeps(mp)) continue;
                BlockState c = lv.getBlockState(mp), n = Block.updateFromNeighbourShapes(c, lv, mp);
                if (n != c) lv.setBlock(mp, n, 2);
                if ((fi & 63) == 0 && System.nanoTime() > end) return false;
            }
            phase = 3;
        }
        if (phase == 3) {
            while (li < b.later.size()) {
                try { b.later.get(li++).run(); } catch (Exception ex) { IndComplex.LOG.warn("block entity job failed", ex); }
                if (System.nanoTime() > end) return false;
            }
        }
        return true;
    }
}
