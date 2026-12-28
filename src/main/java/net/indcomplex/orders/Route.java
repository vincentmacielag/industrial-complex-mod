/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.automation.RobotPathing;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * 043 crew: the way on foot across a building or into the next one. The game's own path finder gives up after 1,000 cells, which is
 * one hall. This one looks at a few cells every tick, all workers together at most half a millisecond, and hands out short legs.
 */
final class Route {
    private static final int CELLS = 30_000, FAR = 160, LEG = 4;
    private static final long BUDGET = 500_000, SLICE = 150_000;   // nanoseconds a tick, for everybody; per-route round-robin slice
    private static final Deque<Route> QUEUE = new ArrayDeque<>();

    private final ServerLevel lv;
    private final UUID owner;
    private final BlockPos from;
    private final LongOpenHashSet to = new LongOpenHashSet();
    private final Long2LongOpenHashMap came = new Long2LongOpenHashMap();
    private final LongArrayFIFOQueue open = new LongArrayFIFOQueue();
    private boolean done;
    private Deque<BlockPos> legs;   // null = no way

    private Route(ServerLevel lv, UUID owner, BlockPos from, Collection<BlockPos> stands) {
        this.lv = lv; this.owner = owner; this.from = from.immutable();
        for (BlockPos s : stands) to.add(s.asLong());
        came.put(from.asLong(), from.asLong());
        open.enqueue(from.asLong());
        if (to.isEmpty()) done = true;
    }

    static Route ask(ServerLevel lv, UUID owner, BlockPos from, Collection<BlockPos> stands) {
        Route r = new Route(lv, owner, from, stands);
        if (!r.done) QUEUE.add(r);
        return r;
    }
    /** The whole search at once, for the self-check. */
    static Route now(ServerLevel lv, UUID owner, BlockPos from, Collection<BlockPos> stands) {
        Route r = new Route(lv, owner, from, stands);
        while (!r.done) r.look(Long.MAX_VALUE);
        return r;
    }
    void drop() { done = true; }
    boolean done() { return done; }
    Deque<BlockPos> legs() { return legs; }
    int looked() { return came.size(); }

    static void forget() { QUEUE.clear(); }
    /** Every server tick: round-robin so one unreachable search never starves other workers. */
    static void tick() {
        if (QUEUE.isEmpty()) return;
        long end = System.nanoTime() + BUDGET;
        while (!QUEUE.isEmpty()) {
            long now = System.nanoTime();
            if (now >= end) break;
            Route r = QUEUE.poll();
            if (r.done) continue;
            r.look(Math.min(end, now + SLICE));
            if (!r.done) QUEUE.addLast(r);
        }
    }

    private void look(long end) {
        for (int n = 1; !done; n++) {
            if (open.isEmpty() || came.size() > CELLS) { done = true; return; }
            if (n % 32 == 0 && end != Long.MAX_VALUE && System.nanoTime() > end) return;
            long at = open.dequeueLong();
            if (to.contains(at)) { found(at); return; }
            BlockPos p = BlockPos.of(at);
            for (Direction d : Direction.Plane.HORIZONTAL) for (int dy : new int[]{0, 1, -1}) {
                BlockPos q = p.relative(d).above(dy);
                long k = q.asLong();
                if (came.containsKey(k) || Math.abs(q.getX() - from.getX()) > FAR || Math.abs(q.getZ() - from.getZ()) > FAR || !ChunkGate.has(lv, q)) continue;
                if (!stand(q) || dy == 1 && !free(p.above(2)) || dy == -1 && !free(q.above(2))) continue;
                came.put(k, at);
                open.enqueue(k);
                break;
            }
        }
    }

    private boolean isDoor(BlockPos w) {
        BlockState ws = lv.getBlockState(w);
        return RobotPathing.opens(lv, w, ws, owner) || ws.getBlock() instanceof net.indcomplex.doors.DoorPanelBlock;
    }

    private void found(long at) {
        List<BlockPos> way = new ArrayList<>();
        for (long k = at; ; k = came.get(k)) { way.add(BlockPos.of(k)); if (k == from.asLong()) break; }
        Collections.reverse(way);
        legs = new ArrayDeque<>();
        int since = 0;
        for (int i = 1; i < way.size() - 1; i++) {
            BlockPos w = way.get(i);
            if (isDoor(w)) {
                int next = i + 1;
                while (next < way.size() - 1 && isDoor(way.get(next))) next++;
                if (next < way.size() - 1) {
                    BlockPos past = way.get(next);
                    if (!past.equals(legs.peekLast())) legs.add(past);
                    i = next;
                    since = 0;
                } else {
                    break;
                }
            } else if (++since >= LEG) {
                if (!w.equals(legs.peekLast())) legs.add(w);
                since = 0;
            }
        }
        BlockPos last = way.get(way.size() - 1);
        if (!last.equals(legs.peekLast())) legs.add(last);
        done = true;
    }

    private boolean free(BlockPos p) {
        BlockState s = lv.getBlockState(p);
        if (s.isAir()) return true;
        if (!s.getFluidState().isEmpty()) return false;
        var shape = s.getCollisionShape(lv, p);
        return shape.isEmpty() || RobotPathing.opens(lv, p, s, owner);
    }
    private boolean stand(BlockPos p) {
        if (!free(p.above())) return false;
        BlockState s = lv.getBlockState(p);
        if (!s.isAir() && !free(p)) return s.getFluidState().isEmpty() && s.getCollisionShape(lv, p).max(Direction.Axis.Y) <= 0.5;   // a slab or a carpet
        BlockPos b = p.below();
        var floor = lv.getBlockState(b).getCollisionShape(lv, b);
        return !floor.isEmpty() && floor.max(Direction.Axis.Y) <= 1.0;
    }
}
