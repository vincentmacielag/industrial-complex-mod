/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chain;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 043 chain: the supply chain of every contract somebody opened: what each line has, its open order, and all goods under way. */
public final class ChainData extends SavedData {
    /** One part of the tree. The path names it: "radar face>radar processor>AI chip". */
    static final class Line {
        String item = "";
        int got;        // landed at the place that needs it and not used yet (ship parts are counted at the dock itself)
        int order = -1, qty, inputs;   // the open order, its pieces, and how many sets of parts it was given
        long crate;     // where the order puts its pieces
        int ready;      // finished pieces in that crate
        String site = "";    // where got lies
        String maker = "";   // site that makes it
        String account = ""; // who pays that order's material
        boolean stopped;     // the player cancelled this order himself
        String why = "";     // what the last try ran into, with the button that solves it
        String fix = "", label = "";
        transient long retry, said;
    }
    /** Goods between two places. They exist only here until they arrive. */
    static final class Load {
        String path = "", item = "", from = "";
        long to;          // block at the place they go to; the dock takes goods without one
        String dock = "";
        String site = "";
        long arrive;
        boolean bought;
        final List<ItemStack> goods = new ArrayList<>();
        int count() { int n = 0; for (ItemStack s : goods) n += s.getCount(); return n; }
    }
    static final class Plan {
        int cid;
        UUID owner;
        String root = "", dock = "";
        boolean on, begun, over, released, manual;
        long limit, spent;
        transient long wake, ready;
        final Map<String, String> mode = new LinkedHashMap<>();   // item -> make / buy, set by the player
        final Map<String, String> pick = new LinkedHashMap<>();   // item -> make / buy, chosen at the start
        final Map<String, Line> lines = new LinkedHashMap<>();
        final List<Load> loads = new ArrayList<>();
        final Map<String, Long> cost = new LinkedHashMap<>();     // company -> what it paid for material and has not passed on yet
        final Map<String, Long> owes = new LinkedHashMap<>();     // company -> money the contract's company lent it for material
    }

    final Map<Integer, Plan> plans = new LinkedHashMap<>();
    public final Set<Integer> released = new HashSet<>();
    /** Contracts whose production order the player explicitly cancelled: never auto-respawned until manually restarted. */
    public final Set<Integer> cancelled = new HashSet<>();

    public static boolean isCancelled(MinecraftServer s, int cid) { return s != null && cid >= 0 && get(s).cancelled.contains(cid); }
    public static void clearCancelled(MinecraftServer s, int cid) {
        if (s == null || cid < 0) return;
        ChainData d = get(s);
        if (d.cancelled.remove(cid)) d.setDirty();
    }

