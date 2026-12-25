/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.IndComplex;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * /indcmap starts x0 z0 x1 z1: every random structure the generator will put into a region, without generating land. Each chunk gets a
 * throw-away ProtoChunk that only the generator's own createStructures step runs on; it is never added to the world or saved.
 * One JSON line per structure in world/indc_starts.jsonl.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class StructureScan {
    private StructureScan() {}
    /** a structure reaches at most this many chunks from the chunk it starts in */
    private static final int REACH = 10;
    private static final long SLICE = 25_000_000L;

    private static BufferedWriter out;
    private static Path file;
    private static BoundingBox region;
    private static int cx0, cx1, cz1, cx, cz, found, chunks;

    /** null = started, else why not */
    static String start(MinecraftServer sv, int x0, int z0, int x1, int z1) {
        if (out != null) return "a scan is already running";
        if (!sv.getWorldData().worldGenOptions().generateStructures()) return "this world generates no structures";
        region = new BoundingBox(Math.min(x0, x1), -2048, Math.min(z0, z1), Math.max(x0, x1), 2048, Math.max(z0, z1));
        cx0 = (region.minX() >> 4) - REACH; cx1 = (region.maxX() >> 4) + REACH; cz1 = (region.maxZ() >> 4) + REACH;
        cx = cx0; cz = (region.minZ() >> 4) - REACH; found = 0; chunks = 0;
        file = sv.getWorldPath(LevelResource.ROOT).resolve("indc_starts.jsonl").normalize();
        try { out = Files.newBufferedWriter(file, StandardCharsets.UTF_8); } catch (IOException ex) { return "cannot write " + file + ": " + ex; }
        IndComplex.LOG.info("[indcmap] starts: looking at {} chunks", (long) (cx1 - cx0 + 1) * (cz1 - cz + 1));
        return null;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (out == null) return;
        ServerLevel lv = e.getServer().overworld();
        long t0 = System.nanoTime();
        try {
            while (cz <= cz1 && System.nanoTime() - t0 < SLICE) {
                chunk(lv, new ChunkPos(cx, cz));
                if (++cx > cx1) { cx = cx0; cz++; }
            }
            out.flush();
            if (cz > cz1) {
                IndComplex.LOG.info("[indcmap] starts finished: {} structures, {} chunks looked at -> {}", found, chunks, file);
                close();
            }
        } catch (Exception ex) {
            IndComplex.LOG.error("[indcmap] starts failed at chunk {} {}: the file is incomplete", cx, cz, ex);
            close();
        }
    }

    private static void chunk(ServerLevel lv, ChunkPos p) throws IOException {
        var access = lv.registryAccess();
        ProtoChunk c = new ProtoChunk(p, UpgradeData.EMPTY, lv, access.registryOrThrow(Registries.BIOME), null);
        lv.getChunkSource().getGenerator().createStructures(access, lv.getChunkSource().getGeneratorState(), lv.structureManager(), c, lv.getStructureManager());
        chunks++;
        for (var en : c.getAllStarts().entrySet()) {
            StructureStart s = en.getValue();
            if (!s.isValid() || !s.getBoundingBox().intersects(region)) continue;
            StringBuilder b = new StringBuilder("{\"id\":\"").append(access.registryOrThrow(Registries.STRUCTURE).getKey(en.getKey()))
                    .append("\",\"chunk\":[").append(p.x).append(',').append(p.z).append("],\"box\":").append(box(s.getBoundingBox())).append(",\"pieces\":[");
            int n = 0;
            for (StructurePiece piece : s.getPieces()) b.append(n++ > 0 ? "," : "").append(box(piece.getBoundingBox()));
            out.write(b.append("]}\n").toString());
            found++;
        }
    }

    private static String box(BoundingBox b) { return "[" + b.minX() + "," + b.minY() + "," + b.minZ() + "," + b.maxX() + "," + b.maxY() + "," + b.maxZ() + "]"; }

    private static void close() {
        try { if (out != null) out.close(); } catch (IOException ignored) { }
        out = null;
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent e) { close(); }
}
