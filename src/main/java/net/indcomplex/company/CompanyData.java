/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.company;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What this module keeps about companies. A save without it loads empty: every company is then general with the default logo. */
public final class CompanyData extends SavedData {
    public static final class Info {
        public String type = "", icon = "gear";
        public int color2 = 0xFFFFFF;
        /** Seam for the parent company (a later piece): the company that owns this one, or null. */
        public String parent;
        /** The first choice of a kind is free; after that it costs money. */
        public boolean typeSet;
    }
    public final Map<String, Info> info = new HashMap<>();

    public final Map<String, List<CompanyOrders.Offer>> orders = new HashMap<>();
    /** Player -> {game day, orders filled that day}. Per player, so more companies never mean more money. */
    public final Map<UUID, long[]> done = new HashMap<>();

    /** Company id -> the open offer to sell it. */
    public final Map<String, CompanySales.Sale> sales = new HashMap<>();

    public static CompanyData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CompanyData::new, CompanyData::load, null), "indc_companies");
    }

    public String type(String bizId) { Info i = info.get(bizId); return i == null ? "" : i.type; }
    /** For showing only: never stores anything. */
    public Info look(String bizId) { Info i = info.get(bizId); return i == null ? new Info() : i; }
    public Info edit(String bizId) { setDirty(); return info.computeIfAbsent(bizId, k -> new Info()); }
    public void forget(String bizId) { if (info.remove(bizId) != null | orders.remove(bizId) != null | sales.remove(bizId) != null) setDirty(); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (var e : info.entrySet()) {
            CompoundTag c = new CompoundTag(); Info i = e.getValue();
            c.putString("id", e.getKey()); c.putString("type", i.type); c.putString("icon", i.icon); c.putInt("col2", i.color2); c.putBoolean("set", i.typeSet);
            if (i.parent != null) c.putString("parent", i.parent);
            l.add(c);
        }
        tag.put("info", l);
        ListTag ol = new ListTag();
        for (var e : orders.entrySet()) for (var o : e.getValue()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", e.getKey()); c.putInt("n", o.n); c.putLong("day", o.day); c.putString("item", o.item); c.putInt("qty", o.qty); c.putLong("pay", o.pay); c.putBoolean("done", o.done);
            ol.add(c);
        }
        tag.put("orders", ol);
        ListTag dl = new ListTag();
        for (var e : done.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putLong("day", e.getValue()[0]); c.putLong("count", e.getValue()[1]); dl.add(c); }
        tag.put("done", dl);
        ListTag sl = new ListTag();
        for (var e : sales.entrySet()) {
            CompoundTag c = new CompoundTag(); var s = e.getValue();
            c.putString("id", e.getKey()); c.putUUID("seller", s.seller); c.putUUID("buyer", s.buyer); c.putLong("price", s.price); c.putLong("min", s.minBalance); c.putLong("until", s.expiresDay);
            sl.add(c);
        }
        tag.put("sales", sl);
        return tag;
    }

    public static CompanyData load(CompoundTag tag, HolderLookup.Provider reg) {
        CompanyData d = new CompanyData();
        for (Tag t : tag.getList("info", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; Info i = new Info();
            i.type = c.getString("type"); i.icon = c.getString("icon"); i.color2 = c.getInt("col2"); i.typeSet = c.getBoolean("set");
            if (c.contains("parent")) i.parent = c.getString("parent");
            d.info.put(c.getString("id"), i);
        }
        for (Tag t : tag.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; var o = new CompanyOrders.Offer();
            o.n = c.getInt("n"); o.day = c.getLong("day"); o.item = c.getString("item"); o.qty = c.getInt("qty"); o.pay = c.getLong("pay"); o.done = c.getBoolean("done");
            d.orders.computeIfAbsent(c.getString("id"), k -> new ArrayList<>()).add(o);
        }
        for (Tag t : tag.getList("done", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; d.done.put(c.getUUID("u"), new long[]{c.getLong("day"), c.getLong("count")}); }
        for (Tag t : tag.getList("sales", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; var s = new CompanySales.Sale();
            s.seller = c.getUUID("seller"); s.buyer = c.getUUID("buyer"); s.price = c.getLong("price"); s.minBalance = c.getLong("min"); s.expiresDay = c.getLong("until");
            d.sales.put(c.getString("id"), s);
        }
        return d;
    }
}
