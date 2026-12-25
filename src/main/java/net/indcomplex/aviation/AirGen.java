/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.indcomplex.world.Natural;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The two underground things the world generator builds out of blocks a player could also lay, each told by its own mark: a mineshaft by the
 * piece boxes in the world's structure data, a dungeon by its spawner. A block passes only when it is of that thing's material and inside it;
 * how deep it lies says nothing. Anything in doubt is not passed.
 */
final class AirGen {
    private final ServerLevel lv;
    private final Long2ObjectOpenHashMap<List<BoundingBox>> shafts = new Long2ObjectOpenHashMap<>();
    private final Long2BooleanOpenHashMap rooms = new Long2BooleanOpenHashMap();
    private final Long2ObjectOpenHashMap<List<BoundingBox>> chambers = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Boolean> clumps = new Long2ObjectOpenHashMap<>();

    AirGen(ServerLevel lv) { this.lv = lv; }

    boolean passes(BlockPos p, BlockState s) { return mineshaft(p, s) || dungeon(p, s); }

    /**
     * Only for what lies below the build, which nothing touches: a trial chamber's own blocks inside its piece boxes, and cobblestone that
     * water and lava made. Where the build cuts in, neither passes. Counted for the log.
     */
    boolean untouched(BlockPos p, BlockState s, String airport) {
        if (chamber(p, s)) {
            chamberBlocks++;
            if (s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST) || s.is(Blocks.BARREL) || s.is(Blocks.DISPENSER))
                if (lv.getBlockEntity(p) instanceof RandomizableContainer r && r.getLootTable() == null)
                    IndComplex.LOG.info("[air] {} below the build, left alone: trial chamber {} without loot table at {} {} {}",
                            airport, BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(), p.getX(), p.getY(), p.getZ());
            return true;
        }
        if (s.is(Blocks.COBBLESTONE) && poured(p)) { pouredBlocks++; return true; }
        return false;
    }
    int chamberBlocks, pouredBlocks;
    /** what the airport itself put or joins next to a forest rock: its sale boards and the paving of the road it runs into */
    java.util.function.BiPredicate<BlockState, BlockPos> beside = (s, p) -> false;

    private static final Set<String> CHAMBER = Set.of("ladder", "chain", "decorated_pot", "oak_button", "stone_button", "dispenser", "cobbled_deepslate", "bone_block",
            "vault", "chest", "trial_spawner", "barrel", "mossy_cobblestone", "red_concrete", "white_concrete", "red_glazed_terracotta", "white_stained_glass",
            "black_stained_glass", "flower_pot", "potted_dead_bush", "candle", "red_candle", "red_bed", "green_bed", "blue_bed", "purple_bed", "magenta_bed", "brown_bed",
            "oak_slab", "oak_fence", "oak_pressure_plate", "crafting_table");

    private boolean chamber(BlockPos p, BlockState s) {
        var id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        String n = id.getPath();
        if (!id.getNamespace().equals("minecraft") || !(n.contains("tuff") || n.contains("copper") || CHAMBER.contains(n))) return false;
        long k = ChunkPos.asLong(p);
        List<BoundingBox> l = chambers.get(k);
        if (l == null) {
            l = new ArrayList<>();
            Structure trial = lv.registryAccess().registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.TRIAL_CHAMBERS);
            for (StructureStart st : lv.structureManager().startsForStructure(new ChunkPos(p), x -> x == trial))
                for (StructurePiece pc : st.getPieces()) l.add(pc.getBoundingBox());
            chambers.put(k, l);
        }
        for (BoundingBox b : l) if (b.isInside(p)) return true;
        return false;
    }

    /** a clump of cobblestone in which every block stands against water or lava and both are there: the two met */
    private boolean poured(BlockPos start) {
        Boolean known = clumps.get(start.asLong());
        if (known != null) return known;
        LongArrayList clump = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        clump.add(start.asLong()); seen.add(start.asLong());
        boolean water = false, lava = false, ok = true;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < clump.size() && ok; i++) {
            BlockPos c = BlockPos.of(clump.getLong(i));
            boolean wet = false;
            for (Direction d : Direction.values()) {
                BlockState n = lv.getBlockState(m.setWithOffset(c, d));
                if (n.is(Blocks.WATER)) water = wet = true;
                else if (n.is(Blocks.LAVA)) lava = wet = true;
            }
            ok = wet;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++)
                if (lv.getBlockState(m.setWithOffset(c, dx, dy, dz)).is(Blocks.COBBLESTONE) && seen.add(m.asLong())) clump.add(m.asLong());
            if (clump.size() > 300) ok = false;
        }
        ok &= water && lava;
        for (long k : clump) clumps.put(k, Boolean.valueOf(ok));
        return ok;
    }

    private static boolean plank(BlockState s) { return s.is(Blocks.OAK_PLANKS) || s.is(Blocks.DARK_OAK_PLANKS); }
    private static boolean post(BlockState s) {
        return s.is(Blocks.OAK_FENCE) || s.is(Blocks.DARK_OAK_FENCE) || s.is(Blocks.OAK_LOG) || s.is(Blocks.DARK_OAK_LOG) || s.is(Blocks.CHAIN);
    }
    private static boolean shaftStuff(BlockState s) {
        return plank(s) || post(s) || s.is(Blocks.RAIL) || s.is(Blocks.COBWEB) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SPAWNER);
    }

    private List<BoundingBox> shaftsAt(BlockPos p) {
        long k = ChunkPos.asLong(p);
        List<BoundingBox> l = shafts.get(k);
        if (l == null) {
            l = new ArrayList<>();
            for (StructureStart st : lv.structureManager().startsForStructure(new ChunkPos(p), x -> x instanceof MineshaftStructure))
                for (StructurePiece pc : st.getPieces()) l.add(pc.getBoundingBox());
            shafts.put(k, l);
        }
        return l;
    }

    private boolean mineshaft(BlockPos p, BlockState s) {
        if (!shaftStuff(s)) return false;
        for (BoundingBox b : shaftsAt(p)) {
            if (p.getX() < b.minX() || p.getX() > b.maxX() || p.getZ() < b.minZ() || p.getZ() > b.maxZ()) continue;
            if (p.getY() >= b.minY() && p.getY() <= b.maxY()) return true;
            if (p.getY() == b.minY() - 1 && plank(s)) return true;          // the floor a corridor lays over a gap
            if (post(s) && reaches(p, p.getY() < b.minY() ? b.minY() : b.maxY(), p.getY() < b.minY() ? 1 : -1)) return true;
        }
        return false;
    }

    /** a support pillar below a piece, or the chain that hangs it from above: unbroken up (or down) to the box */
    private boolean reaches(BlockPos p, int edge, int step) {
        if (Math.abs(edge - p.getY()) > 50) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = p.getY() + step; y != edge; y += step) {
            BlockState s = lv.getBlockState(m.set(p.getX(), y, p.getZ()));
            if (!post(s) && !plank(s)) return false;
        }
        return true;
    }

    /** the room of a vanilla dungeon reaches 4 blocks out from its spawner at most, floor one below it, ceiling four above */
    private boolean dungeon(BlockPos p, BlockState s) {
        boolean chest = s.hasBlockEntity() && !s.is(Blocks.SPAWNER);
        if (!chest && !Natural.rock(s) && !s.is(Blocks.SPAWNER)) return false;
        for (int cx = (p.getX() - 4) >> 4; cx <= (p.getX() + 4) >> 4; cx++)
            for (int cz = (p.getZ() - 4) >> 4; cz <= (p.getZ() + 4) >> 4; cz++)
                for (BlockPos q : new ArrayList<>(lv.getChunk(cx, cz).getBlockEntitiesPos())) {
                    int up = p.getY() - q.getY();
                    if (Math.abs(q.getX() - p.getX()) > 4 || Math.abs(q.getZ() - p.getZ()) > 4 || up < -1 || up > 4) continue;
                    if (lv.getBlockState(q).is(Blocks.SPAWNER) && room(q)) return true;
                }
        return false;
    }

    private boolean room(BlockPos c) {
        long k = c.asLong();
        if (rooms.containsKey(k)) return rooms.get(k);
        boolean ok = lookAtRoom(c);
        rooms.put(k, ok);
        return ok;
    }

    /** the spawner is a dungeon's, the floor has mossy cobblestone, and every chest in the room still waits for its loot */
    private boolean lookAtRoom(BlockPos c) {
        if (!(lv.getBlockEntity(c) instanceof SpawnerBlockEntity sp)) return false;
        String mob = sp.saveWithoutMetadata(lv.registryAccess()).getCompound("SpawnData").getCompound("entity").getString("id");
        if (!mob.equals("minecraft:zombie") && !mob.equals("minecraft:skeleton") && !mob.equals("minecraft:spider")) return false;
        boolean mossy = false;
        for (BlockPos n : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, -1, 4)))
            if (lv.getBlockState(n).is(Blocks.MOSSY_COBBLESTONE)) { mossy = true; break; }
        if (!mossy) return false;
        for (BlockPos n : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, 4, 4))) {
            if (n.equals(c) || !lv.getBlockState(n).hasBlockEntity()) continue;
            BlockEntity be = lv.getBlockEntity(n);
            if (be instanceof Container && !(be instanceof RandomizableContainer r && r.getLootTable() != null)) return false;
        }
        return true;
    }
}
