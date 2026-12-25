/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilField;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PumpMove {
    private PumpMove() {}

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** a check holds the move back while it sets up and pictures the old crowding */
    static boolean hold;

    private static final java.util.Map<String, Integer> WAITED = new java.util.HashMap<>();

    /** The crews finish a plot only with all of it loaded. */
    static void wholePlot(ServerLevel lv, OilPlots.Plot plot) {
        OilPlots.Rect f = plot.box();
        ChunkGate.ready(lv, f.x0() - 24, f.z0() - 24, f.x1() + 24, f.z1() + 24);
    }

    static boolean on() { return Lanes.on("oil") && Lanes.on("pumps"); }

    static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % 4 != 1) return;
        ServerLevel lv = server.overworld();
        Moves moves = Moves.get(server);
        for (Move m : moves.list) if (m.old) { repair(server, lv, moves, m); return; }
        if (!on() || hold) return;
        for (RefinerySite s : OilSites.get(server).sites.values()) {
            if (s.pumpLayout != 0) continue;
            long t = System.nanoTime();
            boolean used = step(server, lv, s);
            long ms = (System.nanoTime() - t) / 1_000_000;
            if (ms > 25) IndComplex.LOG.info("pumps {}: a step took {} ms", s.plot, ms);
            if (used) return;
        }
    }

    /** Pumpjacks of the old installer that are still to be looked at. */
    static List<BlockPos> pending(RefinerySite s, OilPlots.Plot plot) {
        List<BlockPos> out = new ArrayList<>();
        if (s.pumpLayout != 0) return out;
        for (long k : s.pumpjacks) {
            BlockPos p = BlockPos.of(k);
            if (PumpLayout.oldGrid(plot.field(), p.getX(), p.getZ())) out.add(p);
        }
        return out;
    }

    /** One move. True = this site used the step (moved, or waits for chunks). */
    private static boolean step(MinecraftServer server, ServerLevel lv, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return false;
        List<BlockPos> pending = pending(s, plot);
        // the ground crews first: the field is loaded so that they can finish it (5 minutes at most, then move anyway)
        if (!pending.isEmpty() && OilFlat.busy(server, s.plot) && WAITED.merge(s.plot, 1, Integer::sum) < 1500) {
            wholePlot(lv, plot);
            return false;
        }
        for (BlockPos p : pending) {
            if (!PumpLayout.ready(lv, p.getX(), p.getZ())) return true;
            BlockState st = lv.getBlockState(p);
            if (!st.is(Oil.PUMPJACK.get())) {          // gone
                s.pumpjacks.remove(p.asLong());
                OilSites.get(server).setDirty();
                return true;
            }
        }
        // one that faces another way was set down by hand
        pending.removeIf(p -> lv.getBlockState(p).getValue(MultiblockControllerBlock.FACING) != Direction.SOUTH);
        if (!pending.isEmpty()) {
            Set<Long> settled = new HashSet<>(s.pumpjacks);
            for (BlockPos p : pending) settled.remove(p.asLong());
            for (int[] place : PumpLayout.places(plot.field())) {
                if (PumpLayout.taken(place, settled)) continue;
                if (!PumpLayout.ready(lv, place[0], place[1])) return true;
                pending.sort(Comparator.comparingDouble((BlockPos p) -> p.distToCenterSqr(place[0], p.getY(), place[1])));
                for (BlockPos from : pending) {
                    int ticks = PumpjackBlockEntity.ticksPerBarrel(OilField.richnessAt(lv, from.getX(), from.getZ()));
                    BlockPos to = PumpLayout.spot(lv, plot, place, new HashSet<>(PumpLayout.cells(from)), ticks);
                    if (to != null && move(server, lv, s, from, to)) return true;
                }
            }
            IndComplex.LOG.info("pumps {}: {} pumpjacks stay where they are, no clear place for them", s.plot, pending.size());
        }
        s.pumpLayout = 1;
        OilSites.get(server).setDirty();
        IndComplex.LOG.info("pumps {}: layout done, {} pumpjacks", s.plot, s.pumpjacks.size());
        return false;
    }

    private static boolean move(MinecraftServer server, ServerLevel lv, RefinerySite s, BlockPos from, BlockPos to) {
        if (!(lv.getBlockEntity(from) instanceof MultiblockBlockEntity be)) return false;
        Moves moves = Moves.get(server);
        Move m = new Move();
        m.from = from.asLong();
        m.to = to.asLong();
        m.tag = be.saveWithFullMetadata(lv.registryAccess());
        m.owner = s.owner.toString();
        var rec = ShopRegistry.get(server).recs.get(lv.dimension().location() + "|" + from.asLong());
        if (rec != null) m.owner = rec.owner.toString();
        m.born = lv.getGameTime();
        moves.list.add(m);
        moves.write(server);                    // on disk before a block changes
        if (!OilFlat.move(lv, from, lv.getBlockState(from), to)) {
            moves.list.remove(m);
            moves.write(server);
            return false;
        }
        grass(lv, s.plot, from);
        s.pumpjacks.remove(from.asLong());
        s.pumpjacks.add(to.asLong());
        OilSites.get(server).setDirty();
        IndComplex.LOG.info("pumps {}: moved {} to {}", s.plot, from.toShortString(), to.toShortString());
        return true;
    }

    /** The ground that lay under the skid is the field's own again. */
    private static void grass(ServerLevel lv, String plot, BlockPos from) {
        for (BlockPos q : PumpLayout.cells(from))
            if (q.getY() == from.getY() && lv.getBlockState(q).isAir() && lv.getBlockState(q.below()).is(Blocks.DIRT))
                lv.setBlock(q.below(), OilFlat.top(lv.getServer(), plot), FLAGS);
    }

    /** A move that was under way when the server stopped: exactly one pumpjack must stand, with what it held. */
    static boolean repair(MinecraftServer server, ServerLevel lv, Moves moves, Move m) {
        BlockPos from = BlockPos.of(m.from), to = BlockPos.of(m.to);
        if (!PumpLayout.ready(lv, from.getX(), from.getZ()) | !PumpLayout.ready(lv, to.getX(), to.getZ())) return false;
        OilPlots.Plot at = OilPlots.at(to.getX(), to.getZ());
        if (at == null || !OilSites.get(server).sites.containsKey(at.id())) {   // the plot was sold since: nothing is brought back
            moves.list.remove(m);
            moves.setDirty();
            return true;
        }
        var block = Oil.PUMPJACK.get();
        BlockState st = block.defaultBlockState().setValue(MultiblockControllerBlock.FACING, Direction.SOUTH);
        boolean atFrom = lv.getBlockState(from).is(block), atTo = lv.getBlockState(to).is(block);
        BlockPos stands = to;
        if (atFrom && atTo) {
            Set<BlockPos> keep = new HashSet<>(PumpLayout.cells(to));
            lv.removeBlockEntity(from);
            if (!keep.contains(from)) lv.setBlock(from, Blocks.AIR.defaultBlockState(), FLAGS);
            ShopRegistry.removed(lv, from);
        } else if (atFrom) {
            if (!OilFlat.move(lv, from, lv.getBlockState(from), to)) stands = from;
        } else if (!atTo) {
            stands = PumpLayout.clear(lv, new OilPlots.Rect(to.getX() - 16, to.getZ() - 16, to.getX() + 16, to.getZ() + 16), to, Set.of()) ? to : from;
            lv.setBlock(stands, st, 3);
            block.setPlacedBy(lv, stands, st, null, new ItemStack(block));
            if (lv.getBlockEntity(stands) instanceof MultiblockBlockEntity now) {
                now.loadWithComponents(m.tag, lv.registryAccess());
                now.sync();
            }
        }
        if (!stands.equals(from)) {             // record and parts left behind at the old place
            ShopRegistry.removed(lv, from);
            for (BlockPos q : PumpLayout.cells(from))
                if (lv.getBlockEntity(q) instanceof MachinePartBlockEntity p && from.equals(p.controller())) {
                    lv.removeBlockEntity(q);
                    lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
                }
        }
        boolean whole = true;                   // a footprint over two chunks of which only one was saved
        for (BlockPos q : PumpLayout.cells(stands)) whole &= !lv.getBlockState(q).isAir();
        if (!whole) block.setPlacedBy(lv, stands, lv.getBlockState(stands), null, new ItemStack(block));
        var rec = ShopRegistry.get(server).recs.get(lv.dimension().location() + "|" + stands.asLong());
        if (rec == null) ShopRegistry.owner(lv, stands, java.util.UUID.fromString(m.owner));
        OilPlots.Plot plot = OilPlots.at(to.getX(), to.getZ());
        RefinerySite s = plot == null ? null : OilSites.get(server).sites.get(plot.id());
        if (s != null) {
            if (!stands.equals(from)) { s.pumpjacks.remove(m.from); grass(lv, s.plot, from); }
            else s.pumpjacks.remove(m.to);
            s.pumpjacks.add(stands.asLong());
            OilSites.get(server).setDirty();
        }
        m.old = false;
        m.saves = 0;
        m.born = lv.getGameTime();
        moves.setDirty();
        IndComplex.LOG.info("pumps: checked the move {} to {}: stands at {}", from.toShortString(), to.toShortString(), stands.toShortString());
        return true;
    }

    /** A pumpjack was taken down: its move must never bring it back. */
    static void removed(ServerLevel lv, BlockPos pos) {
        Moves moves = Moves.get(lv.getServer());
        if (moves.list.removeIf(m -> m.to == pos.asLong() || m.from == pos.asLong())) moves.write(lv.getServer());
    }

    /** A pumpjack was set down here or carried off by someone else: an older move must not remove it, or bring a second one back. */
    public static void changed(ServerLevel lv, BlockPos from, BlockPos to) {
        Moves moves = Moves.get(lv.getServer());
        long a = from.asLong(), b = to.asLong();
        if (moves.list.removeIf(m -> (m.from == a || m.to == a) && !(m.from == a && m.to == b))) moves.write(lv.getServer());
    }

    /** Chunks are saved after this event: a move is forgotten at the second save after it. */
    static void saved(LevelEvent.Save e) {
        if (!(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld()) return;
        Moves moves = Moves.get(lv.getServer());
        if (moves.list.isEmpty()) return;
        long now = lv.getGameTime();
        moves.list.removeIf(m -> !m.old && ++m.saves >= 2 && now - m.born >= 600);
        moves.setDirty();
    }

    static final class Move {
        long from, to, born;
        int saves;
        String owner;
        CompoundTag tag;
        /** read from disk: a move of an earlier run */
        boolean old;
    }

    static final class Moves extends SavedData {
        final List<Move> list = new ArrayList<>();

        static Moves get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Moves::new, Moves::load), "indc_pumpmoves");
        }

        void write(MinecraftServer s) {
            setDirty();
            java.io.File dir = s.getWorldPath(LevelResource.ROOT).resolve("data").toFile();
            dir.mkdirs();
            save(new java.io.File(dir, "indc_pumpmoves.dat"), s.registryAccess());
        }

        static Moves load(CompoundTag t, HolderLookup.Provider reg) {
            Moves d = new Moves();
            for (Tag x : t.getList("moves", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                Move m = new Move();
                m.from = c.getLong("from"); m.to = c.getLong("to"); m.born = c.getLong("born");
                m.owner = c.getString("owner"); m.tag = c.getCompound("tag"); m.old = true;
                d.list.add(m);
            }
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Move m : list) {
                CompoundTag c = new CompoundTag();
                c.putLong("from", m.from); c.putLong("to", m.to); c.putLong("born", m.born);
                c.putString("owner", m.owner); c.put("tag", m.tag);
                l.add(c);
            }
            t.put("moves", l);
            return t;
        }
    }
}
