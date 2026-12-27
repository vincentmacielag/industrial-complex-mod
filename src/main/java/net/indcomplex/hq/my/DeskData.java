/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class DeskData extends SavedData {
    /** A product that is made again and again until so many lie in the crate. who = the player whose crew makes it. */
    static final class Keep {
        String item = "";
        int limit, order = -1;
        UUID who;
    }

    static final class Desk {
        /** A spot on the land (a machine or the crate): the desk belongs to whoever has the land there. */
        long at;
        UUID owner;
        public String plant = "";
        int[] box = {0, 0, 0, 0};
        boolean paused, handler;
        final Set<String> tick = new LinkedHashSet<>();
        final Map<String, Keep> keep = new LinkedHashMap<>();
        /** Parts bought by the crew: dollars a game day (0 = off), and what went out. */
        long budget, spent, spentDay, bought, sold;
        /** Crate position -> what lay in it when it was last loaded; the same for the other containers, by chunk. */
        final Map<Long, Map<String, Integer>> crates = new LinkedHashMap<>(), chunks = new LinkedHashMap<>();
        long seen;
        /** Orders made here (their parts are paid by the facility's account), and those the pause stopped. */
        final Set<Integer> orders = new LinkedHashSet<>(), held = new LinkedHashSet<>();
        /** Why the last automatic purchase or order did not go through; not saved. */
        transient String why = "";
        /** Why nothing kept in stock is made now; not saved. */
        transient String stop = "";
        /** 040 parity2: paused, but orders for won contracts go on; saved. */
        boolean contracts;
        /** What the furnaces of an ingot mill do now, or what they wait for; not saved. */
        transient String melt = "";

        Map<String, Integer> goods() { return sum(crates); }
        Map<String, Integer> stock() { return sum(chunks); }

        private static Map<String, Integer> sum(Map<Long, Map<String, Integer>> all) {
            Map<String, Integer> out = new LinkedHashMap<>();
            for (Map<String, Integer> m : all.values()) m.forEach((k, n) -> out.merge(k, n, Integer::sum));
            return out;
        }
    }

    final List<Desk> desks = new ArrayList<>();

    static DeskData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(DeskData::new, DeskData::load), "indc_desks");
    }

    private static CompoundTag counts(Map<Long, Map<String, Integer>> all) {
        CompoundTag t = new CompoundTag();
        all.forEach((at, m) -> {
            CompoundTag c = new CompoundTag();
            m.forEach(c::putInt);
            t.put(String.valueOf(at), c);
        });
        return t;
    }

    private static void counts(CompoundTag t, Map<Long, Map<String, Integer>> to) {
        for (String at : t.getAllKeys()) {
            Map<String, Integer> m = new LinkedHashMap<>();
            CompoundTag c = t.getCompound(at);
            for (String k : c.getAllKeys()) m.put(k, c.getInt(k));
            to.put(Long.parseLong(at), m);
        }
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Desk d : desks) {
            CompoundTag c = new CompoundTag();
            c.putLong("at", d.at);
            if (d.owner != null) c.putUUID("owner", d.owner);
            if (!d.plant.isEmpty()) c.putString("plant", d.plant);
            c.putIntArray("box", d.box);
            c.putBoolean("paused", d.paused); c.putBoolean("contracts", d.contracts); c.putBoolean("handler", d.handler);
            c.putLong("budget", d.budget); c.putLong("spent", d.spent); c.putLong("spentDay", d.spentDay);
            c.putLong("bought", d.bought); c.putLong("sold", d.sold); c.putLong("seen", d.seen);
            ListTag tick = new ListTag();
            for (String s : d.tick) tick.add(StringTag.valueOf(s));
            c.put("tick", tick);
            ListTag keep = new ListTag();
            for (Keep k : d.keep.values()) {
                CompoundTag x = new CompoundTag();
                x.putString("item", k.item); x.putInt("limit", k.limit); x.putInt("order", k.order);
                if (k.who != null) x.putUUID("who", k.who);
                keep.add(x);
            }
            c.put("keep", keep);
            c.put("crates", counts(d.crates)); c.put("chunks", counts(d.chunks));
            c.putIntArray("orders", d.orders.stream().mapToInt(Integer::intValue).toArray());
            c.putIntArray("held", d.held.stream().mapToInt(Integer::intValue).toArray());
            l.add(c);
        }
        tag.put("desks", l);
        return tag;
    }

    static DeskData load(CompoundTag tag, HolderLookup.Provider reg) {
        DeskData data = new DeskData();
        for (Tag t : tag.getList("desks", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Desk d = new Desk();
            d.at = c.getLong("at");
            if (c.hasUUID("owner")) d.owner = c.getUUID("owner");
            d.plant = c.getString("plant");
            if (c.getIntArray("box").length == 4) d.box = c.getIntArray("box");
            d.paused = c.getBoolean("paused"); d.contracts = c.getBoolean("contracts"); d.handler = c.getBoolean("handler");
            d.budget = c.getLong("budget"); d.spent = c.getLong("spent"); d.spentDay = c.getLong("spentDay");
            d.bought = c.getLong("bought"); d.sold = c.getLong("sold"); d.seen = c.getLong("seen");
            for (Tag x : c.getList("tick", Tag.TAG_STRING)) d.tick.add(x.getAsString());
            for (Tag x : c.getList("keep", Tag.TAG_COMPOUND)) {
                CompoundTag y = (CompoundTag) x;
                Keep k = new Keep();
                k.item = y.getString("item"); k.limit = y.getInt("limit"); k.order = y.contains("order") ? y.getInt("order") : -1;
                if (y.hasUUID("who")) k.who = y.getUUID("who");
                if (k.who != null) d.keep.put(k.item, k);
            }
            counts(c.getCompound("crates"), d.crates);
            counts(c.getCompound("chunks"), d.chunks);
            for (int i : c.getIntArray("orders")) d.orders.add(i);
            for (int i : c.getIntArray("held")) d.held.add(i);
            data.desks.add(d);
        }
        return data;
    }
}
