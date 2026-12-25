/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** The lights worker: near each player it visits one chunk every few ticks, turns town glass into lit windows (once, in town zones), swaps always-on lantern posts for street lamps
 *  and switches lamps and windows to the clock. Chunks are re-checked only while a dusk or dawn transition runs, then once per steady stretch. */
public final class Switcher {
    private Switcher() {}
    static final int R = 5, MAX_FLIPS = 40, MAX_CONV = 700;
    static final Map<Long, Integer> synced = new HashMap<>();           // chunk -> epoch it was fully in sync
    static final Map<Long, long[]> conv = new HashMap<>();              // chunk -> {firstPassTick, lastChangeTick}
    static int rr = 0;
    static int lastEpoch = -1;
    public static long statChunks, statConv, statFlips, statLamps;

    static boolean isMine(BlockState s) { return s.is(Routines.LAMP.get()) || s.is(Routines.LIT_WINDOW.get()) || s.is(Routines.LIT_PANE.get()); }
    static boolean isCandidate(BlockState s) { return isMine(s) || s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.LANTERN); }

    public static void tick(ServerLevel lv, long gt) {
        if (gt % 4 != 0 || lv.players().isEmpty()) return;
        int ep = Glow.epoch(lv);
        if (ep != lastEpoch) { lastEpoch = ep; if (synced.size() > 4000) synced.clear(); }
        rr++;
        for (ServerPlayer p : lv.players()) {
            if (p.isSpectator() && false) continue;
            int side = 2 * R + 1;
            int k = (rr * 7 + p.getId() * 13) % (side * side);
            int cx = (p.getBlockX() >> 4) + (k % side) - R, cz = (p.getBlockZ() >> 4) + (k / side) - R;
            try { visit(lv, cx, cz, ep, false); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("routines: chunk pass failed", ex); }
        }
    }

    /** One chunk. force = ignore the "done" marks (dev relight). Returns blocks changed. */
    public static int visit(ServerLevel lv, int cx, int cz, int epoch, boolean force) {
        LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
        if (ch == null) return 0;
        long key = ChunkPos.asLong(cx, cz);
        boolean transition = Glow.transition(epoch);
        if (!force && !transition && synced.getOrDefault(key, -1) == epoch && RoutData.get(lv).done.contains(key)) return 0;
        RoutData rd = RoutData.get(lv);
        boolean zone = rd.inZone(cx * 16 + 8, cz * 16 + 8) || force;
        boolean convDone = rd.done.contains(key) && !force;
        long gt = lv.getGameTime(), tod = Hours.tod(lv);
        // isWindowish looks one block over the edge: convert glass only when the 4 neighbours are loaded, never wait for them
        var cs = lv.getChunkSource();
        boolean near = cs.getChunkNow(cx + 1, cz) != null && cs.getChunkNow(cx - 1, cz) != null && cs.getChunkNow(cx, cz + 1) != null && cs.getChunkNow(cx, cz - 1) != null;
        int changed = 0, flips = 0, converted = 0, mismatches = 0;
        LevelChunkSection[] secs = ch.getSections();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int si = 0; si < secs.length; si++) {
            LevelChunkSection sec = secs[si];
            if (sec == null || sec.hasOnlyAir()) continue;
            if (!sec.maybeHas(Switcher::isCandidate)) continue;
            int by = SectionPos.sectionToBlockCoord(ch.getSectionYFromSectionIndex(si));
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState s = sec.getBlockState(x, y, z);
                if (!isCandidate(s)) continue;
                mp.set(cx * 16 + x, by + y, cz * 16 + z);
                Block b = s.getBlock();
                if (b == Routines.LAMP.get()) {
                    if (s.getValue(LampBlock.PART) == LampBlock.Part.HEAD) {
                        boolean want = Glow.lampOn(tod, mp);
                        if (want != s.getValue(LampBlock.LIT)) { mismatches++; if (flips < MAX_FLIPS) { lv.setBlock(mp, s.setValue(LampBlock.LIT, want), 2); flips++; } }
                    }
                } else if (b == Routines.LIT_WINDOW.get() || b == Routines.LIT_PANE.get()) {
                    boolean want = Glow.windowOn(tod, mp);
                    boolean cur = b == Routines.LIT_WINDOW.get() ? s.getValue(LitWindowBlock.LIT) : s.getValue(LitWindowPaneBlock.LIT);
                    if (want != cur) { mismatches++; if (flips < MAX_FLIPS) { lv.setBlock(mp, b == Routines.LIT_WINDOW.get() ? s.setValue(LitWindowBlock.LIT, want) : s.setValue(LitWindowPaneBlock.LIT, want), 2); flips++; } }
                } else if (!convDone && converted < MAX_CONV) {
                    if (b == Blocks.GLASS && near && zone && Glow.convertGlass(mp) && isWindowish(lv, mp)) {
                        lv.setBlock(mp.immutable(), Routines.LIT_WINDOW.get().defaultBlockState().setValue(LitWindowBlock.LIT, Glow.windowOn(tod, mp)), 2); converted++;
                    } else if (b == Blocks.GLASS_PANE && near && zone && Glow.convertGlass(mp) && isWindowish(lv, mp)) {
                        lv.setBlock(mp.immutable(), litPane(s, Glow.windowOn(tod, mp)), 2); converted++;
                    } else if (b == Blocks.LANTERN && !s.getValue(LanternBlock.HANGING)) {
                        if (swapLantern(lv, mp.immutable(), zone, tod)) { converted++; statLamps++; }
                    }
                }
            }
        }
        changed = flips + converted;
        statChunks++; statConv += converted; statFlips += flips;
        // bookkeeping: conversion is final after a second pass >= 1500 ticks later changed nothing
        long[] st = conv.computeIfAbsent(key, k -> new long[]{gt, gt});
        if (converted > 0) st[1] = gt;
        if (!convDone && near && zone && !force && gt - st[0] >= 1500 && gt - st[1] >= 1500) { rd.done.add(key); rd.setDirty(); }
        if (mismatches == 0 || flips == mismatches) synced.put(key, epoch);
        return changed;
    }

    /** The block a lit window was before this worker swapped it. */
    public static Block plain(Block b) { return b == Routines.LIT_PANE.get() ? Blocks.GLASS_PANE : b == Routines.LIT_WINDOW.get() ? Blocks.GLASS : b; }

    /** For a town building that was replaced: glass in chunks whose one conversion is already over becomes lit windows here, or it would stay dark for good. */
    public static int convertAgain(ServerLevel lv, Iterable<BlockPos> cells) {
        RoutData rd = RoutData.get(lv); long tod = Hours.tod(lv); int n = 0;
        for (BlockPos p : cells) {
            BlockState s = lv.getBlockState(p);
            if (!rd.done.contains(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4)) || !Glow.convertGlass(p) || !isWindowish(lv, p)) continue;
            if (s.is(Blocks.GLASS)) { lv.setBlock(p, Routines.LIT_WINDOW.get().defaultBlockState().setValue(LitWindowBlock.LIT, Glow.windowOn(tod, p)), 2); n++; }
            else if (s.is(Blocks.GLASS_PANE)) { lv.setBlock(p, litPane(s, Glow.windowOn(tod, p)), 2); n++; }
        }
        return n;
    }
    private static BlockState litPane(BlockState s, boolean on) {
        BlockState n = Routines.LIT_PANE.get().defaultBlockState();
        for (var pr : new net.minecraft.world.level.block.state.properties.BooleanProperty[]{IronBarsBlock.NORTH, IronBarsBlock.EAST, IronBarsBlock.SOUTH, IronBarsBlock.WEST, IronBarsBlock.WATERLOGGED}) n = n.setValue(pr, s.getValue(pr));
        return n.setValue(LitWindowPaneBlock.LIT, on);
    }

    /** Glass that belongs to a wall: not a skylight and not a stack of 3+ (aquarium / greenhouse roof). */
    static boolean isWindowish(ServerLevel lv, BlockPos p) {
        if (lv.getBlockState(p.above()).is(Blocks.GLASS) && lv.getBlockState(p.below()).is(Blocks.GLASS) && lv.getBlockState(p.above(2)).is(Blocks.GLASS)) return false;
        int solid = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (!lv.getBlockState(p.relative(d)).isAir()) solid++;
        return solid >= 1 || lv.getBlockState(p.below()).canOcclude() || lv.getBlockState(p.above()).canOcclude();
    }

    /** A lantern on top of 2-4 fence/wall posts (district lamps, road lamps): replace by a real street lamp. */
    static boolean swapLantern(ServerLevel lv, BlockPos lantern, boolean zone, long tod) {
        int n = 0; BlockPos q = lantern.below();
        boolean spruce = false;
        while (n < 5) {
            BlockState s = lv.getBlockState(q);
            if (s.getBlock() instanceof FenceBlock || s.getBlock() instanceof WallBlock) { if (s.is(Blocks.SPRUCE_FENCE)) spruce = true; n++; q = q.below(); } else break;
        }
        if (n < 2 || n > 4) return false;
        if (!zone && !spruce) return false;
        BlockPos base = q.above();
        if (!lv.getBlockState(q).isFaceSturdy(lv, q, Direction.UP)) return false;
        int top = base.getY() + LampBlock.HEIGHT - 1;
        for (int y = lantern.getY() + 1; y <= top; y++) if (!lv.getBlockState(lantern.atY(y)).isAir()) return false;
        // clear the old post
        for (int y = base.getY(); y <= lantern.getY(); y++) lv.setBlock(lantern.atY(y), Blocks.AIR.defaultBlockState(), 18);
        Direction face = Direction.from2DDataValue(Glow.hash(base.getX(), 3, base.getZ()) & 3);
        return Lamps.place(lv, base, face, LampBlock.HEIGHT);
    }
}
