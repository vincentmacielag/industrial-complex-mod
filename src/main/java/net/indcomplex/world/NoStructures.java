/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.indcomplex.map.NationMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Keeps random structures off land something of ours is going to stand on (airports; later roads, districts, map sites). Nations preset,
 * overworld only. The generator's list of structure sets is swapped for copies whose placement asks the original one and then, near reserved
 * land only, works out the structure that would start there: it is refused when its own box reaches into the reserve. Chunks that already
 * have a saved start keep it. Locate and exclusion zones still use the original placements.
 */
public final class NoStructures {
    private NoStructures() {}
    /** how far a structure may reach from the chunk it starts in: farther off than this nothing is worked out */
    private static final int REACH = 128;
    /** left alone: they lie deep or in the sea. Of the mineshafts only the mesa one (it stands in the open) is held off. */
    private static final Set<String> LEFT = Set.of("minecraft:strongholds", "minecraft:ancient_cities", "minecraft:trial_chambers",
            "minecraft:buried_treasures", "minecraft:ocean_ruins", "minecraft:shipwrecks", "minecraft:ocean_monuments");
    private static final String MINESHAFTS = "minecraft:mineshafts", MESA = "minecraft:mineshaft_mesa";

    private static final List<Supplier<List<int[]>>> SOURCES = new ArrayList<>();
    private static volatile int[][] boxes = new int[0][];
    private static volatile int version;

    /** areas {x0, z0, x1, z1} in blocks that structures must not reach into; call changed() when what the supplier gives has changed */
    public static synchronized void reserve(Supplier<List<int[]>> area) { SOURCES.add(area); }

    public static synchronized void changed() {
        List<int[]> out = new ArrayList<>();
        for (var s : SOURCES) out.addAll(s.get());
        boxes = out.toArray(new int[0][]);
        version++;
    }

    private static boolean touches(int[][] r, int x0, int z0, int x1, int z1) {
        for (int[] b : r) if (x1 >= b[0] && x0 <= b[2] && z1 >= b[1] && z0 <= b[3]) return true;
        return false;
    }

    /** call when the overworld is loaded, before its first chunk is generated */
    public static void install(ServerLevel lv) {
        if (lv.dimension() != Level.OVERWORLD || !NationMap.active(lv)) return;
        try {
            ChunkGeneratorStructureState state = lv.getChunkSource().getGeneratorState();
            state.ensureStructuresGenerated();   // rings and the locate table are made from the original sets
            var ids = lv.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
            List<Holder<StructureSet>> out = new ArrayList<>();
            int held = 0;
            for (Holder<StructureSet> h : state.possibleStructureSets()) {
                StructureSet set = h.value();
                ResourceLocation id = h.unwrapKey().map(k -> k.location()).orElseGet(() -> ids.getKey(set));
                String name = String.valueOf(id);
                if (LEFT.contains(name) || !(set.placement() instanceof RandomSpreadStructurePlacement p)) { out.add(h); continue; }
                out.add(Holder.direct(new StructureSet(set.structures(), new Held(p, lv, set.structures(), name.equals(MINESHAFTS)))));
                held++;
            }
            ObfuscationReflectionHelper.setPrivateValue(ChunkGeneratorStructureState.class, state, List.copyOf(out), "possibleStructureSets");
            IndComplex.LOG.info("[nostructures] {} reserved boxes; {} of {} structure sets are held off them", boxes.length, held, out.size());
        } catch (Exception ex) {
            IndComplex.LOG.error("[nostructures] cannot hold structures off reserved land, the game goes on as before: {}", ex.toString());
        }
    }

    /** the original placement, except where the structure starting here would reach into reserved land */
    private static final class Held extends RandomSpreadStructurePlacement {
        private final RandomSpreadStructurePlacement orig;
        private final ServerLevel level;
        private final List<StructureSet.StructureSelectionEntry> entries;
        private final boolean mineshafts;
        /** start chunk -> answer, for the reserve of this version */
        private volatile Map<Long, Boolean> answers = new ConcurrentHashMap<>();
        private volatile int of = -1;
        private boolean failed;

        Held(RandomSpreadStructurePlacement orig, ServerLevel level, List<StructureSet.StructureSelectionEntry> entries, boolean mineshafts) {
            super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1f, 0, Optional.empty(), orig.spacing(), orig.separation(), orig.spreadType());
            this.orig = orig; this.level = level; this.entries = entries; this.mineshafts = mineshafts;
        }

        @Override public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
            if (!orig.isStructureChunk(state, x, z)) return false;
            int v = version;
            int[][] r = boxes;
            if (!touches(r, (x << 4) - REACH, (z << 4) - REACH, (x << 4) + 15 + REACH, (z << 4) + 15 + REACH)
                    && !net.indcomplex.core.KeepOut.onRoad((x << 4) - REACH, (z << 4) - REACH, (x << 4) + 15 + REACH, (z << 4) + 15 + REACH)) return true;
            Map<Long, Boolean> known;
            synchronized (this) {
                if (of != v) { of = v; answers = new ConcurrentHashMap<>(); }
                known = answers;
            }
            long key = ChunkPos.asLong(x, z);
            Boolean a = known.get(key);
            if (a == null) {
                try { a = fits(state, x, z, r); }
                catch (Exception ex) {
                    if (!failed) IndComplex.LOG.error("[nostructures] cannot work out the structure at chunk {} {}, it is left in: {}", x, z, ex.toString());
                    failed = true; a = true;
                }
                known.put(key, a);
            }
            return a;
        }

        /** as ChunkGenerator.createStructures picks it, without writing anything anywhere: does that structure stay clear of the reserve? */
        private boolean fits(ChunkGeneratorStructureState state, int x, int z, int[][] r) {
            List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(entries);
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            random.setLargeFeatureSeed(state.getLevelSeed(), x, z);
            int total = 0;
            for (var e : left) total += e.weight();
            while (!left.isEmpty()) {
                int k = 0;
                if (entries.size() > 1) {
                    int j = random.nextInt(total);
                    for (var e : left) { j -= e.weight(); if (j < 0) break; k++; }
                }
                var entry = left.get(k);
                Structure s = entry.structure().value();
                var gen = level.getChunkSource().getGenerator();
                StructureStart start = s.generate(level.registryAccess(), gen, gen.getBiomeSource(), state.randomState(),
                        level.getServer().getStructureManager(), state.getLevelSeed(), new ChunkPos(x, z), 0, level, s.biomes()::contains);
                if (start.isValid()) {
                    if (mineshafts && !entry.structure().unwrapKey().map(q -> q.location().toString().equals(MESA)).orElse(false)) return true;
                    BoundingBox b = start.getBoundingBox();
                    return !touches(r, b.minX(), b.minZ(), b.maxX(), b.maxZ()) && !net.indcomplex.core.KeepOut.onRoad(b.minX(), b.minZ(), b.maxX(), b.maxZ());
                }
                left.remove(k);
                total -= entry.weight();
            }
            return true;
        }

        @Override public ChunkPos getPotentialStructureChunk(long seed, int x, int z) { return orig.getPotentialStructureChunk(seed, x, z); }
        @Override public BlockPos getLocatePos(ChunkPos p) { return orig.getLocatePos(p); }
    }
}
