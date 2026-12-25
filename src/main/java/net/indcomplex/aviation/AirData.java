/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Which chunks of which airport are already built, and which one-time things (lots, clerks, parked planes) are done. Saved with the world. */
public final class AirData extends SavedData {
    public final Map<String, LongOpenHashSet> built = new HashMap<>();
    /** done also carries the per-airport flags open: pass: kept: blend: */
    public final Set<String> done = new HashSet<>();
    /** airport id -> why its check held it */
    public final Map<String, String> held = new HashMap<>();
    /** airport id -> the airports.json entry it is registered at in this world */
    public final Map<String, String> pin = new HashMap<>();
    /** airport id -> an entry an operator placed (/indc air place); it wins over airports.json */
    public final Map<String, String> placed = new HashMap<>();
    /** For Sale boards of moved lots, still to be taken down */
    public final LongOpenHashSet drop = new LongOpenHashSet();

    public static AirData get(MinecraftServer sv) {
        return sv.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(AirData::new, AirData::load, null), "indc_air");
    }
    /** 040 leadfix: built chunks that were looked over once for plants left on the paving. */
    final Map<String, LongOpenHashSet> swept = new HashMap<>();
    LongOpenHashSet of(String id) { return built.computeIfAbsent(id, k -> new LongOpenHashSet()); }

    static AirData load(CompoundTag t, HolderLookup.Provider p) {
        AirData d = new AirData();
        for (Tag e : t.getList("swept", Tag.TAG_COMPOUND)) d.swept.put(((CompoundTag) e).getString("id"), new LongOpenHashSet(((CompoundTag) e).getLongArray("c")));
        ListTag l = t.getList("built", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); d.built.put(c.getString("id"), new LongOpenHashSet(c.getLongArray("c"))); }
        ListTag n = t.getList("done", Tag.TAG_STRING);
        for (int i = 0; i < n.size(); i++) d.done.add(n.getString(i));
        CompoundTag h = t.getCompound("held"), q = t.getCompound("pin");
        for (String k : h.getAllKeys()) d.held.put(k, h.getString(k));
        for (String k : q.getAllKeys()) d.pin.put(k, q.getString(k));
        for (long k : t.getLongArray("drop")) d.drop.add(k);
        CompoundTag pl = t.getCompound("placed");
        for (String k : pl.getAllKeys()) d.placed.put(k, pl.getString(k));
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        ListTag l = new ListTag();
        for (var e : built.entrySet()) { CompoundTag c = new CompoundTag(); c.putString("id", e.getKey()); c.putLongArray("c", e.getValue().toLongArray()); l.add(c); }
        t.put("built", l);
        ListTag sw = new ListTag();
        for (var e : swept.entrySet()) { CompoundTag c = new CompoundTag(); c.putString("id", e.getKey()); c.putLongArray("c", e.getValue().toLongArray()); sw.add(c); }
        t.put("swept", sw);
        ListTag n = new ListTag();
        for (String s : done) n.add(StringTag.valueOf(s));
        t.put("done", n);
        CompoundTag h = new CompoundTag(), q = new CompoundTag();
        held.forEach(h::putString); pin.forEach(q::putString);
        CompoundTag pl = new CompoundTag();
        placed.forEach(pl::putString);
        t.put("placed", pl);
        t.put("held", h); t.put("pin", q); t.putLongArray("drop", drop.toLongArray());
        return t;
    }
}
