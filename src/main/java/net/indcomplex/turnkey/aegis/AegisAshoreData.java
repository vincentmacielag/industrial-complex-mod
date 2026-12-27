/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.aegis;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent registry of all built Aegis Ashore Coastal Defense Stations (both player-owned and Valemont US coastal sites).
 * Automatically links every active Aegis Ashore station's SPY-6 radar (1,150 blocks) and VLS/LRASM/JASSM batteries
 * into the owner's / Valemont's Aegis CEC Network!
 */
public final class AegisAshoreData extends SavedData {
    public static final int MAX_SM6 = 32;
    public static final int MAX_LRASM = 16;
    public static final int MAX_JASSM = 12;

    public static final class Station {
        public String id = "";
        public String name = "Aegis Ashore";
        public UUID owner;           // null for Valemont NPC coastal station
        public String company = "";
        public String faction = "player"; // "player" or "valemont"
        public int claimId = -1;
        public BlockPos origin = BlockPos.ZERO;
        public BlockPos deckhousePos = BlockPos.ZERO;
        public BlockPos consolePos = BlockPos.ZERO;
        public BlockPos aaPadPos = BlockPos.ZERO;
        public BlockPos asmPadPos = BlockPos.ZERO;
        public BlockPos groundPadPos = BlockPos.ZERO;
        public int sm6Ammo = MAX_SM6;
        public int lrasmAmmo = MAX_LRASM;
        public int jassmAmmo = MAX_JASSM;
        public boolean radarActive = true;
        public long builtDay;

        public String networkKey() {
            if ("valemont".equals(faction) && owner == null) return "nation:valemont";
            if (company != null && !company.isEmpty()) return "c:" + company;
            return owner != null ? "p:" + owner : "nation:valemont";
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("id", id);
            t.putString("name", name);
            if (owner != null) t.putUUID("owner", owner);
            t.putString("co", company == null ? "" : company);
            t.putString("fac", faction == null ? "player" : faction);
            t.putInt("claim", claimId);
            t.putLong("orig", origin.asLong());
            t.putLong("deck", deckhousePos.asLong());
            t.putLong("con", consolePos.asLong());
            t.putLong("aa", aaPadPos.asLong());
            t.putLong("asm", asmPadPos.asLong());
            t.putLong("gnd", groundPadPos.asLong());
            t.putInt("sm6", sm6Ammo);
            t.putInt("lrasm", lrasmAmmo);
            t.putInt("jassm", jassmAmmo);
            t.putBoolean("rad", radarActive);
            t.putLong("day", builtDay);
            return t;
        }

        public static Station load(CompoundTag t) {
            Station s = new Station();
            s.id = t.getString("id");
            s.name = t.getString("name");
            if (t.hasUUID("owner")) s.owner = t.getUUID("owner");
            s.company = t.getString("co");
            s.faction = t.contains("fac") ? t.getString("fac") : "player";
            s.claimId = t.getInt("claim");
            s.origin = BlockPos.of(t.getLong("orig"));
            s.deckhousePos = BlockPos.of(t.getLong("deck"));
            s.consolePos = BlockPos.of(t.getLong("con"));
            s.aaPadPos = BlockPos.of(t.getLong("aa"));
            s.asmPadPos = BlockPos.of(t.getLong("asm"));
            s.groundPadPos = BlockPos.of(t.getLong("gnd"));
            s.sm6Ammo = t.contains("sm6") ? t.getInt("sm6") : MAX_SM6;
            s.lrasmAmmo = t.contains("lrasm") ? t.getInt("lrasm") : MAX_LRASM;
            s.jassmAmmo = t.contains("jassm") ? t.getInt("jassm") : MAX_JASSM;
            s.radarActive = !t.contains("rad") || t.getBoolean("rad");
            s.builtDay = t.getLong("day");
            return s;
        }
    }

    public final Map<String, Station> stations = new LinkedHashMap<>();

    public static AegisAshoreData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(AegisAshoreData::new, AegisAshoreData::load, null), "indcomplex_aegis_ashore");
    }

    public Station byClaim(int claimId) {
        for (Station s : stations.values()) if (s.claimId == claimId) return s;
        return null;
    }

    public void add(Station st) {
        stations.put(st.id, st);
        setDirty();
    }

    public void remove(String id) {
        if (stations.remove(id) != null) setDirty();
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        ListTag list = new ListTag();
        for (Station s : stations.values()) list.add(s.save());
        t.put("stations", list);
        return t;
    }

    private static AegisAshoreData load(CompoundTag t, HolderLookup.Provider p) {
        AegisAshoreData d = new AegisAshoreData();
        for (Tag x : t.getList("stations", Tag.TAG_COMPOUND)) {
            Station s = Station.load((CompoundTag) x);
            if (!s.id.isEmpty()) d.stations.put(s.id, s);
        }
        return d;
    }
}
