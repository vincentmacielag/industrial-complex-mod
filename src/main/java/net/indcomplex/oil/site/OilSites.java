/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class OilSites extends SavedData {
    public final Map<String, RefinerySite> sites = new LinkedHashMap<>();
    /** owner -> {game day, barrels sold today per Product ordinal}. Per owner, so two plots do not double the limit. */
    private final Map<UUID, long[]> sold = new HashMap<>();

    public static OilSites get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OilSites::new, OilSites::load, null), "indc_oil_sites");
    }

    /** Barrels of this product the owner may still sell today. */
    public int left(UUID owner, Product p, long day) {
        long[] a = sold.get(owner);
        return a == null || a[0] != day ? p.perDay : (int) Math.max(0, p.perDay - a[1 + p.ordinal()]);
    }

    public void sold(UUID owner, Product p, long day, int n) {
        long[] a = sold.get(owner);
        if (a == null || a[0] != day) { a = new long[1 + Product.values().length]; a[0] = day; sold.put(owner, a); }
        a[1 + p.ordinal()] += n;
        setDirty();
    }

    /** Barrels sold on the owner's last selling day. */
    long soldOn(UUID owner) {
        long[] a = sold.get(owner);
        return a == null ? 0 : java.util.Arrays.stream(a).skip(1).sum();
    }

    /** Drops an owner's count of today (the self check's throwaway owners). */
    void forget(UUID owner) { sold.remove(owner); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (RefinerySite s : sites.values()) l.add(s.save());
        t.put("sites", l);
        CompoundTag q = new CompoundTag();
        sold.forEach((u, a) -> q.putLongArray(u.toString(), a));
        t.put("sold", q);
        return t;
    }

    public static OilSites load(CompoundTag t, HolderLookup.Provider reg) {
        OilSites d = new OilSites();
        for (Tag x : t.getList("sites", Tag.TAG_COMPOUND)) { RefinerySite s = RefinerySite.load((CompoundTag) x); d.sites.put(s.plot, s); }
        CompoundTag q = t.getCompound("sold");
        for (String k : q.getAllKeys()) {
            long[] a = q.getLongArray(k);
            long[] full = java.util.Arrays.copyOf(a, 1 + Product.values().length);
            d.sold.put(UUID.fromString(k), full);
        }
        return d;
    }
}
