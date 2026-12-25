/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class Minigun {
    private Minigun() {}
    public static final int SPIN_NEEDED = 20, SPIN_MAX = 30;
    private static final Map<UUID, int[]> SPIN = new HashMap<>();   // {spin, lastGameTick}

    /** Called for every Fire packet while the trigger is held. True once the barrels are at speed. */
    public static boolean spun(ServerPlayer p, boolean ads) {
        int[] s = SPIN.computeIfAbsent(p.getUUID(), k -> new int[2]);
        long now = p.level().getGameTime();
        if (s[1] != now) { s[0] = Math.min(SPIN_MAX, s[0] + 1); s[1] = (int) now; }
        if (s[0] < SPIN_NEEDED && s[0] % 2 == 0)
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7f, 0.5f + s[0] * 0.04f);
        return s[0] >= SPIN_NEEDED;
    }
    public static int spin(UUID id) { int[] s = SPIN.get(id); return s == null ? 0 : s[0]; }

    /** server tick: decay spin when the trigger is released */
    static void tick(net.minecraft.server.MinecraftServer server) {
        if (SPIN.isEmpty()) return;
        long now = server.overworld().getGameTime();
        SPIN.entrySet().removeIf(en -> {
            int[] s = en.getValue();
            if (now - s[1] > 2) s[0] = Math.max(0, s[0] - 2);
            return s[0] <= 0;
        });
    }
}
