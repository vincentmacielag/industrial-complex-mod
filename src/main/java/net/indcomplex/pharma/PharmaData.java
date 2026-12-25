/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved pharma state: looted cabinets and when they restock (world game time), placed pharmacies / HQs / labs, handled settlements. */
public final class PharmaData extends SavedData {
    public static final class Placed {
        public String kind = "pharmacy", company = ""; public long centre; public int[] box = new int[6]; public boolean hasBox;
        public BoundingBox box() { return new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]); }
        public BlockPos pos() { return BlockPos.of(centre); }
    }
    /** cabinet block pos -> game time it refills. Present = looted. */
    public final Map<Long, Long> restock = new HashMap<>();
    public final List<Placed> placed = new ArrayList<>();
    public final Set<String> done = new HashSet<>();
    public final Set<Integer> labs = new HashSet<>();   // underworld site ids of my drug labs
    public final Set<String> hqBuilt = new HashSet<>();  // company ids with a built HQ

    public static PharmaData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PharmaData::new, PharmaData::load, null), "indc_pharma");
    }
    public Placed hqAt(BlockPos p) {
        for (Placed q : placed) if (q.kind.equals("hq") && q.hasBox && q.box().isInside(p)) return q;
        return null;
    }
    public Placed hqOf(String company) { for (Placed q : placed) if (q.kind.equals("hq") && q.company.equals(company)) return q; return null; }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag r = new ListTag();
        for (var e : restock.entrySet()) { CompoundTag c = new CompoundTag(); c.putLong("p", e.getKey()); c.putLong("t", e.getValue()); r.add(c); }
        t.put("restock", r);
        ListTag pl = new ListTag();
        for (Placed p : placed) { CompoundTag c = new CompoundTag(); c.putString("k", p.kind); c.putString("c", p.company); c.putLong("p", p.centre); c.putBoolean("hb", p.hasBox); c.putIntArray("b", p.box); pl.add(c); }
        t.put("placed", pl);
        ListTag d = new ListTag(); for (String s : done) d.add(net.minecraft.nbt.StringTag.valueOf(s)); t.put("done", d);
        t.putIntArray("labs", labs.stream().mapToInt(i -> i).toArray());
        ListTag h = new ListTag(); for (String s : hqBuilt) h.add(net.minecraft.nbt.StringTag.valueOf(s)); t.put("hqb", h);
        return t;
    }
    public static PharmaData load(CompoundTag t, HolderLookup.Provider reg) {
        PharmaData d = new PharmaData();
        for (Tag x : t.getList("restock", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.restock.put(c.getLong("p"), c.getLong("t")); }
        for (Tag x : t.getList("placed", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; Placed p = new Placed();
            p.kind = c.getString("k"); p.company = c.getString("c"); p.centre = c.getLong("p"); p.hasBox = c.getBoolean("hb");
            int[] b = c.getIntArray("b"); if (b.length == 6) p.box = b; d.placed.add(p);
        }
        for (Tag x : t.getList("done", Tag.TAG_STRING)) d.done.add(x.getAsString());
        for (int i : t.getIntArray("labs")) d.labs.add(i);
        for (Tag x : t.getList("hqb", Tag.TAG_STRING)) d.hqBuilt.add(x.getAsString());
        d.hqBuilt.removeIf(c -> d.placed.stream().noneMatch(p -> "hq".equals(p.kind) && c.equals(p.company)));   // skipped by an older version: try again
        return d;
    }
}
