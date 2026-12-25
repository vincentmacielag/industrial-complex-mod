/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.ListPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Land made again by the "fresh land" update day: what the world generator put there may be cleared by a road, mine or town that
 * has to stand on it. "Generated" is proven by the game's structure data (the block is the one the structure's template has at that
 * very spot), or it is a forest rock, or a mineshaft / dungeon chest or spawner nobody has opened. Nothing inside an owned claim and
 * nothing somebody filled ever counts. On worlds without the reset this is always false.
 */
public final class Fresh {
    private Fresh() {}

    /** template blocks of a piece by block kind */
    private static final Map<String, Set<Long>> SPOTS = new HashMap<>();
    private static final Set<BoundingBox> WIPED = new HashSet<>();

    public static void forget() { SPOTS.clear(); WIPED.clear(); }

    public static boolean generated(ServerLevel lv, BlockPos p, BlockState s) {
        if (lv.dimension() != Level.OVERWORLD || !FreshLand.isFresh(p.getX(), p.getZ()) || s.isAir()) return false;
        return proven(lv, p, s) && !owned(lv, p);
    }

    private static boolean proven(ServerLevel lv, BlockPos p, BlockState s) {
        if (s.hasBlockEntity()) {
            BlockEntity be = lv.getBlockEntity(p);
            if (be instanceof RandomizableContainer r && r.getLootTable() != null || s.is(Blocks.SPAWNER)) return true;
            if (be instanceof Container c && !c.isEmpty()) return false;
        }
        if (Natural.rock(s) && (Natural.boulder(lv, p.immutable()) || rockPile(lv, p) || dungeon(lv, p))) return true;
        return !pieces(lv, p, s).isEmpty();
    }

    /** The walls of a dungeon: its spawner still stands a few blocks away, in a chunk nobody has spent a minute in. */
    private static boolean dungeon(ServerLevel lv, BlockPos p) {
        if (lv.getChunk(p.getX() >> 4, p.getZ() >> 4).getInhabitedTime() >= 1200) return false;
        for (int cx = (p.getX() - 7) >> 4; cx <= (p.getX() + 7) >> 4; cx++) for (int cz = (p.getZ() - 7) >> 4; cz <= (p.getZ() + 7) >> 4; cz++)
            for (BlockPos q : lv.getChunk(cx, cz).getBlockEntitiesPos())
                if (Math.abs(q.getX() - p.getX()) <= 7 && Math.abs(q.getZ() - p.getZ()) <= 7 && Math.abs(q.getY() - p.getY()) <= 6 && lv.getBlockState(q).is(Blocks.SPAWNER)) return true;
        return false;
    }

