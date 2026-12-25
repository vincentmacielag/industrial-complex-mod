/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GroupData extends SavedData {
    public final Map<String, String> requests = new LinkedHashMap<>();
    public final Map<String, String> askers = new LinkedHashMap<>();
    public final Set<String> consents = new LinkedHashSet<>();

    /** An order from one company of the group to another. Nothing is paid before the hand-over. */
    public static final class Deal {
        public int id, qty, robotOrder;
        public String buyer = "", maker = "", item = "";
        /** Who placed it. Paid goods wait for this player. */
        public UUID by;
        public long price;
        /** True once paid: the goods are then in {@link #held} until collected. */
        public boolean paid;
        public final List<ItemStack> held = new ArrayList<>();
    }
    public final Map<Integer, Deal> deals = new LinkedHashMap<>();
    public int nextId = 1;

    public static GroupData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(GroupData::new, GroupData::load, null), "indc_group");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putInt("next", nextId);
        CompoundTag rq = new CompoundTag();
        requests.forEach(rq::putString);
        tag.put("requests", rq);
        CompoundTag ak = new CompoundTag();
        askers.forEach(ak::putString);
        tag.put("askers", ak);
        ListTag cl = new ListTag();
        for (String s : consents) cl.add(StringTag.valueOf(s));
        tag.put("consents", cl);
        ListTag l = new ListTag();
        for (Deal d : deals.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", d.id); c.putInt("qty", d.qty); c.putInt("robot", d.robotOrder);
            c.putString("buyer", d.buyer); c.putString("maker", d.maker); c.putString("item", d.item);
            c.putUUID("by", d.by); c.putLong("price", d.price); c.putBoolean("paid", d.paid);
            ListTag h = new ListTag();
            for (ItemStack s : d.held) if (!s.isEmpty()) h.add(s.save(reg));
            c.put("held", h);
            l.add(c);
        }
        tag.put("deals", l);
        return tag;
    }

    public static GroupData load(CompoundTag tag, HolderLookup.Provider reg) {
        GroupData g = new GroupData();
        g.nextId = Math.max(1, tag.getInt("next"));
        CompoundTag rq = tag.getCompound("requests");
        for (String k : rq.getAllKeys()) g.requests.put(k, rq.getString(k));
        CompoundTag ak = tag.getCompound("askers");
        for (String k : ak.getAllKeys()) g.askers.put(k, ak.getString(k));
        for (Tag t : tag.getList("consents", Tag.TAG_STRING)) g.consents.add(t.getAsString());
        for (Tag t : tag.getList("deals", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Deal d = new Deal();
            d.id = c.getInt("id"); d.qty = c.getInt("qty"); d.robotOrder = c.getInt("robot");
            d.buyer = c.getString("buyer"); d.maker = c.getString("maker"); d.item = c.getString("item");
            d.by = c.getUUID("by"); d.price = c.getLong("price"); d.paid = c.getBoolean("paid");
            for (Tag h : c.getList("held", Tag.TAG_COMPOUND)) ItemStack.parse(reg, h).ifPresent(d.held::add);
            g.deals.put(d.id, d);
        }
        return g;
    }
}
