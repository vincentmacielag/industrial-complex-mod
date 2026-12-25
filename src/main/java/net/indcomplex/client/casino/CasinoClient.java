/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.casino;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Client-side state: the shared jackpot and the open game screen. */
public final class CasinoClient {
    private CasinoClient() {}
    public static long jackpot = 500;

    public static void state(BlockPos pos, CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (tag.getBoolean("open") || !(mc.screen instanceof CasinoScreen)) {
            if (!tag.getBoolean("open")) return;
            mc.setScreen(new CasinoScreen(pos, tag));
        } else ((CasinoScreen) mc.screen).update(tag);
    }
}
