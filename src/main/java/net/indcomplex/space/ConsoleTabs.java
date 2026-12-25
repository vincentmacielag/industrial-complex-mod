/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ConsoleTabs {
    private ConsoleTabs() {}
    public interface Source {
        CompoundTag state(ServerPlayer p, String owner, BlockPos console);
        /** "" = done, else one sentence why not. */
        default String act(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) { return "That button does nothing here."; }
    }
    private static final Map<String, Source> ALL = new LinkedHashMap<>();
    public static synchronized void register(String id, Source s) { ALL.put(id, s); }
    public static Source get(String id) { return ALL.get(id); }
    public static java.util.Set<String> ids() { return ALL.keySet(); }
}
