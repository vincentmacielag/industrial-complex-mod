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
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.KeepOut;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.BuildSlices;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.Set;
import java.util.TreeSet;

public final class SpawnSites {
    private SpawnSites() {}

    private static final String FILE = "/data/indcomplex/spawnsites/patch.txt";
    /** {id, old x, old z, new x, new z}; the new spots are clear of every planned line and place (checked). */
    private record Move(String id, int ox, int oz, int x, int z) {}
    private static final Move[] MOVES = {new Move("steel_mill", -45, 206, -174, 352), new Move("scrapyard", -48, 188, -72, 449)};
    private static final AABB OLD = new AABB(-100, 50, 150, 8, 140, 251);
    private static final Set<String> STAFF = Set.of("keystone_steel", "rustys_salvage");

    private static FitBuild.Patch patch;
    private static BlockState[] states;
    private static int cursor, pause, column;
    private static boolean building, looked, unloaded;
    private static final Set<String> told = new java.util.HashSet<>();

    static final class Data extends SavedData {
        final Set<String> done = new TreeSet<>();
        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new Factory<>(Data::new, (t, p) -> {
                Data d = new Data();
                d.done.addAll(t.getCompound("done").getAllKeys());
                return d;
            }, null), "indc_spawnsites");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            CompoundTag c = new CompoundTag();
            for (String id : done) c.putBoolean(id, true);
            t.put("done", c);
            return t;
        }
        void mark(String s) { done.add(s); setDirty(); }
    }

    public static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> {
            states = null; cursor = pause = column = 0; building = looked = unloaded = false;
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {   // read before anybody plays
            ServerLevel ow = e.getServer().overworld();
            if (!Lanes.on("spawnsites") || !NationMap.mapMode || Data.get(ow).done.contains("cleared")) return;
            patch = FitBuild.read(FILE);
            states = patch.states().stream().map(s -> FitBuild.parse(ow, s)).toArray(BlockState[]::new);
        });
        Checks.add("spawnsites", SpawnSites::check);
    }

    private static boolean at(WorldData w, String id, int x, int z) {
        return w.structures.stream().anyMatch(e -> e.id().equals(id) && Math.abs(e.x() - x) < 4 && Math.abs(e.z() - z) < 4);
    }

    private static void tick(MinecraftServer server) {
        if (!Lanes.on("spawnsites") || !NationMap.mapMode || server.getTickCount() < 200 || building || BuildSlices.busy()) return;
        if (pause > 0) { pause--; return; }
        ServerLevel ow = server.overworld();
        try {
            Data d = Data.get(ow);
            if (d.done.contains("all")) { pause = 72000; return; }
            WorldData w = WorldData.get(ow);
            if (!d.done.contains("started")) {
                // only the world that has this very mistake
                if (!at(w, "steel_mill", -45, 206) || !at(w, "scrapyard", -48, 188)) { pause = 72000; return; }
                d.mark("started");
            }
            if (!d.done.contains("cleared")) clear(ow, d);
            else build(ow, d, w);
        } catch (Exception ex) { IndComplex.LOG.error("spawnsites: the move failed", ex); building = false; pause = 1200; }
    }

    /** One piece a tick; the old pair counts as cleared when a whole pass met no unloaded chunk. */
    private static void clear(ServerLevel ow, Data d) {
        if (patch == null) patch = FitBuild.read(FILE);
        if (states == null) states = patch.states().stream().map(s -> FitBuild.parse(ow, s)).toArray(BlockState[]::new);
        long end = System.nanoTime() + FitBuild.BUDGET_NS;
        while (cursor < patch.pieces().size() && System.nanoTime() < end) {
            FitBuild.Piece p = patch.pieces().get(cursor++);
            String key = p.id().replace(' ', '_');
            if (d.done.contains(key)) continue;
            FitBuild.Result res = FitBuild.apply(ow, p, states);
            if (res == FitBuild.Result.UNLOADED) { unloaded = true; continue; }
            if (res == FitBuild.Result.DONE || res == FitBuild.Result.ALREADY) {
                d.mark(key);
                if (res == FitBuild.Result.DONE) { IndComplex.LOG.info("spawnsites: cleared {}", p.id()); return; }
            } else if (told.add(p.id())) IndComplex.LOG.info("spawnsites: {} left as it is ({})", p.id(), res);
        }
        if (cursor < patch.pieces().size()) return;
        cursor = 0;
        boolean waiting = unloaded;
        unloaded = false;
        if (waiting || !loaded(ow, OLD)) { pause = 200; return; }
        var staff = ow.getEntitiesOfClass(IndustrialNpc.class, OLD, n -> STAFF.contains(n.company()) && n.owner() == null);
        staff.forEach(net.minecraft.world.entity.Entity::discard);
        d.mark("cleared");
        IndComplex.LOG.info("spawnsites: the old spot is clear, {} of their people left", staff.size());
    }

    private static boolean loaded(ServerLevel ow, AABB b) {
        for (int cx = (int) b.minX >> 4; cx <= (int) b.maxX >> 4; cx++)
            for (int cz = (int) b.minZ >> 4; cz <= (int) b.maxZ >> 4; cz++)
                if (ow.getChunkSource().getChunkNow(cx, cz) == null || !ow.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    private static BoundingBox ground(Move m) {
        Sites.Site s = Sites.get(m.id());
        int x0 = m.x() - s.sx() / 2 - 2, z0 = m.z() - s.sz() / 2 - 2;
        return new BoundingBox(x0, -64, z0, x0 + s.sx() + 3, 319, z0 + s.sz() + 3);
    }

    private static void build(ServerLevel ow, Data d, WorldData w) {
        for (Move m : MOVES) {
            if (d.done.contains("built_" + m.id())) continue;
            BoundingBox b = ground(m);
            if (!loaded(ow, new AABB(b.minX(), 0, b.minZ(), b.maxX(), 1, b.maxZ()))) { pause = 100; return; }
            // a stop in the middle of a build leaves our own blocks there: then it is simply built again
            if (!d.done.contains("placing_" + m.id())) {
                if (!looked) {
                    if (PlayerThings.find(ow, b).land() || Hooks.claimed.test(b)) { refuse(m, "a claim"); return; }
                    looked = true; column = 0;
                }
                PlayerThings things = PlayerThings.find(ow, b);
                int wide = b.getXSpan(), total = wide * b.getZSpan();
                long end = System.nanoTime() + 4_000_000L;
                while (column < total) {
                    int x = b.minX() + column % wide, z = b.minZ() + column / wide;
                    BlockPos top = new BlockPos(x, ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                    if (!PlayerThings.natural(ow.getBlockState(top)) || things.keeps(top)) { refuse(m, ow.getBlockState(top).getBlock() + " at " + top.toShortString()); return; }
                    column++;
                    if ((column & 31) == 0 && System.nanoTime() > end) return;
                }
                looked = false;
                d.mark("placing_" + m.id());
            }
            building = true;
            Sites.placeSliced(ow, Sites.get(m.id()), m.x(), m.z(), Rotation.NONE, ow.getSeed() + m.id().hashCode(), null, centre -> {
                building = false;
                if (centre == null) { IndComplex.LOG.error("spawnsites: {} could not be recorded", m.id()); pause = 1200; return; }
                w.structures.removeIf(e -> e.id().equals(m.id()) && Math.abs(e.x() - m.ox()) < 4 && Math.abs(e.z() - m.oz()) < 4);
                w.add(new WorldData.Entry(m.id(), Sites.get(m.id()).name(), m.x(), m.z()));
                w.setDirty();
                d.mark("built_" + m.id());
                IndComplex.LOG.info("spawnsites: {} now stands at {}", m.id(), centre.toShortString());
            });
            return;
        }
        d.mark("all");
        IndComplex.LOG.info("spawnsites: every piece is done");
    }

    private static void refuse(Move m, String why) {
        looked = false;
        pause = 6000;
        if (told.add(m.id())) IndComplex.LOG.warn("spawnsites: {} not built at {} {}: {} stands there", m.id(), m.x(), m.z(), why);
    }

    // ---------------------------------------------------------------- /indc check spawnsites

    private static void check(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        FitBuild.Patch p = FitBuild.read(FILE);
        r.check("the clearing list is read (" + p.pieces().size() + " pieces)", !p.pieces().isEmpty());
        r.check("every block in it exists", p.states().stream().allMatch(s -> FitBuild.parse(ow, s) != null));
        for (Move m : MOVES) {
            BoundingBox b = ground(m);
            r.check(m.id() + ": the new spot is off every road and line", !NationMap.mapMode || !KeepOut.onRoad(b.minX(), b.minZ(), b.maxX(), b.maxZ()));
        }
        Data d = Data.get(ow);
        if (!d.done.contains("started")) { r.check("this world never had the pair: nothing to do", true); r.done(); return; }
        WorldData w = WorldData.get(ow);
        r.check("the move is finished " + d.done.stream().filter(s -> !s.startsWith("spawn_")).toList(), d.done.contains("all"));
        for (Move m : MOVES) r.check(m.id() + " is recorded at its new spot only", at(w, m.id(), m.x(), m.z()) && !at(w, m.id(), m.ox(), m.oz()));
        ow.getChunk(new BlockPos(-45, 0, 206));
        int solid = 0;
        for (int x = -99; x <= 6; x += 3) for (int z = 165; z <= 246; z += 3) {
            ow.getChunk(x >> 4, z >> 4);
            BlockPos top = new BlockPos(x, ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
            if (!PlayerThings.natural(ow.getBlockState(top))) solid++;
        }
        r.check("the old spot is open ground (" + solid + " built columns sampled)", solid == 0);
        r.done();
    }
}
