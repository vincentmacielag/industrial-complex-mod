/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.groundpatrol;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent registry of player-owned ground vehicles stationed at facilities, military bases,
 * shipyards, and Aegis Ashore stations — with per-vehicle Posture, ROE, and daily crew wages.
 * Unpaid wages safely pause the crew without ever deleting vehicles!
 */
public final class PatrolData extends SavedData {

    public enum Posture {
        GUARD_POST("Guard Post"),
        PERIMETER_PATROL("Perimeter Patrol"),
        QRF_ESCORT("QRF / Escort");
        public final String label;
        Posture(String label) { this.label = label; }
        public Posture next() { Posture[] v = values(); return v[(ordinal() + 1) % v.length]; }
        public static Posture byName(String s) {
            for (Posture p : values()) if (p.name().equalsIgnoreCase(s)) return p;
            return PERIMETER_PATROL;
        }
    }

    public enum Roe {
        HOLD_FIRE("Hold Fire"),
        DEFEND_ONLY("Defend Only"),
        FREE_FIRE("Free Fire");
        public final String label;
        Roe(String label) { this.label = label; }
        public Roe next() { Roe[] v = values(); return v[(ordinal() + 1) % v.length]; }
        public static Roe byName(String s) {
            for (Roe r : values()) if (r.name().equalsIgnoreCase(s)) return r;
            return DEFEND_ONLY;
        }
    }

    /** Catalog entry for supported stationed ground military vehicles (supports both built-in & expanded vehicle IDs). */
    public record VehicleSpec(
            String id, String label, String fallbackEntity,
            long buyCost, long dailyWage, int range, float damage, int fireCdTicks, double patrolSpeed
    ) {}

    public static final List<VehicleSpec> CATALOG = List.of(
            new VehicleSpec("tank",     "M1 Abrams MBT",       "tank", 280_000L, 4_200L, 72, 26f, 45, 0.24),
            new VehicleSpec("apc",      "Stryker APC",         "apc",  145_000L, 2_400L, 58, 12f, 18, 0.34),
            new VehicleSpec("ifv_w",    "Bradley IFV",         "apc",  210_000L, 3_200L, 66, 18f, 22, 0.30),
            new VehicleSpec("mrap_w",   "JLTV / MRAP",         "apc",  110_000L, 1_800L, 50, 10f, 16, 0.38),
            new VehicleSpec("shorad_w", "M-SHORAD Air Def",    "apc",  260_000L, 3_600L, 84, 20f, 30, 0.28),
            new VehicleSpec("laser_w",  "DE M-SHORAD Laser",   "apc",  340_000L, 4_500L, 88, 22f, 20, 0.28),
            new VehicleSpec("tank_e",   "T-90M / Type 99 MBT", "tank", 240_000L, 3_600L, 64, 24f, 50, 0.22),
            new VehicleSpec("ifv_e",    "BMP-3 IFV",           "apc",  175_000L, 2_700L, 58, 15f, 24, 0.29),
            new VehicleSpec("mrap_e",   "Tigr MRAP",           "apc",   95_000L, 1_500L, 46,  9f, 18, 0.36),
            new VehicleSpec("shorad_e", "Pantsir SHORAD",      "apc",  225_000L, 3_100L, 74, 18f, 34, 0.26)
    );

    public static VehicleSpec spec(String id) {
        for (VehicleSpec s : CATALOG) if (s.id.equalsIgnoreCase(id)) return s;
        return CATALOG.get(0);
    }

    public static final class StationedVehicle {
        public String id = "";
        public UUID owner;
        public String company = "";
        public String vehicleType = "apc";
        public String facilityId = "";
        public String facilityName = "Facility";
        public BlockPos homePos = BlockPos.ZERO;
        public BlockPos lastPos = null;
        public int radius = 24;
        public boolean pinnedPost = false;
        public Posture posture = Posture.PERIMETER_PATROL;
        public Roe roe = Roe.DEFEND_ONLY;
        public long dailyWage = 2_400L;
        public boolean paused = false;
        public String pauseReason = "";
        public long lastPaidDay = 0;
        public UUID entityUuid;
        public int waypointIdx = 0;
        public int fireCd = 0;
        // transient runtime cache & stuck-detection state (not saved)
        public BlockPos cachedAnchorPad;
        public BlockPos cachedAnchorHome;
        public boolean cachedAnchorPinned;
        public int cachedAnchorRadius;
        public long cachedAnchorTick = Long.MIN_VALUE;
        public int stuckTicks = 0;
        public double lastProgressX = Double.NaN, lastProgressZ = Double.NaN;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("id", id);
            if (owner != null) t.putUUID("owner", owner);
            t.putString("co", company == null ? "" : company);
            t.putString("type", vehicleType);
            t.putString("facId", facilityId);
            t.putString("facName", facilityName);
            t.putLong("home", homePos.asLong());
            if (lastPos != null) t.putLong("last", lastPos.asLong());
            t.putInt("rad", radius);
            t.putBoolean("pin", pinnedPost);
            t.putString("post", posture.name());
            t.putString("roe", roe.name());
            t.putLong("wage", dailyWage);
            t.putBoolean("paused", paused);
            t.putString("reason", pauseReason == null ? "" : pauseReason);
            t.putLong("paidDay", lastPaidDay);
            if (entityUuid != null) t.putUUID("ent", entityUuid);
            return t;
        }

        public static StationedVehicle load(CompoundTag t) {
            StationedVehicle v = new StationedVehicle();
            v.id = t.getString("id");
            if (t.hasUUID("owner")) v.owner = t.getUUID("owner");
            v.company = t.getString("co");
            v.vehicleType = t.contains("type") ? t.getString("type") : "apc";
            v.facilityId = t.getString("facId");
            v.facilityName = t.getString("facName");
            v.homePos = BlockPos.of(t.getLong("home"));
            if (t.contains("last")) v.lastPos = BlockPos.of(t.getLong("last"));
            v.radius = Math.max(8, t.getInt("rad"));
            v.pinnedPost = t.getBoolean("pin");
            v.posture = Posture.byName(t.getString("post"));
            v.roe = Roe.byName(t.getString("roe"));
            v.dailyWage = Math.max(500L, t.getLong("wage"));
            v.paused = t.getBoolean("paused");
            v.pauseReason = t.getString("reason");
            v.lastPaidDay = t.getLong("paidDay");
            if (t.hasUUID("ent")) v.entityUuid = t.getUUID("ent");
            return v;
        }
    }

    public final Map<String, StationedVehicle> vehicles = new LinkedHashMap<>();

    public static PatrolData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(PatrolData::new, PatrolData::load, null), "indcomplex_ground_patrol");
    }

    public void put(StationedVehicle v) {
        vehicles.put(v.id, v);
        setDirty();
    }

    public void remove(String id) {
        if (vehicles.remove(id) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        ListTag list = new ListTag();
        for (StationedVehicle v : vehicles.values()) list.add(v.save());
        t.put("vehicles", list);
        return t;
    }

    private static PatrolData load(CompoundTag t, HolderLookup.Provider p) {
        PatrolData d = new PatrolData();
        for (Tag x : t.getList("vehicles", Tag.TAG_COMPOUND)) {
            StationedVehicle v = StationedVehicle.load((CompoundTag) x);
            if (!v.id.isEmpty()) d.vehicles.put(v.id, v);
        }
        return d;
    }
}
