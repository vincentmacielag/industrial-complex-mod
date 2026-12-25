/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mill;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Running mill orders and the credit the mill holds per account. Ingots are plain items, so ids and counts are enough. */
public final class MillData extends SavedData {
    public static final String NAME = "indc_mill";

    public static final class Order {
        public int id;
        public String account = "", company = "", destKind = "me", destDim = "minecraft:overworld", note = "";
        public UUID actor;
        public long destPos, arrive, fee, delivery;
        public boolean told;
        public final Map<String, Integer> out = new LinkedHashMap<>();
        transient long retry;
    }

    public int nextId = 1;
    public final Map<Integer, Order> orders = new LinkedHashMap<>();
    /** Account -> cents. Only ever used toward later orders, never paid out. */
    public final Map<String, Long> credit = new LinkedHashMap<>();
    private final ListTag unreadable = new ListTag();

    public static MillData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MillData::new, MillData::load, null), NAME);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putInt("next", nextId);
        ListTag l = new ListTag();
        for (Order o : orders.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", o.id); c.putString("acc", o.account); c.putString("co", o.company); c.putString("kind", o.destKind);
            c.putString("dim", o.destDim); c.putString("note", o.note); c.putUUID("actor", o.actor); c.putLong("pos", o.destPos);
            c.putLong("arrive", o.arrive); c.putLong("fee", o.fee); c.putLong("deliv", o.delivery); c.putBoolean("told", o.told);
            CompoundTag out = new CompoundTag();
            o.out.forEach(out::putInt);
            c.put("out", out);
            l.add(c);
        }
        tag.put("orders", l);
        CompoundTag cr = new CompoundTag();
        credit.forEach(cr::putLong);
        tag.put("credit", cr);
        tag.put("unreadable", unreadable.copy());
        return tag;
    }

    public static MillData load(CompoundTag tag, HolderLookup.Provider reg) {
        MillData d = new MillData();
        d.nextId = Math.max(1, tag.getInt("next"));
        for (Tag t : tag.getList("unreadable", Tag.TAG_COMPOUND)) d.unreadable.add(t.copy());
        for (Tag t : tag.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("actor")) { d.unreadable.add(c.copy()); continue; }   // kept, never thrown away
            Order o = new Order();
            o.id = c.getInt("id"); o.account = c.getString("acc"); o.company = c.getString("co"); o.destKind = c.getString("kind");
            o.destDim = c.getString("dim"); o.note = c.getString("note"); o.actor = c.getUUID("actor"); o.destPos = c.getLong("pos");
            o.arrive = c.getLong("arrive"); o.fee = c.getLong("fee"); o.delivery = c.getLong("deliv"); o.told = c.getBoolean("told");
            CompoundTag out = c.getCompound("out");
            for (String k : out.getAllKeys()) o.out.put(k, out.getInt(k));
            d.orders.put(o.id, o);
            d.nextId = Math.max(d.nextId, o.id + 1);
        }
        CompoundTag cr = tag.getCompound("credit");
        for (String k : cr.getAllKeys()) d.credit.put(k, cr.getLong(k));
        return d;
    }
}
