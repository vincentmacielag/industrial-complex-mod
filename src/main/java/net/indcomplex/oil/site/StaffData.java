/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

public final class StaffData extends SavedData {
    public static final class Crew {
        /** bits by Role ordinal: on the pay roll */
        public int hired, waiting;
        /** paid ticks of site time left, and periods paid (for wages that do not divide by 20), per Role ordinal */
        public final int[] left = new int[Role.values().length], periods = new int[Role.values().length];
        /** the driver's last sale in plain words */
        public String lastSale = "";

        public boolean has(Role r) { return (hired & 1 << r.ordinal()) != 0; }
        public boolean waits(Role r) { return (waiting & 1 << r.ordinal()) != 0; }
    }

    private final Map<String, Crew> crews = new LinkedHashMap<>();

    public static StaffData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(StaffData::new, StaffData::load, null), "indc_oil_staff");
    }

    public Crew crew(String plot) { return crews.computeIfAbsent(plot, k -> new Crew()); }

    public void forget(String plot) { if (crews.remove(plot) != null) setDirty(); }

    public static CompoundTag write(Crew c) {
        CompoundTag t = new CompoundTag();
        t.putInt("hired", c.hired); t.putInt("waiting", c.waiting); t.putString("lastSale", c.lastSale);
        t.putIntArray("left", c.left.clone()); t.putIntArray("periods", c.periods.clone());
        return t;
    }

    public static Crew read(CompoundTag t) {
        Crew c = new Crew();
        c.hired = t.getInt("hired"); c.waiting = t.getInt("waiting"); c.lastSale = t.getString("lastSale");
        int[] l = t.getIntArray("left"), p = t.getIntArray("periods");
        System.arraycopy(l, 0, c.left, 0, Math.min(l.length, c.left.length));
        System.arraycopy(p, 0, c.periods, 0, Math.min(p.length, c.periods.length));
        return c;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        crews.forEach((k, c) -> all.put(k, write(c)));
        t.put("crews", all);
        return t;
    }

    public static StaffData load(CompoundTag t, HolderLookup.Provider reg) {
        StaffData d = new StaffData();
        CompoundTag all = t.getCompound("crews");
        for (String k : all.getAllKeys()) d.crews.put(k, read(all.getCompound(k)));
        return d;
    }
}
