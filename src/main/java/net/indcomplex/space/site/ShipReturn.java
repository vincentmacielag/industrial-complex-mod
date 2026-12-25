/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

public final class ShipReturn {
    private ShipReturn() {}
    public interface Call {
        /** "" when the ship can start home to this mount now, else one sentence. */
        String poll(ServerPlayer p, BlockPos mount);
        /** Starts the return. "" or the sentence why not. */
        String go(ServerPlayer p, BlockPos mount);
    }
    private static final String NONE = "The ship cannot be called home on this server yet.";
    public static Call call = new Call() {
        @Override public String poll(ServerPlayer p, BlockPos mount) { return NONE; }
        @Override public String go(ServerPlayer p, BlockPos mount) { return NONE; }
    };
}
