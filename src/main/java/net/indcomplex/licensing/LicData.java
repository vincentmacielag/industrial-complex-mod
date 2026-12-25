/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.licensing;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved licenses: player -> set of "kind:nation" (kind = firearms | ammo), and which licensed player runs which gun machine. */
public final class LicData extends SavedData {
    public final Map<UUID, Set<String>> owned = new HashMap<>();
    public final Map<String, UUID> holders = new HashMap<>();   // "dim|x,y,z" -> player whose license covers that machine

    public static LicData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LicData::new, LicData::load, null), "indc_licensing");
    }
    public boolean has(UUID p, String kind, String nation) { Set<String> s = owned.get(p); return s != null && s.contains(kind + ":" + nation); }
    public void give(UUID p, String kind, String nation) { owned.computeIfAbsent(p, k -> new HashSet<>()).add(kind + ":" + nation); setDirty(); }
    public boolean revoke(UUID p, String kind, String nation) { Set<String> s = owned.get(p); boolean r = s != null && s.remove(kind + ":" + nation); if (r) setDirty(); return r; }
    public Set<String> of(UUID p) { return owned.getOrDefault(p, Set.of()); }

    static LicData load(CompoundTag t, HolderLookup.Provider r) {
        LicData d = new LicData();
        CompoundTag o = t.getCompound("owned");
        for (String k : o.getAllKeys()) {
            try {
                Set<String> s = new HashSet<>();
                ListTag l = o.getList(k, Tag.TAG_STRING);
                for (int i = 0; i < l.size(); i++) s.add(l.getString(i));
                d.owned.put(UUID.fromString(k), s);
            } catch (IllegalArgumentException ignored) {}
        }
        CompoundTag h = t.getCompound("holders");
        for (String k : h.getAllKeys()) { try { d.holders.put(k, UUID.fromString(h.getString(k))); } catch (IllegalArgumentException ignored) {} }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        CompoundTag o = new CompoundTag();
        for (var e : owned.entrySet()) { ListTag l = new ListTag(); for (String s : e.getValue()) l.add(StringTag.valueOf(s)); o.put(e.getKey().toString(), l); }
        t.put("owned", o);
        CompoundTag h = new CompoundTag();
        for (var e : holders.entrySet()) h.putString(e.getKey(), e.getValue().toString());
        t.put("holders", h);
        return t;
    }
}
