/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import java.util.HashMap;
import java.util.Map;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class Litter {
    private Litter() {}
    private static final int TICKS = 200;
    private static final Map<Long, Long> CHUNKS = new HashMap<>();   // overworld chunk -> game time the watch ends
    private static int swept;

    public static void watch(ServerLevel lv, BlockPos p) { if (lv.dimension() == ServerLevel.OVERWORLD) CHUNKS.put(ChunkPos.asLong(p), lv.getGameTime() + TICKS); }
    public static void watch(ServerLevel lv, BoundingBox b) {
        for (int x = b.minX() - 2 >> 4; x <= b.maxX() + 2 >> 4; x++) for (int z = b.minZ() - 2 >> 4; z <= b.maxZ() + 2 >> 4; z++) watch(lv, new BlockPos(x << 4, 0, z << 4));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent ev) {
        if (CHUNKS.isEmpty() || ev.loadedFromDisk() || !(ev.getEntity() instanceof ItemEntity it) || !(ev.getLevel() instanceof ServerLevel lv) || lv.dimension() != ServerLevel.OVERWORLD) return;
        Long until = CHUNKS.get(ChunkPos.asLong(it.blockPosition()));
        if (until == null) return;
        if (until < lv.getGameTime()) { CHUNKS.values().removeIf(t -> t < lv.getGameTime()); return; }
        if (it.getItem().getCount() != 1 || !(it.getItem().getItem() instanceof BlockItem) || it.getOwner() != null || lv.hasNearbyAlivePlayer(it.getX(), it.getY(), it.getZ(), 16)) return;
        ev.setCanceled(true);
        if (++swept % 25 == 1) IndComplex.LOG.info("litter: {} loose pieces of rebuilt buildings swept up so far ({} at {})", swept, it.getItem().getItem(), it.blockPosition().toShortString());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent ev) { CHUNKS.clear(); swept = 0; }
}
