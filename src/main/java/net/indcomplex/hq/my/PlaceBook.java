/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class PlaceBook extends SavedData {
    public static final class Shop {
        public long pos, total;
        public UUID owner;
        public String biz = "", name = "";
        public boolean open = true;
        public final List<String> stock = new ArrayList<>(), sales = new ArrayList<>();
        public int empty;
    }

    /** key -> {game day, dollars taken that day}. */
    private final Map<String, long[]> takings = new LinkedHashMap<>();
    public final Map<Long, Shop> shops = new LinkedHashMap<>();

    public static PlaceBook get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PlaceBook::new, PlaceBook::load), "indc_places");
    }

    /** A place earned money. Bookkeeping only: it never moves any. */
    public static void take(MinecraftServer s, String key, long amount) {
        if (amount <= 0 || !Lanes.on("places")) return;
        PlaceBook b = get(s);
        b.add(key, amount, Bank.day(s));
    }

    void add(String key, long amount, long day) {
        long[] t = takings.computeIfAbsent(key, k -> new long[]{day, 0});
        if (t[0] != day) { t[0] = day; t[1] = 0; }
        t[1] += amount;
        setDirty();
    }

    long today(String key, long day) {
        long[] t = takings.get(key);
        return t == null || t[0] != day ? 0 : t[1];
    }

    /** A counter as it is now (it is only ticked while loaded, so this is what was last seen). */
    public void shop(Shop now) {
        shops.put(now.pos, now);
        setDirty();
    }

    void forget(String key) { if (takings.remove(key) != null) setDirty(); }

    public void gone(long pos) { if (shops.remove(pos) != null) setDirty(); }

    private static ListTag strings(List<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag tk = new CompoundTag();
        takings.forEach((k, v) -> tk.putLongArray(k, v));
        tag.put("takings", tk);
        ListTag l = new ListTag();
        for (Shop s : shops.values()) {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", s.pos); c.putLong("total", s.total);
            if (s.owner != null) c.putUUID("owner", s.owner);
            c.putString("biz", s.biz); c.putString("name", s.name); c.putBoolean("open", s.open); c.putInt("empty", s.empty);
            c.put("stock", strings(s.stock)); c.put("sales", strings(s.sales));
            l.add(c);
        }
        tag.put("shops", l);
        return tag;
    }

    public static PlaceBook load(CompoundTag tag, HolderLookup.Provider reg) {
        PlaceBook b = new PlaceBook();
        CompoundTag tk = tag.getCompound("takings");
        for (String k : tk.getAllKeys()) {
            long[] v = tk.getLongArray(k);
            if (v.length == 2) b.takings.put(k, v);
        }
        for (Tag t : tag.getList("shops", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Shop s = new Shop();
            s.pos = c.getLong("pos"); s.total = c.getLong("total");
            if (c.hasUUID("owner")) s.owner = c.getUUID("owner");
            s.biz = c.getString("biz"); s.name = c.getString("name"); s.open = c.getBoolean("open"); s.empty = c.getInt("empty");
            for (Tag x : c.getList("stock", Tag.TAG_STRING)) s.stock.add(x.getAsString());
            for (Tag x : c.getList("sales", Tag.TAG_STRING)) s.sales.add(x.getAsString());
            b.shops.put(s.pos, s);
        }
        return b;
    }
}
