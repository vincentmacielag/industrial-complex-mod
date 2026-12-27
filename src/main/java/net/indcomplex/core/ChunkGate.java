/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.core;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Comparator;

public final class ChunkGate {
    /** Tickets expire 60 s after the last ready() call, so nothing stays loaded if a build fails or is abandoned. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indcomplex_build", Comparator.comparingLong(ChunkPos::toLong), 1200);
    /** Short remote-UI access ticket (10 s) so tablet actions on distant owned facilities never fail with "not loaded". */
    private static final TicketType<ChunkPos> BRIEF = TicketType.create("indcomplex_brief", Comparator.comparingLong(ChunkPos::toLong), 200);

    private ChunkGate() { }

    public static boolean hasChunk(net.minecraft.world.level.Level lv, int cx, int cz) {
        if (lv instanceof ServerLevel s && s.getServer().isSameThread()) return s.getChunkSource().getChunkNow(cx, cz) != null;
        return lv.hasChunk(cx, cz);
    }
    /** The shared guard before block writes: also the chunks up to 16 blocks around. setBlock() reads the neighbours (shape and
     *  neighbour updates), so at a chunk edge an unloaded chunk next door stops the server until it is there. */
    public static boolean around(net.minecraft.world.level.Level lv, net.minecraft.core.BlockPos p) {
        int cx = p.getX() >> 4, cz = p.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!hasChunk(lv, cx + dx, cz + dz)) return false;
        return true;
    }
    public static boolean hasBlock(net.minecraft.world.level.Level lv, int x, int z) { return hasChunk(lv, x >> 4, z >> 4); }
    public static boolean has(net.minecraft.world.level.Level lv, net.minecraft.core.BlockPos p) { return !lv.isOutsideBuildHeight(p) && hasChunk(lv, p.getX() >> 4, p.getZ() >> 4); }

    /** Briefly loads a distant owned chunk (radius 2, 10 s ticket) so remote tablet actions work seamlessly. */
    public static boolean loadBriefly(ServerLevel lv, net.minecraft.core.BlockPos p) {
        if (lv == null || p == null || lv.isOutsideBuildHeight(p)) return false;
        ChunkPos cp = new ChunkPos(p);
        lv.getChunkSource().addRegionTicket(BRIEF, cp, 2, cp);
        return lv.getChunk(cp.x, cp.z) != null;
    }

    public static boolean ready(ServerLevel lv, int x1, int z1, int x2, int z2) {
        var cs = lv.getChunkSource();
        boolean all = true;
        for (int cx = Math.min(x1, x2) >> 4; cx <= Math.max(x1, x2) >> 4; cx++)
            for (int cz = Math.min(z1, z2) >> 4; cz <= Math.max(z1, z2) >> 4; cz++) {
                ChunkPos p = new ChunkPos(cx, cz);
                cs.addRegionTicket(TICKET, p, 0, p);
                if (all && cs.getChunkNow(cx, cz) == null) all = false;
            }
        return all;
    }

    /** Terrain height without generating anything on the server thread: the loaded chunk's heightmap when the chunk is loaded,
     *  else the world generator's noise height (what vanilla uses to place structures). WG types are mapped for loaded chunks
     *  (full chunks don't keep them: that was the "Unprimed heightmap" log spam). */
    /** The world generator's sea level. Level.getSeaLevel() is hard-coded to 63 in 1.21.1, which floated flat-world bases 120 blocks up. */
    public static int sea(ServerLevel lv) { return lv.getChunkSource().getGenerator().getSeaLevel(); }

    public static int height(ServerLevel lv, Heightmap.Types type, int x, int z) {
        var cs = lv.getChunkSource();
        if (cs.getChunkNow(x >> 4, z >> 4) != null) return lv.getHeight(live(type), x, z);
        return noise(lv, type, x, z);
    }

    private static final java.util.Map<ServerLevel, it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap[]> CACHES = new java.util.WeakHashMap<>();
    private static long budgetDeadline;
    private static int fresh;             // new heights worked out in this within() call: always at least 4, so a retry can never stall

    public static final class OutOfTime extends RuntimeException {
        OutOfTime() { super("chunkgate: time budget used up", null, false, false); }
    }
    public static final OutOfTime OUT_OF_TIME = new OutOfTime();

    public static int noise(ServerLevel lv, Heightmap.Types type, int x, int z) {
        var cs = lv.getChunkSource();
        if (!lv.getServer().isSameThread()) return cs.getGenerator().getBaseHeight(x, z, type, lv, cs.randomState());
        var arr = CACHES.computeIfAbsent(lv, k -> new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap[Heightmap.Types.values().length]);
        var m = arr[type.ordinal()];
        if (m == null) { m = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap(); m.defaultReturnValue(Integer.MIN_VALUE); arr[type.ordinal()] = m; }
        long k = ((long) x << 32) | (z & 0xffffffffL);
        int v = m.get(k);
        if (v != Integer.MIN_VALUE) return v;
        if (budgetDeadline != 0 && fresh >= 4 && System.nanoTime() > budgetDeadline) throw OUT_OF_TIME;
        fresh++;
        v = cs.getGenerator().getBaseHeight(x, z, type, lv, cs.randomState());
        if (m.size() > 300_000) m.clear();
        m.put(k, v);
        return v;
    }

    /** Runs r with a deadline for new noise heights. False if it ran out of time (call it again later: finished heights are cached). */
    public static boolean within(long deadlineNanos, Runnable r) {
        long prev = budgetDeadline; int pf = fresh;
        budgetDeadline = deadlineNanos; fresh = 0;
        try { r.run(); return true; }
        catch (OutOfTime e) { return false; }
        finally { budgetDeadline = prev; fresh = pf; }
    }

    public static Heightmap.Types live(Heightmap.Types t) {
        return switch (t) {
            case OCEAN_FLOOR_WG -> Heightmap.Types.OCEAN_FLOOR;
            case WORLD_SURFACE_WG -> Heightmap.Types.WORLD_SURFACE;
            default -> t;
        };
    }
}
