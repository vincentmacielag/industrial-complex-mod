/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public interface Provider {
    String id();
    Tab tab();
    default boolean shown() { return true; }
    List<Row> rows(ServerPlayer p);
    Outcome act(ServerPlayer p, String action, CompoundTag args);
    /** For queued actions: true when what the action touches is loaded, so it can run now. */
    default boolean ready(ServerPlayer p, String action, CompoundTag args) { return true; }
}
