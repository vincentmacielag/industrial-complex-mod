/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * The own ports. A record is never deleted: the warehouse of a port is kept under its id, so a closed port keeps its goods.
 */
public final class PortData extends SavedData {
    public static final String NAME = "indc_ownport";

    public static final class Port {
        public String id = "", account = "", name = "", nation = "";
        public BlockPos office = BlockPos.ZERO;
        public int landmass;
        public boolean open;
        /** A paid licence that rides on this record; a new port of the same owner takes it over for free. */
        public boolean licence;
        /** who paid: gets the port if a company that held it is gone without a trace */
        public UUID boss;
        /** country port id to the sea way from here */
        public final Map<String, List<int[]>> lanes = new LinkedHashMap<>();
    }

    public final Map<String, Port> ports = new LinkedHashMap<>();
    public final Map<UUID, Long> paidDay = new HashMap<>();
    public int next = 1;
    /** Ids start with this; the self-check uses another one so it never meets a real port. */
    String prefix = "port:own";

    public static PortData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PortData::new, PortData::load, null), NAME);
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("next", next);
        ListTag l = new ListTag();
        for (Port p : ports.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", p.id); c.putString("account", p.account); c.putString("name", p.name); c.putString("nation", p.nation);
            c.putLong("office", p.office.asLong()); c.putInt("landmass", p.landmass); c.putBoolean("open", p.open); c.putBoolean("licence", p.licence);
            if (p.boss != null) c.putUUID("boss", p.boss);
            CompoundTag ways = new CompoundTag();
            for (var e : p.lanes.entrySet()) {
                int[] a = new int[e.getValue().size() * 2];
                for (int i = 0; i < e.getValue().size(); i++) { a[2 * i] = e.getValue().get(i)[0]; a[2 * i + 1] = e.getValue().get(i)[1]; }
                ways.putIntArray(e.getKey(), a);
            }
            c.put("lanes", ways);
            l.add(c);
        }
        t.put("ports", l);
        ListTag d = new ListTag();
        for (var e : paidDay.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("who", e.getKey()); c.putLong("day", e.getValue());
            d.add(c);
        }
        t.put("paid", d);
        return t;
    }

    public static PortData load(CompoundTag t, HolderLookup.Provider reg) {
        PortData data = new PortData();
        data.next = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("ports", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Port p = new Port();
            p.id = c.getString("id"); p.account = c.getString("account"); p.name = c.getString("name"); p.nation = c.getString("nation");
            p.office = BlockPos.of(c.getLong("office")); p.landmass = c.getInt("landmass"); p.open = c.getBoolean("open"); p.licence = c.getBoolean("licence");
            if (c.hasUUID("boss")) p.boss = c.getUUID("boss");
            CompoundTag ways = c.getCompound("lanes");
            for (String k : ways.getAllKeys()) {
                int[] a = ways.getIntArray(k);
                List<int[]> pts = new ArrayList<>();
                for (int i = 0; i + 1 < a.length; i += 2) pts.add(new int[]{a[i], a[i + 1]});
                p.lanes.put(k, pts);
            }
            data.ports.put(p.id, p);
        }
        for (Tag x : t.getList("paid", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            data.paidDay.put(c.getUUID("who"), c.getLong("day"));
        }
        return data;
    }
}
