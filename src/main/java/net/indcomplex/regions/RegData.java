/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Persistent state: places known to exist (generated), and per player which ones they have discovered. */
public final class RegData extends SavedData {
    public record Entry(String id, int x, int z) {
        public CompoundTag tag() { CompoundTag t = new CompoundTag(); t.putString("id", id); t.putInt("x", x); t.putInt("z", z); return t; }
        static Entry of(CompoundTag t) { return new Entry(t.getString("id"), t.getInt("x"), t.getInt("z")); }
        public double dist(double px, double pz) { return Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz)); }
    }
    public final List<Entry> places = new ArrayList<>();
    public final Map<UUID, List<Entry>> found = new HashMap<>();

    public static RegData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RegData::new, RegData::load, null), "indcomplex_regions");
    }
    static RegData load(CompoundTag t, HolderLookup.Provider r) {
        RegData d = new RegData();
        ListTag l = t.getList("places", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) d.places.add(Entry.of(l.getCompound(i)));
        CompoundTag f = t.getCompound("found");
        for (String k : f.getAllKeys()) {
            try {
                UUID u = UUID.fromString(k);
                ListTag fl = f.getList(k, Tag.TAG_COMPOUND);
                List<Entry> es = new ArrayList<>();
                for (int i = 0; i < fl.size(); i++) es.add(Entry.of(fl.getCompound(i)));
                d.found.put(u, es);
            } catch (IllegalArgumentException ignored) {}
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(); for (Entry e : places) l.add(e.tag()); t.put("places", l);
        CompoundTag f = new CompoundTag();
        for (var en : found.entrySet()) { ListTag fl = new ListTag(); for (Entry e : en.getValue()) fl.add(e.tag()); f.put(en.getKey().toString(), fl); }
        t.put("found", f);
        return t;
    }
    /** Record a generated place (deduped within 48 blocks of the same id). */
    public void addPlace(Entry e) {
        for (Entry p : places) if (p.id.equals(e.id) && p.dist(e.x, e.z) < 48) return;
        places.add(e); setDirty();
    }
    public List<Entry> of(UUID u) { return found.computeIfAbsent(u, k -> new ArrayList<>()); }
    public boolean knows(UUID u, String id, int x, int z) {
        for (Entry e : of(u)) if (e.id.equals(id) && e.dist(x, z) < 160) return true;
        return false;
    }
    public boolean discover(UUID u, Entry e) {
        if (knows(u, e.id, e.x, e.z)) return false;
        of(u).add(e); setDirty(); return true;
    }
}
