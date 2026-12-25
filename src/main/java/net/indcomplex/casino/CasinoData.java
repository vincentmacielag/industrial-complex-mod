/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Casino save data: progressive jackpot, lifetime wagers (VIP), daily net result (loss limit), build marker. */
public final class CasinoData extends SavedData {
    public static final long JACKPOT_BASE = 500;
    public long jackpot = JACKPOT_BASE;
    public boolean built;
    public int bx, by, bz;
    public final Map<UUID, Long> wagered = new HashMap<>();
    public final Map<UUID, Long> dayNet = new HashMap<>();
    public final Map<UUID, Long> dayOf = new HashMap<>();

    public static CasinoData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CasinoData::new, CasinoData::load, null), "indc_casino");
    }

    public long wagered(UUID id) { return wagered.getOrDefault(id, 0L); }
    public void addWager(UUID id, long n) { wagered.merge(id, n, Long::sum); setDirty(); }

    private void roll(UUID id, long day) {
        if (dayOf.getOrDefault(id, -1L) != day) { dayOf.put(id, day); dayNet.put(id, 0L); }
    }
    public void addNet(UUID id, long day, long delta) { roll(id, day); dayNet.merge(id, delta, Long::sum); setDirty(); }
    /** Chips lost today (0 if ahead). */
    public long lossToday(UUID id, long day) { roll(id, day); return Math.max(0, -dayNet.getOrDefault(id, 0L)); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putLong("jackpot", jackpot);
        tag.putBoolean("built", built);
        tag.putInt("bx", bx); tag.putInt("by", by); tag.putInt("bz", bz);
        ListTag l = new ListTag();
        for (var e : wagered.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", e.getKey()); c.putLong("w", e.getValue());
            c.putLong("net", dayNet.getOrDefault(e.getKey(), 0L)); c.putLong("day", dayOf.getOrDefault(e.getKey(), -1L));
            l.add(c);
        }
        tag.put("p", l);
        return tag;
    }
    public static CasinoData load(CompoundTag tag, HolderLookup.Provider reg) {
        CasinoData d = new CasinoData();
        d.jackpot = tag.contains("jackpot") ? tag.getLong("jackpot") : JACKPOT_BASE;
        d.built = tag.getBoolean("built");
        d.bx = tag.getInt("bx"); d.by = tag.getInt("by"); d.bz = tag.getInt("bz");
        for (Tag t : tag.getList("p", 10)) {
            CompoundTag c = (CompoundTag) t;
            UUID id = c.getUUID("id");
            d.wagered.put(id, c.getLong("w")); d.dayNet.put(id, c.getLong("net")); d.dayOf.put(id, c.getLong("day"));
        }
        return d;
    }
}
