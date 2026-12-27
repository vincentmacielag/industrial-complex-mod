/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SupplyData extends SavedData {
    static final long DEFAULT_BUDGET = 25_000;
    private static final int KEEP = 20;

    static final class Account {
        long budget = DEFAULT_BUDGET, reserve, spentDay = -1, spent, shortDay = -1;
        final Set<Integer> approved = new LinkedHashSet<>();
        /** order -> what has been paid for its supplies */
        final Map<Integer, Long> paid = new LinkedHashMap<>();
        final Map<Integer, String> held = new LinkedHashMap<>();
        final List<Bought> bought = new ArrayList<>();
    }

    static final class Bought {
        String item = "", shop = "";
        int count, order;
        long price, arrive;
    }

    /** Paid for and not yet in the chest. It stays here until it is in: nothing is lost to a restart, a full or a broken chest. */
    static final class Parcel {
        String account = "", item = "", dim = "minecraft:overworld";
        UUID owner;
        int count;
        long arrive, pos;
        boolean told, imported;
        transient long retry;
    }

    final Map<String, Account> accounts = new LinkedHashMap<>();
    final List<Parcel> parcels = new ArrayList<>();
    /** order -> the company offer it was made for */
    final Map<Integer, String> offers = new LinkedHashMap<>();
    /** 043 defense_industry: contractId -> (itemId -> count bought from Parts Desk) */
    final Map<Integer, Map<String, Integer>> desk = new LinkedHashMap<>();

    public static int deskBought(MinecraftServer s, int contractId, String itemId) {
        Map<String, Integer> m = get(s).desk.get(contractId);
        return m == null ? 0 : m.getOrDefault(itemId, 0);
    }

    public static void recordDesk(MinecraftServer s, int contractId, String itemId, int qty) {
        if (qty <= 0) return;
        SupplyData d = get(s);
        d.desk.computeIfAbsent(contractId, k -> new LinkedHashMap<>()).merge(itemId, qty, Integer::sum);
        d.setDirty();
    }

    /** Paid supplies on their way to this container: the movers leave it where it is. */
    public static boolean awaits(MinecraftServer s, net.minecraft.core.BlockPos p) {
        for (Parcel x : get(s).parcels) if (x.pos == p.asLong()) return true;
        return false;
    }

    static SupplyData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SupplyData::new, SupplyData::load, null), "indc_managerbuy");
    }

    Account of(String account) { return accounts.computeIfAbsent(account, k -> new Account()); }
    Account peek(String account) { Account a = accounts.get(account); return a == null ? new Account() : a; }

    static void add(Account a, Bought b) {
        a.bought.add(0, b);
        while (a.bought.size() > KEEP) a.bought.remove(a.bought.size() - 1);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        accounts.forEach((key, a) -> {
            CompoundTag c = new CompoundTag();
            c.putString("account", key);
            c.putLong("budget", a.budget); c.putLong("reserve", a.reserve); c.putLong("spentDay", a.spentDay); c.putLong("spent", a.spent); c.putLong("shortDay", a.shortDay);
            c.putIntArray("approved", a.approved.stream().mapToInt(Integer::intValue).toArray());
            CompoundTag paid = new CompoundTag(), held = new CompoundTag();
            a.paid.forEach((k, v) -> paid.putLong(String.valueOf(k), v));
            a.held.forEach((k, v) -> held.putString(String.valueOf(k), v));
            c.put("paid", paid); c.put("held", held);
            ListTag l = new ListTag();
            for (Bought b : a.bought) {
                CompoundTag x = new CompoundTag();
                x.putString("item", b.item); x.putString("shop", b.shop); x.putInt("n", b.count); x.putInt("order", b.order);
                x.putLong("price", b.price); x.putLong("arrive", b.arrive);
                l.add(x);
            }
            c.put("bought", l);
            all.add(c);
        });
        tag.put("accounts", all);
        ListTag ps = new ListTag();
        for (Parcel p : parcels) {
            CompoundTag x = new CompoundTag();
            x.putString("account", p.account); x.putString("item", p.item); x.putString("dim", p.dim); x.putUUID("owner", p.owner);
            x.putInt("n", p.count); x.putLong("arrive", p.arrive); x.putLong("pos", p.pos); x.putBoolean("told", p.told);
            if (p.imported) x.putBoolean("import", true);
            ps.add(x);
        }
        tag.put("parcels", ps);
        CompoundTag of = new CompoundTag();
        offers.forEach((k, v) -> of.putString(String.valueOf(k), v));
        tag.put("offers", of);
        CompoundTag dk = new CompoundTag();
        desk.forEach((cid, map) -> {
            CompoundTag sub = new CompoundTag();
            map.forEach(sub::putInt);
            dk.put(String.valueOf(cid), sub);
        });
        tag.put("desk", dk);
        return tag;
    }

    static SupplyData load(CompoundTag tag, HolderLookup.Provider reg) {
        SupplyData d = new SupplyData();
        for (Tag t : tag.getList("accounts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Account a = d.of(c.getString("account"));
            a.budget = c.getLong("budget"); a.reserve = c.getLong("reserve"); a.spentDay = c.getLong("spentDay"); a.spent = c.getLong("spent"); a.shortDay = c.getLong("shortDay");
            for (int i : c.getIntArray("approved")) a.approved.add(i);
            CompoundTag paid = c.getCompound("paid"), held = c.getCompound("held");
            for (String k : paid.getAllKeys()) a.paid.put(Integer.parseInt(k), paid.getLong(k));
            for (String k : held.getAllKeys()) a.held.put(Integer.parseInt(k), held.getString(k));
            for (Tag y : c.getList("bought", Tag.TAG_COMPOUND)) {
                CompoundTag x = (CompoundTag) y;
                Bought b = new Bought();
                b.item = x.getString("item"); b.shop = x.getString("shop"); b.count = x.getInt("n"); b.order = x.getInt("order");
                b.price = x.getLong("price"); b.arrive = x.getLong("arrive");
                a.bought.add(b);
            }
        }
        for (Tag t : tag.getList("parcels", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) t;
            Parcel p = new Parcel();
            p.account = x.getString("account"); p.item = x.getString("item"); p.dim = x.getString("dim"); p.owner = x.getUUID("owner");
            p.count = x.getInt("n"); p.arrive = x.getLong("arrive"); p.pos = x.getLong("pos"); p.told = x.getBoolean("told"); p.imported = x.getBoolean("import");
            d.parcels.add(p);
        }
        CompoundTag of = tag.getCompound("offers");
        for (String k : of.getAllKeys()) d.offers.put(Integer.parseInt(k), of.getString(k));
        CompoundTag dk = tag.getCompound("desk");
        for (String cid : dk.getAllKeys()) {
            CompoundTag sub = dk.getCompound(cid);
            Map<String, Integer> map = new LinkedHashMap<>();
            for (String item : sub.getAllKeys()) map.put(item, sub.getInt(item));
            if (!map.isEmpty()) d.desk.put(Integer.parseInt(cid), map);
        }
        return d;
    }
}
