/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Aerolite Composites sells its raw materials IN PERSON ONLY, and only a few per day (per world).
 * The factor returns 0 once a day's stock is sold out. Sales are counted when the economy delivers the goods.
 */
public final class CompShop {
    private CompShop() {}
    public static final String COMPANY = "aerolite_composites";
    /** Daily stock per world. */
    public static final Map<String, Integer> DAILY = new LinkedHashMap<>();
    static { DAILY.put("indcomplex:carbon_fiber_spool", 6); DAILY.put("indcomplex:epoxy_resin", 12); DAILY.put("indcomplex:ram_coating", 3); }

    private static volatile MinecraftServer server;
    private static volatile long lastDay = Long.MIN_VALUE;
    private static boolean wrapped;

    /** SavedData: which day the counts belong to, and how many of each item were sold that day. */
    public static final class Stock extends SavedData {
        long day = Long.MIN_VALUE;
        final Map<String, Integer> sold = new LinkedHashMap<>();
        static Stock get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Stock::new, Stock::load, null), "indcomplex_aerolite_stock");
        }
        static Stock load(CompoundTag t, HolderLookup.Provider r) {
            Stock s = new Stock();
            s.day = t.getLong("day");
            CompoundTag c = t.getCompound("sold");
            for (String k : c.getAllKeys()) s.sold.put(k, c.getInt(k));
            return s;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            t.putLong("day", day);
            CompoundTag c = new CompoundTag();
            sold.forEach(c::putInt);
            t.put("sold", c);
            return t;
        }
        void rollTo(long d) { if (d != day) { day = d; sold.clear(); setDirty(); } }
    }

    public static int left(String itemId) {
        MinecraftServer s = server;
        Integer cap = DAILY.get(itemId);
        if (cap == null) return 0;
        if (s == null) return cap;
        Stock st = Stock.get(s);
        long d = lastDay == Long.MIN_VALUE ? net.indcomplex.core.Days.of(s.overworld()) : lastDay;
        st.rollTo(d);
        return Math.max(0, cap - st.sold.getOrDefault(itemId, 0));
    }

    static void init() {
        Shops.IN_PERSON_ONLY.add(COMPANY);
        // factor: 1.0 (list price) while in stock, 0 = sold out for today / not sold here
        Shops.SELLERS.put(COMPANY, (itemId, day) -> {
            if (!DAILY.containsKey(itemId)) return 0;
            lastDay = day;
            return left(itemId) > 0 ? 1.0 : 0.0;
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            server = e.getServer();
            // count what Aerolite delivers (wrap whatever delivery is installed by now, once)
            if (!wrapped) {
                wrapped = true;
                Hooks.Deliver prev = Hooks.deliver;
                Hooks.deliver = (p, stacks, from) -> {
                    if (from != null && (from.equals(COMPANY) || from.toLowerCase().contains("aerolite"))) record(stacks);
                    prev.deliver(p, stacks, from);
                };
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> server = null);
    }

    static void record(java.util.List<ItemStack> stacks) {
        MinecraftServer s = server;
        if (s == null) return;
        Stock st = Stock.get(s);
        st.rollTo(lastDay == Long.MIN_VALUE ? net.indcomplex.core.Days.of(s.overworld()) : lastDay);
        for (ItemStack is : stacks) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(is.getItem()).toString();
            if (DAILY.containsKey(id)) st.sold.merge(id, is.getCount(), Integer::sum);
        }
        st.setDirty();
    }
}