    /** Forest rocks that grew into each other are too big for the boulder test: more than one layer high, only land and rock within
     *  two blocks, in a chunk nobody has spent a minute in. A road or floor is one layer. */
    private static boolean rockPile(ServerLevel lv, BlockPos p) {
        if (lv.getChunk(p.getX() >> 4, p.getZ() >> 4).getInhabitedTime() >= 1200) return false;
        boolean high = false;
        for (BlockPos n : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 2, 2))) {
            BlockState s = lv.getBlockState(n);
            if (!s.isAir() && !Natural.natural(s) && !Natural.rock(s)) return false;
            if (n.getY() != p.getY() && Math.abs(n.getX() - p.getX()) <= 1 && Math.abs(n.getZ() - p.getZ()) <= 1 && Math.abs(n.getY() - p.getY()) == 1 && Natural.rock(s)) high = true;
        }
        return high;
    }

    /** Takes down, whole, every generated building that has a block in this rectangle, and loose forest rocks and unopened loot in it. */
    public static int clear(ServerLevel lv, int x0, int z0, int x1, int z1) {
        if (lv.dimension() != Level.OVERWORLD || !FreshLand.any()) return 0;
        int n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (!FreshLand.isFresh(x, z)) continue;
            lv.getChunk(x >> 4, z >> 4);
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, floor = Math.max(lv.getMinBuildHeight(), lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 24);
            for (int y = top; y >= floor; y--) {
                BlockState s = lv.getBlockState(m.set(x, y, z));
                if (s.isAir() || Natural.natural(s) && !s.is(BlockTags.LOGS) || !generated(lv, m, s)) continue;
                List<StructurePiece> in = pieces(lv, m, s);
                if (in.stream().anyMatch(Fresh::street)) {   // a village street is part of the ground: it turns back into what lies under it
                    BlockState under = lv.getBlockState(m.below());
                    lv.setBlock(m.immutable(), Natural.natural(under) && under.canOcclude() ? under : Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); n++;
                    continue;
                }
                for (StructurePiece pc : in) n += wipe(lv, pc);
                if (in.isEmpty()) { remove(lv, m.immutable()); n++; }
            }
        }
        return n;
    }

    private static boolean street(StructurePiece pc) {
        return pc instanceof PoolElementStructurePiece j && j.getElement() instanceof SinglePoolElement e && e.getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING;
    }

    private static int wipe(ServerLevel lv, StructurePiece pc) {
        BoundingBox b = pc.getBoundingBox();
        if (!WIPED.add(b)) return 0;
        int n = 0;
        // twice from the top down: what hangs on a wall goes with the first pass, what was missed with the second
        for (int y = b.maxY(); y >= b.minY(); y--) for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
            BlockPos p = new BlockPos(x, y, z);
            lv.getChunk(x >> 4, z >> 4);
            BlockState s = lv.getBlockState(p);
            if (s.isAir() || Natural.natural(s) && !s.is(BlockTags.LOGS) || !generated(lv, p, s)) continue;
            remove(lv, p); n++;
        }
        return n;
    }

    /** No drops, no spilled loot, no chain of neighbour updates. */
    private static void remove(ServerLevel lv, BlockPos p) {
        lv.getBlockEntity(p);   // one still waiting from world generation is only found once it is read
        lv.removeBlockEntity(p);
        lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static boolean owned(ServerLevel lv, BlockPos p) {
        PropertyData pd = PropertyData.get(lv);
        for (List<Claim> l : List.of(pd.deeds, pd.exts, List.copyOf(pd.lots.values())))
            for (Claim c : l) if (c.owner != null && c.contains(p.getX(), p.getZ())) return true;
        return false;
    }

    /** The pieces of generated structures that put this kind of block on this spot. */
    private static List<StructurePiece> pieces(ServerLevel lv, BlockPos p, BlockState s) {
        List<StructurePiece> out = new ArrayList<>();
        var sm = lv.structureManager();
        for (var e : sm.getAllStructuresAt(p).entrySet())
            sm.fillStartsForStructure(e.getKey(), e.getValue(), start -> {
                for (StructurePiece pc : start.getPieces()) {
                    BoundingBox b = pc.getBoundingBox();
                    // a street lies on the land: only its ground plan is the structure's
                    boolean at = street(pc) ? p.getX() >= b.minX() && p.getX() <= b.maxX() && p.getZ() >= b.minZ() && p.getZ() <= b.maxZ() : b.isInside(p);
                    if (at && has(lv, pc, p, s)) out.add(pc);
                }
            });
        return out;
    }

    private static boolean has(ServerLevel lv, StructurePiece pc, BlockPos p, BlockState s) {
        if (pc instanceof PoolElementStructurePiece j)
            return has(lv, j.getElement(), j.getPosition(), new StructurePlaceSettings().setRotation(j.getRotation()), pc.getBoundingBox(), p, s);
        if (pc instanceof TemplateStructurePiece t) return in(t.template(), t.templatePosition(), t.placeSettings(), pc.getBoundingBox(), p, s.getBlock());
        if (pc.getClass().getName().contains("MineshaftPieces")) {
            String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            return id.endsWith("planks") || id.endsWith("fence") || id.endsWith("log") || id.endsWith("rail") || id.endsWith("torch") || id.equals("cobweb") || id.equals("chain");
        }
        return false;
    }

    private static boolean has(ServerLevel lv, StructurePoolElement el, BlockPos at, StructurePlaceSettings set, BoundingBox box, BlockPos p, BlockState s) {
        if (el instanceof ListPoolElement) {
            for (Object o : (List<?>) field(ListPoolElement.class, el, "elements")) if (has(lv, (StructurePoolElement) o, at, set, box, p, s)) return true;
            return false;
        }
        Block b = s.getBlock();
        if (el instanceof FeaturePoolElement) return b == Blocks.HAY_BLOCK || b == Blocks.PUMPKIN || b == Blocks.MELON;
        if (!(el instanceof SinglePoolElement)) return false;
        // a street lies on the land, so its height is not the template's
        if (el.getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) return b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || s.is(BlockTags.PLANKS) || b == Blocks.COBBLESTONE || b == Blocks.SMOOTH_SANDSTONE || b == Blocks.TERRACOTTA;
        var either = (com.mojang.datafixers.util.Either<?, ?>) field(SinglePoolElement.class, el, "template");
        StructureTemplate t = either.map(l -> lv.getStructureManager().getOrCreate((net.minecraft.resources.ResourceLocation) l), r -> (StructureTemplate) r);
        return in(t, at, set, box, p, b);
    }

    private static boolean in(StructureTemplate t, BlockPos at, StructurePlaceSettings set, BoundingBox box, BlockPos p, Block b) {
        // the village processors turn some cobblestone and bricks mossy or cracked, and fill farms with other crops
        Block plain = b == Blocks.MOSSY_COBBLESTONE ? Blocks.COBBLESTONE : b == Blocks.MOSSY_STONE_BRICKS || b == Blocks.CRACKED_STONE_BRICKS ? Blocks.STONE_BRICKS : b;
        for (Block k : new Block[]{b, plain, Blocks.JIGSAW}) {
            Set<Long> spots = SPOTS.computeIfAbsent(box + " " + BuiltInRegistries.BLOCK.getKey(k), key -> {
                Set<Long> out = new HashSet<>();
                for (var i : t.filterBlocks(at, set, k)) out.add(i.pos().asLong());
                return out;
            });
            if (spots.contains(p.asLong())) return true;
        }
        return false;
    }

    private static Object field(Class<?> c, Object o, String name) {
        try {
            var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o);
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(name, ex); }
    }
}
