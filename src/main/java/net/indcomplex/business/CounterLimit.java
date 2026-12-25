/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class CounterLimit extends SavedData {
    public static final int PER_DAY = 24;
    private final Map<UUID, long[]> used = new HashMap<>();   // owner -> {game day, sales that day}

    static CounterLimit get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CounterLimit::new, CounterLimit::load, null), "indc_counter_sales");
    }

    /** Whose allowance a counter draws on: a company counter counts for the owner of the company. */
    static UUID ownerOf(BizData.Biz company, UUID counterOwner) {
        if (company != null) for (var e : company.members.entrySet()) if (e.getValue() == BizData.OWNER) return e.getKey();
        return counterOwner;
    }

    static UUID ownerOf(MinecraftServer s, ShopCounterBE be) {
        return ownerOf(be.bizId.isEmpty() ? null : BizData.get(s).biz.get(be.bizId), be.owner);
    }

    boolean usedUp(UUID owner, long day) {
        long[] u = owner == null ? null : used.get(owner);
        return u != null && u[0] == day && u[1] >= PER_DAY;
    }

    /** Count one sale. */
    void count(UUID owner, long day) {
        if (owner == null) return;
        long[] u = used.computeIfAbsent(owner, k -> new long[]{day, 0});
        if (u[0] != day) { u[0] = day; u[1] = 0; }
        u[1]++;
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag all = new ListTag();
        used.forEach((owner, u) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("u", owner); c.putLong("day", u[0]); c.putLong("n", u[1]);
            all.add(c);
        });
        t.put("owners", all);
        return t;
    }

    private static CounterLimit load(CompoundTag t, HolderLookup.Provider r) {
        CounterLimit d = new CounterLimit();
        for (Tag x : t.getList("owners", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.used.put(c.getUUID("u"), new long[]{c.getLong("day"), c.getLong("n")});
        }
        return d;
    }
}
