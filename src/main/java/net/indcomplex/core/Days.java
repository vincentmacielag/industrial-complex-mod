/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

public final class Days extends SavedData {
    private static final long GAP = 6000;
    private long day = -1, seen, since;

    /** On a client: the clock as it is. */
    public static long of(Level lv) {
        long raw = lv.getDayTime() / 24000L;
        if (!(lv instanceof ServerLevel s) || !s.getServer().isSameThread()) return raw;
        MinecraftServer server = s.getServer();
        ServerLevel ow = server.overworld();
        Days d = ow.getDataStorage().computeIfAbsent(new Factory<>(Days::new, Days::load), "indc_days");
        d.update(server, ow.getDayTime() / 24000L, ow.getGameTime());
        return d.day;
    }

    private void update(MinecraftServer server, long raw, long now) {
        if (day < 0) {
            // an old world: the clock as it is, what every saved day was counted by (the stocks and bank count game time)
            day = raw;
            since = now - GAP;
        } else if (raw > seen && now - since >= GAP) {
            day++;
            since = now;
        } else if (raw == seen) return;
        seen = raw;
        setDirty();
    }

    private static Days load(CompoundTag t, HolderLookup.Provider reg) {
        Days d = new Days();
        d.day = t.getLong("day"); d.seen = t.getLong("seen"); d.since = t.getLong("since");
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putLong("day", day); t.putLong("seen", seen); t.putLong("since", since);
        return t;
    }
}
