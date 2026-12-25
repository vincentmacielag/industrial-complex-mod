/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class LandEdges {
    private LandEdges() {}
    private record Mark(Area area, int until) {}
    private static final Map<UUID, Mark> MARKS = new HashMap<>();
    private static final int TICKS = 6000, NEAR = 48;

    static void show(ServerPlayer p, Area a) { MARKS.put(p.getUUID(), new Mark(a, p.server.getTickCount() + TICKS)); }
    static void clear() { MARKS.clear(); }

    static void tick(MinecraftServer s) {
        if (MARKS.isEmpty() || s.getTickCount() % 10 != 0) return;
        MARKS.values().removeIf(m -> s.getTickCount() > m.until);
        for (var e : MARKS.entrySet()) {
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            if (p == null || p.level().dimension() != Level.OVERWORLD) continue;
            ServerLevel ow = p.serverLevel();
            Area a = e.getValue().area;
            int px = p.getBlockX(), pz = p.getBlockZ();
            for (int x = Math.max(a.x0(), px - NEAR); x <= Math.min(a.x1(), px + NEAR); x += 2) { dot(ow, p, x, a.z0()); dot(ow, p, x, a.z1()); }
            for (int z = Math.max(a.z0(), pz - NEAR); z <= Math.min(a.z1(), pz + NEAR); z += 2) { dot(ow, p, a.x0(), z); dot(ow, p, a.x1(), z); }
        }
    }

    private static void dot(ServerLevel ow, ServerPlayer p, int x, int z) {
        if (Math.abs(x - p.getBlockX()) > NEAR || Math.abs(z - p.getBlockZ()) > NEAR || ow.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return;
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        ow.sendParticles(p, ParticleTypes.END_ROD, false, x + 0.5, y + 0.6, z + 0.5, 1, 0, 0, 0, 0);
    }
}
