/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Where racks, consoles and coolers stand in the overworld and what each holds (counts only; the items are in the blocks). */
public final class DcData extends SavedData {
    public record Node(DcBlock.Kind kind, int compute, int storage, int ai, int down, int downAi, boolean sw, boolean uplink) {
        int racked() { return compute + storage + ai + down; }
    }
    public final Map<Long, Node> nodes = new LinkedHashMap<>();
    /** Ticks each rack has earned that its servers have not been worn by yet (the rack's chunk may be unloaded). */
    public final Map<Long, Integer> worked = new HashMap<>();
    /** Backup charge in ticks, by console: filled while there is power, used while there is none. */
    public final Map<Long, Integer> charge = new HashMap<>();
    /** Service contracts taken, per owner. */
    public final Map<UUID, java.util.List<Deals.Deal>> deals = new HashMap<>();
    /** Server capacity rental contracts taken (NPC companies & countries), per owner. */
    public final Map<UUID, java.util.List<Rentals.Rental>> rentals = new HashMap<>();
    /** For pay owed to a company: its id and who holds the land, "id|uuid", by the same key as the money. */
    public final Map<UUID, String> companies = new HashMap<>();
    /** The own generator each console runs on, so an unloaded one is known after a restart too. */
    public final Map<Long, Long> gens = new HashMap<>();
    /** 040 parity2: consoles whose data center is paused: 1 = all of it, 2 = only the hosting deals go on. */
    public final Map<Long, Integer> paused = new HashMap<>();
    /** Money earned and not yet paid out, per owner. */
    public final Map<UUID, Double> due = new HashMap<>();

    public static DcData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(DcData::new, DcData::load), "indcomplex_datacenter");
    }

    public void put(ServerLevel lv, BlockPos pos, DcBlock.Kind kind, int compute, int storage, int ai, int down, int downAi, boolean sw, boolean uplink) {
        if (lv.dimension() != Level.OVERWORLD) return;
        Node n = new Node(kind, compute, storage, ai, down, downAi, sw, uplink);
        if (!n.equals(nodes.put(pos.asLong(), n))) setDirty();
    }

    public void remove(ServerLevel lv, BlockPos pos) {
        if (lv.dimension() == Level.OVERWORLD) { worked.remove(pos.asLong()); paused.remove(pos.asLong()); charge.remove(pos.asLong()); }
        if (lv.dimension() == Level.OVERWORLD && nodes.remove(pos.asLong()) != null) setDirty();
    }

    static DcData load(CompoundTag t, HolderLookup.Provider reg) {
        DcData d = new DcData();
        for (Tag raw : t.getList("nodes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            int k = c.getInt("k");
            if (k < 0 || k >= DcBlock.Kind.values().length) continue;
            d.nodes.put(c.getLong("p"), new Node(DcBlock.Kind.values()[k], c.getInt("c"), c.getInt("s"), c.getInt("a"), c.getInt("x"), c.getInt("xa"), c.getBoolean("sw"), c.getBoolean("up")));
            if (c.getInt("w") > 0) d.worked.put(c.getLong("p"), c.getInt("w"));
            if (c.getInt("b") > 0) d.charge.put(c.getLong("p"), c.getInt("b"));
        }
        Deals.load(t.getList("deals", Tag.TAG_COMPOUND), d.deals);
        Rentals.load(t.getList("rentals", Tag.TAG_COMPOUND), d.rentals);
        for (Tag raw : t.getList("gens", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            d.gens.put(c.getLong("p"), c.getLong("g"));
        }
        CompoundTag still = t.getCompound("paused");   // 040 parity2
        for (String k : still.getAllKeys()) d.paused.put(Long.parseLong(k), still.getInt(k));
        for (Tag raw : t.getList("co", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            d.companies.put(c.getUUID("o"), c.getString("v"));
        }
        for (Tag raw : t.getList("due", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            d.due.put(c.getUUID("o"), c.getDouble("v"));
        }
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag n = new ListTag();
        nodes.forEach((p, v) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("p", p); c.putInt("k", v.kind().ordinal()); c.putInt("c", v.compute()); c.putInt("s", v.storage()); c.putInt("a", v.ai()); c.putInt("x", v.down()); c.putInt("xa", v.downAi()); c.putInt("w", worked.getOrDefault(p, 0)); c.putInt("b", charge.getOrDefault(p, 0));
            c.putBoolean("sw", v.sw()); c.putBoolean("up", v.uplink());
            n.add(c);
        });
        t.put("nodes", n);
        ListTag m = new ListTag();
        due.forEach((o, v) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("o", o); c.putDouble("v", v);
            m.add(c);
        });
        t.put("due", m);
        t.put("deals", Deals.save(deals));
        t.put("rentals", Rentals.save(rentals));
        CompoundTag still = new CompoundTag();
        paused.forEach((k, v) -> still.putInt(Long.toString(k), v));
        if (!still.isEmpty()) t.put("paused", still);
        ListTag co = new ListTag();
        companies.forEach((o, v) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("o", o); c.putString("v", v);
            co.add(c);
        });
        t.put("co", co);
        ListTag g = new ListTag();
        gens.forEach((console, gen) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("p", console); c.putLong("g", gen);
            g.add(c);
        });
        t.put("gens", g);
        return t;
    }
}
