/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.Tags;

import java.util.*;

/**
 * Ore and rock that players mine inside a mine or quarry grow back. Every mined cell is written down with the game time it comes back
 * (stored game time, not scheduled ticks, so a restart loses nothing); it returns only when its chunk is loaded and no player stands within 8 blocks.
 */
public final class MineRegrow {
    private MineRegrow() {}
    public static long ORE_TICKS = 24000L;    // 20 minutes
    public static long ROCK_TICKS = 9600L;    // 8 minutes
    static final int CAP = 80000;

    public static final class Data extends SavedData {
        final Map<Long, String> block = new HashMap<>();
        final Map<Long, Long> due = new HashMap<>();
        public static Data get(ServerLevel ow) { return ow.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indcomplex_mine_regrow"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (var e : block.entrySet()) { CompoundTag c = new CompoundTag(); c.putLong("p", e.getKey()); c.putString("b", e.getValue()); c.putLong("t", due.getOrDefault(e.getKey(), 0L)); l.add(c); }
            t.put("cells", l); return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            for (Tag x : t.getList("cells", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.block.put(c.getLong("p"), c.getString("b")); d.due.put(c.getLong("p"), c.getLong("t")); }
            return d;
        }
    }

    /** Call this from anything that removes a block in a mine (breaking, blasting, drill rigs). Cheap when the block is outside the zones or not ore/rock. */
    public static void record(ServerLevel sl, BlockPos pos, BlockState st) {
        if (sl.dimension() != Level.OVERWORLD || st.isAir()) return;
        boolean ore = st.is(Tags.Blocks.ORES);
        if (!ore && !st.is(BlockTags.BASE_STONE_OVERWORLD)) return;
        MineSites.Site s = MineSites.at(pos.getX(), pos.getZ());
        if (s == null) return;
        for (MineSites.Pad p : s.pads()) if (pos.getX() >= p.x0() && pos.getX() <= p.x1() && pos.getZ() >= p.z0() && pos.getZ() <= p.z1()) return;
        if (!s.quarry() && pos.getY() > s.y + 3) return;     // the hill above the mine is ordinary land
        Data d = Data.get(sl);
        if (d.block.size() >= CAP) return;
        long k = pos.asLong();
        d.block.put(k, BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString());
        d.due.put(k, sl.getGameTime() + (ore ? ORE_TICKS : ROCK_TICKS));
        d.setDirty();
    }

    /** Test/command helper: make every waiting cell come back sooner by this many ticks. Returns cells waiting. */
    public static int age(ServerLevel sl, long ticks) {
        Data d = Data.get(sl);
        for (var e : d.due.entrySet()) e.setValue(e.getValue() - ticks);
        d.setDirty();
        return d.block.size();
    }

    public static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 200 != 7) return;
        ServerLevel sl = srv.overworld();
        Data d = Data.get(sl);
        if (d.block.isEmpty()) return;
        long now = sl.getGameTime();
        List<Long> back = new ArrayList<>();
        for (var e : d.due.entrySet()) { if (e.getValue() <= now) back.add(e.getKey()); if (back.size() >= 400) break; }
        boolean ch = false;
        for (long k : back) {
            BlockPos p = BlockPos.of(k);
            if (!ChunkGate.has(sl, p)) continue;
            boolean near = false;
            for (ServerPlayer pl : sl.players()) if (pl.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) < 64) { near = true; break; }
            if (near) continue;
            BlockState cur = sl.getBlockState(p);
            if (cur.isAir() || cur.canBeReplaced()) {
                var b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(d.block.get(k)));
                if (b.isPresent()) sl.setBlock(p, b.get().defaultBlockState(), 2);
            }
            d.block.remove(k); d.due.remove(k); ch = true;
        }
        if (ch) d.setDirty();
    }
}
