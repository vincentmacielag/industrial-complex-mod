/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved state: smashed cases waiting to restock, insurgent camps (with guard respawn timers), shops built, flags. */
public final class CrimeData extends SavedData {
    public static final class Regen { public long pos; public String kind; public long due; }
    public static final class Camp { public long centre; public long[] slotDue = new long[6]; public String name = ""; }
    public static final class Shop { public long front; public String type = ""; public String nation = ""; public long robbedUntil; }

    public final List<Regen> regens = new ArrayList<>();
    public final List<Camp> camps = new ArrayList<>();
    public final List<Shop> shops = new ArrayList<>();
    public final Set<String> flags = new HashSet<>();

    public static CrimeData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CrimeData::new, CrimeData::load, null), "indc_crime");
    }
    public boolean flag(String k) { return flags.contains(k); }
    public void setFlag(String k) { if (flags.add(k)) setDirty(); }
    public Camp campAt(BlockPos p) { for (Camp c : camps) if (c.centre == p.asLong()) return c; return null; }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag r = new ListTag();
        for (Regen x : regens) { CompoundTag c = new CompoundTag(); c.putLong("p", x.pos); c.putString("k", x.kind); c.putLong("d", x.due); r.add(c); }
        t.put("regens", r);
        ListTag cs = new ListTag();
        for (Camp x : camps) { CompoundTag c = new CompoundTag(); c.putLong("c", x.centre); c.putLongArray("s", x.slotDue); c.putString("n", x.name); cs.add(c); }
        t.put("camps", cs);
        ListTag sh = new ListTag();
        for (Shop x : shops) { CompoundTag c = new CompoundTag(); c.putLong("f", x.front); c.putString("t", x.type); c.putString("n", x.nation); c.putLong("r", x.robbedUntil); sh.add(c); }
        t.put("shops", sh);
        ListTag fl = new ListTag();
        for (String f : flags) { CompoundTag c = new CompoundTag(); c.putString("f", f); fl.add(c); }
        t.put("flags", fl);
        return t;
    }
    static CrimeData load(CompoundTag t, HolderLookup.Provider reg) {
        CrimeData d = new CrimeData();
        for (var e : t.getList("regens", 10)) { CompoundTag c = (CompoundTag) e; Regen x = new Regen(); x.pos = c.getLong("p"); x.kind = c.getString("k"); x.due = c.getLong("d"); d.regens.add(x); }
        for (var e : t.getList("camps", 10)) {
            CompoundTag c = (CompoundTag) e; Camp x = new Camp(); x.centre = c.getLong("c"); x.name = c.getString("n");
            long[] s = c.getLongArray("s"); System.arraycopy(s, 0, x.slotDue, 0, Math.min(s.length, x.slotDue.length)); d.camps.add(x);
        }
        for (var e : t.getList("shops", 10)) { CompoundTag c = (CompoundTag) e; Shop x = new Shop(); x.front = c.getLong("f"); x.type = c.getString("t"); x.nation = c.getString("n"); x.robbedUntil = c.getLong("r"); d.shops.add(x); }
        for (var e : t.getList("flags", 10)) d.flags.add(((CompoundTag) e).getString("f"));
        return d;
    }
}