    static ChainData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ChainData::new, ChainData::load, null), "indc_chain");
    }

    private Line lineOf(int order) {
        for (Plan p : plans.values()) for (Line l : p.lines.values()) if (l.order == order && !l.account.isEmpty()) return l;
        return null;
    }
    /** Who pays the material of this order; null = not an order of a supply chain. */
    public static String accountOf(MinecraftServer s, int order) { Line l = get(s).lineOf(order); return l == null ? null : l.account; }
    /** The Shipping Crate this order fills; null = not an order of a supply chain. */
    public static net.minecraft.core.BlockPos crateOf(MinecraftServer s, int order) { Line l = get(s).lineOf(order); return l == null ? null : net.minecraft.core.BlockPos.of(l.crate); }

    private static CompoundTag texts(Map<String, String> m) { CompoundTag t = new CompoundTag(); m.forEach(t::putString); return t; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        for (Plan p : plans.values()) {
            CompoundTag t = new CompoundTag();
            t.putInt("cid", p.cid); t.putUUID("owner", p.owner); t.putString("root", p.root); t.putString("dock", p.dock);
            t.putBoolean("on", p.on); t.putBoolean("begun", p.begun); t.putBoolean("over", p.over); t.putBoolean("released", p.released); t.putBoolean("manual", p.manual);
            t.putLong("limit", p.limit); t.putLong("spent", p.spent);
            t.put("mode", texts(p.mode)); t.put("pick", texts(p.pick));
            CompoundTag owes = new CompoundTag(); p.owes.forEach(owes::putLong); t.put("owes", owes);
            CompoundTag cost = new CompoundTag(); p.cost.forEach(cost::putLong); t.put("cost", cost);
            ListTag lines = new ListTag();
            p.lines.forEach((path, l) -> {
                CompoundTag c = new CompoundTag();
                c.putString("path", path); c.putString("item", l.item); c.putInt("got", l.got); c.putInt("order", l.order); c.putInt("qty", l.qty); c.putInt("inputs", l.inputs);
                c.putLong("crate", l.crate); c.putInt("ready", l.ready); c.putString("site", l.site); c.putString("maker", l.maker); c.putString("account", l.account); c.putBoolean("stopped", l.stopped);
                lines.add(c);
            });
            t.put("lines", lines);
            ListTag loads = new ListTag();
            for (Load l : p.loads) {
                CompoundTag c = new CompoundTag();
                c.putString("path", l.path); c.putString("item", l.item); c.putString("from", l.from); c.putLong("to", l.to); c.putString("dock", l.dock); c.putString("site", l.site);
                c.putLong("arrive", l.arrive); c.putBoolean("bought", l.bought);
                ListTag g = new ListTag();
                for (ItemStack s : l.goods) if (!s.isEmpty()) g.add(s.save(reg));
                c.put("goods", g);
                loads.add(c);
            }
            t.put("loads", loads);
            all.add(t);
        }
        tag.put("plans", all);
        tag.putIntArray("released", released.stream().mapToInt(Integer::intValue).toArray());
        tag.putIntArray("cancelled", cancelled.stream().mapToInt(Integer::intValue).toArray());
        return tag;
    }

    static ChainData load(CompoundTag tag, HolderLookup.Provider reg) {
        ChainData d = new ChainData();
        for (Tag x : tag.getList("plans", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Plan p = new Plan();
            p.cid = t.getInt("cid"); p.owner = t.getUUID("owner"); p.root = t.getString("root"); p.dock = t.getString("dock");
            p.on = t.getBoolean("on"); p.begun = t.getBoolean("begun"); p.over = t.getBoolean("over"); p.released = t.getBoolean("released"); p.manual = t.getBoolean("manual");
            p.limit = t.getLong("limit"); p.spent = t.getLong("spent");
            CompoundTag m = t.getCompound("mode"); for (String k : m.getAllKeys()) p.mode.put(k, m.getString(k));
            m = t.getCompound("pick"); for (String k : m.getAllKeys()) p.pick.put(k, m.getString(k));
            m = t.getCompound("owes"); for (String k : m.getAllKeys()) p.owes.put(k, m.getLong(k));
            m = t.getCompound("cost"); for (String k : m.getAllKeys()) p.cost.put(k, m.getLong(k));
            for (Tag y : t.getList("lines", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) y;
                Line l = new Line();
                l.item = c.getString("item"); l.got = c.getInt("got"); l.order = c.getInt("order"); l.qty = c.getInt("qty"); l.inputs = c.getInt("inputs");
                l.crate = c.getLong("crate"); l.ready = c.getInt("ready"); l.site = c.getString("site"); l.maker = c.getString("maker"); l.account = c.getString("account"); l.stopped = c.getBoolean("stopped");
                p.lines.put(c.getString("path"), l);
            }
            for (Tag y : t.getList("loads", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) y;
                Load l = new Load();
                l.path = c.getString("path"); l.item = c.getString("item"); l.from = c.getString("from"); l.to = c.getLong("to"); l.dock = c.getString("dock"); l.site = c.getString("site");
                l.arrive = c.getLong("arrive"); l.bought = c.getBoolean("bought");
                for (Tag z : c.getList("goods", Tag.TAG_COMPOUND)) ItemStack.parse(reg, z).ifPresent(l.goods::add);
                p.loads.add(l);
            }
            d.plans.put(p.cid, p);
        }
        for (int id : tag.getIntArray("released")) d.released.add(id);
        for (int id : tag.getIntArray("cancelled")) d.cancelled.add(id);
        return d;
    }
}
