/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.heists.HeistData;
import net.indcomplex.heists.PlaqueRackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Restock {
    private Restock() {}
    private static final Map<Long, Long> SCANNED = new HashMap<>();

    public static void init() { NeoForge.EVENT_BUS.addListener(Restock::tick); }

    private static long now(ServerLevel lv) { return lv.getServer().overworld().getGameTime(); }
    private static long delay(boolean crate) { return (crate ? SecConfig.crateMinutes() : SecConfig.vaultMinutes()) * 1200L; }

    public static void schedule(ServerLevel lv, BlockPos p, boolean crate) {
        HeistData hd = HeistData.get(lv.getServer());
        hd.restock.put(p.asLong(), now(lv) + delay(crate)); hd.setDirty();
    }
    public static long minutesLeft(ServerLevel lv, BlockPos p, boolean crate) {
        HeistData hd = HeistData.get(lv.getServer());
        Long due = hd.restock.get(p.asLong());
        if (due == null) { schedule(lv, p, crate); return delay(crate) / 1200L; }
        return Math.max(1, (due - now(lv) + 1199) / 1200L);
    }

    private static boolean emptied(BlockState s) {
        if (s.getBlock() instanceof VaultShelfBlock) return !s.getValue(VaultShelfBlock.STOCKED);
        if (s.getBlock() instanceof PlaqueRackBlock) return !s.getValue(PlaqueRackBlock.STOCKED);
        if (s.getBlock() instanceof SecuredCrateBlock) return s.getValue(SecuredCrateBlock.OPEN);
        return false;
    }
    private static boolean isCrate(BlockState s) { return s.getBlock() instanceof SecuredCrateBlock; }

    /** Puts the block back to stocked / locked. Returns true if it was one of ours and changed. */
    private static boolean restock(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        if (s.getBlock() instanceof VaultShelfBlock && !s.getValue(VaultShelfBlock.STOCKED)) lv.setBlock(p, s.setValue(VaultShelfBlock.STOCKED, true), 3);
        else if (s.getBlock() instanceof PlaqueRackBlock && !s.getValue(PlaqueRackBlock.STOCKED)) lv.setBlock(p, s.setValue(PlaqueRackBlock.STOCKED, true), 3);
        else if (s.getBlock() instanceof SecuredCrateBlock && s.getValue(SecuredCrateBlock.OPEN)) lv.setBlock(p, s.setValue(SecuredCrateBlock.OPEN, false), 3);
        else return false;
        return true;
    }

    private static boolean playerNear(ServerLevel lv, BlockPos p, double r) {
        for (ServerPlayer pl : lv.players()) if (pl.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5) < r * r) return true;
        return false;
    }

    /** Forces every pending restock within r blocks of pos (test / admin). Returns how many blocks changed. */
    public static int force(ServerLevel lv, BlockPos at, int r) {
        HeistData hd = HeistData.get(lv.getServer());
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) {
            if (!ChunkGate.has(lv, p)) continue;
            BlockState s = lv.getBlockState(p);
            if (emptied(s) && restock(lv, p)) { hd.restock.remove(p.asLong()); n++; }
        }
        if (n > 0) hd.setDirty();
        return n;
    }
    /** Test: pulls every pending due time within r blocks forward to "now" (the next sweep restocks them). Returns the count. */
    public static int dueNow(ServerLevel lv, BlockPos at, int r) {
        HeistData hd = HeistData.get(lv.getServer());
        int n = 0;
        for (var e : hd.restock.entrySet()) { BlockPos p = BlockPos.of(e.getKey()); if (p.distManhattan(at) <= r * 3) { e.setValue(now(lv) - 1); n++; } }
        if (n > 0) hd.setDirty();
        return n;
    }

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer();
        long t = srv.getTickCount();
        if (t % 100 != 53) return;
        ServerLevel lv = srv.overworld();
        try { sweep(srv, lv); if (t % 200 == 53) catchUp(srv, lv); }
        catch (Exception ex) { IndComplex.LOG.warn("restock: sweep failed", ex); }
    }

    private static void sweep(MinecraftServer srv, ServerLevel lv) {
        HeistData hd = HeistData.get(srv);
        if (hd.restock.isEmpty()) return;
        long now = lv.getGameTime();
        List<Long> done = new ArrayList<>();
        for (var en : hd.restock.entrySet()) {
            if (en.getValue() > now) continue;
            BlockPos p = BlockPos.of(en.getKey());
            if (!ChunkGate.has(lv, p)) continue;               // waits for the chunk: the due time is on the world clock, so it fires the moment the chunk loads
            BlockState s = lv.getBlockState(p);
            if (!emptied(s)) { done.add(en.getKey()); continue; }   // block gone or already stocked
            if (playerNear(lv, p, 16)) continue;               // never pop loot back in a player's face
            restock(lv, p);
            done.add(en.getKey());
        }
        if (!done.isEmpty()) { for (Long k : done) hd.restock.remove(k); hd.setDirty(); }
    }

    private static void catchUp(MinecraftServer srv, ServerLevel lv) {
        HeistData hd = HeistData.get(srv);
        long now = lv.getGameTime();
        int budget = 6;
        for (ServerPlayer p : lv.players()) {
            ChunkPos c = p.chunkPosition();
            for (int dx = -5; dx <= 5 && budget > 0; dx++) for (int dz = -5; dz <= 5 && budget > 0; dz++) {
                int cx = c.x + dx, cz = c.z + dz;
                long k = ChunkPos.asLong(cx, cz);
                Long last = SCANNED.get(k);
                if (last != null && now - last < 3000) continue;
                LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                SCANNED.put(k, now); budget--;
                LevelChunkSection[] secs = ch.getSections();
                for (int i = 0; i < secs.length; i++) {
                    LevelChunkSection sec = secs[i];
                    if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(Restock::emptied)) continue;
                    int y0 = ch.getMinSection() * 16 + i * 16;
                    for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                        BlockState s = sec.getBlockState(x, y, z);
                        if (!emptied(s)) continue;
                        BlockPos bp = new BlockPos(cx * 16 + x, y0 + y, cz * 16 + z);
                        if (hd.restock.putIfAbsent(bp.asLong(), now + delay(isCrate(s))) == null) hd.setDirty();
                    }
                }
            }
        }
    }
}
