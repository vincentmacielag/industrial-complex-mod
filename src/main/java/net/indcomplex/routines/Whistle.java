/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.indcomplex.world.IndustrialNpc;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Shift whistle at 6:00, 14:00 and 22:00 from every mill, works and factory near a player (audible ~160 blocks). Workers walk to the gate at the whistle. */
public final class Whistle {
    private Whistle() {}
    static long lastKey = -1;
    public static int blown;

    public static void tick(ServerLevel lv) {
        long t = Hours.tod(lv);
        int slot = t < 40 ? 0 : (t >= 8000 && t < 8040) ? 1 : (t >= 16000 && t < 16040) ? 2 : -1;
        if (slot < 0) return;
        long key = (net.indcomplex.core.Days.of(lv)) * 3 + slot;
        if (key == lastKey) return;
        lastKey = key;
        blow(lv, slot == 0 ? "6:00" : slot == 1 ? "14:00" : "22:00");
    }

    public static int blow(ServerLevel lv, String label) {
        Set<Long> done = new HashSet<>();
        int n = 0;
        for (ServerPlayer p : lv.players()) {
            List<Zones.Spot> spots;
            try { spots = Zones.parse(Hooks.findStructures.nearby(lv, p.blockPosition(), 200)); } catch (Exception ex) { continue; }
            for (Zones.Spot s : spots) {
                if (!Zones.industrial(s.name())) continue;
                if (!done.add(BlockPos.asLong(s.x() >> 3, 0, s.z() >> 3))) continue;
                int y = net.indcomplex.core.ChunkGate.hasChunk(lv, s.x() >> 4, s.z() >> 4) ? lv.getHeight(Heightmap.Types.MOTION_BLOCKING, s.x(), s.z()) + 12 : p.getBlockY() + 12;
                lv.playSeededSound(null, s.x() + 0.5, y, s.z() + 0.5, net.indcomplex.routines.Routines.WHISTLE.get(), SoundSource.AMBIENT, 4.0f, 1.0f, lv.random.nextLong());
                net.indcomplex.IndComplex.LOG.info("routines: shift whistle {} at {} ({}, {})", label, s.name(), s.x(), s.z());
                shiftChange(lv, new BlockPos(s.x(), y, s.z()));
                n++; blown++;
            }
        }
        return n;
    }

    static void shiftChange(ServerLevel lv, BlockPos at) {
        for (IndustrialNpc w : lv.getEntitiesOfClass(IndustrialNpc.class, new net.minecraft.world.phys.AABB(at).inflate(70, 80, 70))) {
            if (w.isHired()) continue;
            CompoundTag pd = w.getPersistentData();
            pd.putLong("rt_shift", lv.getGameTime() + 500);
            BlockPos h = w.homePos();
            double dx = h.getX() - at.getX(), dz = h.getZ() - at.getZ(), len = Math.max(1, Math.sqrt(dx * dx + dz * dz));
            pd.putLong("rt_gate", new BlockPos((int) (h.getX() + dx / len * 9 + w.getRandom().nextInt(5) - 2), h.getY(), (int) (h.getZ() + dz / len * 9 + w.getRandom().nextInt(5) - 2)).asLong());
        }
    }
}
