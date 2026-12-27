/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.landsale;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public final class ChunkLook {
    private ChunkLook() {}
    /** waiting = some saved chunks are still being read: ask again in a moment. */
    public record Look(boolean waiting, List<BlockPos> hits) {}
    private record Read(CompletableFuture<Optional<CompoundTag>> file, long at) {}
    private static final Map<Long, Read> READS = new HashMap<>();
    private static final long KEEP = 200;

    static void clear() { READS.clear(); }

    /** For buying: every machine of this mod, chests and the like (also empty ones), signs and anything holding items. */
    public static Look forSale(ServerLevel ow, Area a, Predicate<BlockPos> skip, boolean wait) { return look(ow, a, skip, true, wait); }
    /** For selling: only what has items in it. */
    public static Look stocked(ServerLevel ow, Area a) { return look(ow, a, q -> false, false, false); }

    private static Look look(ServerLevel ow, Area a, Predicate<BlockPos> skip, boolean placed, boolean wait) {
        List<BlockPos> hits = new ArrayList<>();
        boolean waiting = false;
        long now = ow.getGameTime();
        READS.values().removeIf(r -> now - r.at > KEEP || now < r.at);
        for (int cx = a.x0() >> 4; cx <= a.x1() >> 4; cx++)
            for (int cz = a.z0() >> 4; cz <= a.z1() >> 4; cz++) {
                var chunk = ow.getChunkSource().getChunkNow(cx, cz);
                if (chunk != null) {
                    for (BlockPos q : chunk.getBlockEntitiesPos()) {
                        if (!inside(a, q.getX(), q.getZ()) || skip.test(q)) continue;
                        var be = chunk.getBlockEntity(q);
                        if (be == null) continue;
                        CompoundTag tag = be.saveWithId(ow.registryAccess());
                        if (placed && !tag.getString("id").startsWith("indcomplex:")) {
                            int surf = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q.getX() & 15, q.getZ() & 15);
                            if (q.getY() < surf - 10) continue;   // ignore deep underground vanilla caves/mineshafts/trial chambers
                        }
                        if (counts(tag, placed)) hits.add(q.immutable());
                    }
                    continue;
                }
                long key = ChunkPos.asLong(cx, cz);
                int x = cx, z = cz;
                Read r = READS.computeIfAbsent(key, k -> new Read(ow.getChunkSource().chunkMap.read(new ChunkPos(x, z)), now));
                if (wait) r.file.join();
                if (!r.file.isDone()) { waiting = true; continue; }
                if (r.file.isCompletedExceptionally()) { READS.remove(key); waiting = true; continue; }
                Optional<CompoundTag> saved = r.file.join();
                if (saved.isEmpty()) continue;
                for (Tag t : saved.get().getList("block_entities", Tag.TAG_COMPOUND)) {
                    CompoundTag be = (CompoundTag) t;
                    BlockPos q = new BlockPos(be.getInt("x"), be.getInt("y"), be.getInt("z"));
                    if (placed && !be.getString("id").startsWith("indcomplex:") && q.getY() < 44) continue;
                    if (inside(a, q.getX(), q.getZ()) && !skip.test(q) && counts(be, placed)) hits.add(q);
                }
            }
        return new Look(waiting, hits);
    }

    /** True when part of this land was never generated in full: what will stand there is only known once somebody goes. After a finished look. */
    static boolean unseen(ServerLevel ow, Area a) {
        for (int cx = a.x0() >> 4; cx <= a.x1() >> 4; cx++)
            for (int cz = a.z0() >> 4; cz <= a.z1() >> 4; cz++) {
                Read r = READS.get(ChunkPos.asLong(cx, cz));
                if (ow.getChunkSource().getChunkNow(cx, cz) != null || r == null || !r.file.isDone() || r.file.isCompletedExceptionally()) continue;
                Optional<CompoundTag> saved = r.file.join();
                if (saved.isEmpty() || !saved.get().getString("Status").endsWith("full")) return true;
            }
        return false;
    }

    private static boolean inside(Area a, int x, int z) { return x >= a.x0() && x <= a.x1() && z >= a.z0() && z <= a.z1(); }

    private static boolean counts(CompoundTag be, boolean placed) {
        if (be.contains("LootTable")) return false;   // a chest of the world nobody has opened
        if (hasItems(be, 0)) return true;
        if (!placed) return false;
        String id = be.getString("id");
        return id.startsWith("indcomplex:") || id.endsWith("chest") || id.endsWith("barrel") || id.endsWith("furnace") || id.endsWith("smoker")
                || id.endsWith("shulker_box") || id.endsWith("hopper") || id.endsWith("dispenser") || id.endsWith("dropper") || id.endsWith("brewing_stand") || id.endsWith("sign");
    }

    private static boolean hasItems(CompoundTag t, int depth) {
        for (String k : t.getAllKeys()) {
            Tag v = t.get(k);
            if (k.equals("Items") && v instanceof ListTag l && !l.isEmpty()) return true;
            if (depth < 3 && v instanceof CompoundTag c && hasItems(c, depth + 1)) return true;
        }
        return false;
    }
}
