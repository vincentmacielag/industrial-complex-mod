/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.campus.Account;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

public final class InstallData extends SavedData {
    public static final class Line {
        public int id, site, order, slot;     // site = standing or ordered construction site; else campus order + slot
        public String piece = "", spot = "", item = "", why = "";
        /** 042: part of a whole operations room: one line in the chat for all of it */
        public boolean room;
        /** 043: what was bought together, so the messages can count: "5 of 12" */
        public int batch;
        public long paid;                      // list price plus installation fee
        public Account account;
    }
    public int nextId = 1;
    public final Map<Integer, int[]> batches = new LinkedHashMap<>();
    void batch(java.util.Collection<Line> bought) {
        int id = batches.keySet().stream().max(Integer::compare).orElse(0) + 1;
        for (Line l : bought) l.batch = id;
        if (!bought.isEmpty()) batches.put(id, new int[]{bought.size(), 0});
    }
    public final Map<Integer, Line> lines = new LinkedHashMap<>();

    public static InstallData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(InstallData::new, InstallData::load), "indcomplex_turnkey");
    }

    static InstallData load(CompoundTag t, HolderLookup.Provider reg) {
        InstallData d = new InstallData();
        d.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("lines", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Line l = new Line();
            l.id = c.getInt("id"); l.site = c.getInt("site"); l.order = c.getInt("order"); l.slot = c.getInt("slot");
            l.piece = c.getString("piece"); l.spot = c.getString("spot"); l.item = c.getString("item"); l.why = c.getString("why"); l.room = c.getBoolean("room"); l.batch = c.getInt("batch");
            l.paid = c.getLong("paid"); l.account = Account.load(c.getCompound("account"));
            d.lines.put(l.id, l);
        }
        for (Tag x : t.getList("batches", Tag.TAG_INT_ARRAY)) { int[] b = ((net.minecraft.nbt.IntArrayTag) x).getAsIntArray(); d.batches.put(b[0], new int[]{b[1], b[2]}); }
        Map<String, java.util.List<Line>> old = new LinkedHashMap<>();
        for (Line l : d.lines.values()) if (l.batch == 0 && !l.room) old.computeIfAbsent(l.order + ":" + l.site, k -> new java.util.ArrayList<>()).add(l);
        old.values().forEach(d::batch);
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("next", nextId);
        ListTag all = new ListTag();
        for (Line l : lines.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", l.id); c.putInt("site", l.site); c.putInt("order", l.order); c.putInt("slot", l.slot);
            c.putString("piece", l.piece); c.putString("spot", l.spot); c.putString("item", l.item); c.putString("why", l.why); if (l.room) c.putBoolean("room", true); if (l.batch != 0) c.putInt("batch", l.batch);
            c.putLong("paid", l.paid); c.put("account", l.account.save());
            all.add(c);
        }
        t.put("lines", all);
        ListTag b = new ListTag();
        batches.forEach((id, n) -> b.add(new net.minecraft.nbt.IntArrayTag(new int[]{id, n[0], n[1]})));
        t.put("batches", b);
        return t;
    }
}
