/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Town electricity accounts of owned property (overworld data). */
public final class TownData extends SavedData {
    public static final class Acct {
        public UUID owner; public long freeUntil, paidUntil; public boolean subscribed, notified;
    }
    public final Map<String, Acct> accts = new LinkedHashMap<>();

    public static TownData get(ServerLevel ow) {
        return ow.getDataStorage().computeIfAbsent(new Factory<>(TownData::new, TownData::load), "indcomplex_townpower");
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (var e : accts.entrySet()) {
            CompoundTag c = new CompoundTag(); Acct a = e.getValue();
            c.putString("k", e.getKey()); if (a.owner != null) c.putUUID("o", a.owner);
            c.putLong("f", a.freeUntil); c.putLong("p", a.paidUntil); c.putBoolean("s", a.subscribed); c.putBoolean("n", a.notified);
            l.add(c);
        }
        t.put("a", l);
        return t;
    }
    public static TownData load(CompoundTag t, HolderLookup.Provider reg) {
        TownData d = new TownData();
        for (Tag x : t.getList("a", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; Acct a = new Acct();
            if (c.hasUUID("o")) a.owner = c.getUUID("o");
            a.freeUntil = c.getLong("f"); a.paidUntil = c.getLong("p"); a.subscribed = c.getBoolean("s"); a.notified = c.getBoolean("n");
            d.accts.put(c.getString("k"), a);
        }
        return d;
    }
}
