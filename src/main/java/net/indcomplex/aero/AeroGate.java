/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aero;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.PropertyExt;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.ChatFormatting;

import java.util.EnumMap;
import java.util.Map;

/** Lot-size gating of the aerospace machines: aircraft parts + engine assembly need an Industrial Complex lot, test stands a test site, the final jig a hangar. */
public final class AeroGate {
    private AeroGate() {}
    private static final Map<MachineType, Integer> NEED = new EnumMap<>(MachineType.class);
    static {
        NEED.put(MachineType.AEROSTRUCTURE_HALL, 4);
        NEED.put(MachineType.JET_ENGINE_ASSEMBLY_STAND, 4);
        NEED.put(MachineType.ROCKET_ENGINE_ASSEMBLY_CELL, 4);
        NEED.put(MachineType.ENGINE_TEST_CELL, 5);
        NEED.put(MachineType.STATIC_FIRE_STAND, 5);
        NEED.put(MachineType.AIRCRAFT_FINAL_ASSEMBLY_JIG, 6);
        // 043 defense_industry: lot rank 4 (Armor Plant, Weapons Plant, Complex, Jet Plant or Rocket Factory)
        NEED.put(MachineType.HEAVY_VEHICLE_LINE, 4);
        NEED.put(MachineType.GUN_BARREL_LINE, 4);
        NEED.put(MachineType.OPTICS_CLEAN_ROOM, 4);
    }
    /** Op test switch: /indc aero lotbypass. */
    public static volatile boolean bypass;

    public static int needRank(MachineType t) { return NEED.getOrDefault(t, 0); }
    static String an(String w) { return ("AEIOU".indexOf(w.charAt(0)) >= 0 ? "an " : "a ") + w; }
    public static String lotName(int rank) {
        return switch (rank) { case 4 -> "Industrial Complex"; case 5 -> "Engine Test Site"; case 6 -> "Aircraft Hangar"; case 7 -> "Aerospace Plant"; default -> rank == 3 ? "Factory" : "bigger"; };
    }
    /** "Needs an Industrial Complex lot or bigger (...)" or null for machines with no lot rule. Same text on client and server. */
    public static String needText(MachineType t) {
        int n = needRank(t);
        if (n == 0) return null;
        return "Needs " + an(lotName(n)) + " lot or bigger: it will not run on a smaller plot";
    }

    private static final Map<Long, Long> WARNED = new java.util.HashMap<>();

    /** Server side: true when this machine stands on a lot that is too small (or on no lot). */
    public static boolean blocked(ProductionMachineBlockEntity be) {
        int need = needRank(be.machineType());
        if (need == 0 || bypass || !(be.getLevel() instanceof ServerLevel sl)) return false;
        String kind;
        try { kind = PropertyExt.kindAt(sl, be.getBlockPos()); } catch (Throwable t) { return false; }
        int have = PropertyExt.rank(kind);
        if (have >= need) return false;
        if (net.indcomplex.estate.Buildings.plant(sl, be.getBlockPos(), need)) return false;
        if (be.machineType() == MachineType.ENGINE_TEST_CELL && net.indcomplex.estate.Buildings.jetPlant(sl, be.getBlockPos())) return false;
        if (be.machineType() == MachineType.STATIC_FIRE_STAND && net.indcomplex.space.site.TestSite.standAllowed(sl, be.getBlockPos())) return false;
        long now = sl.getGameTime(), key = be.getBlockPos().asLong();
        Long last = WARNED.get(key);
        if (last == null || now - last > 600) {
            WARNED.put(key, now);
            String where = kind == null ? "no lot" : "a " + PropertyExt.label(kind) + " lot";
            Component msg = Component.literal("The " + be.machineType().display + " stands on " + where + ". It needs " + an(lotName(need)) + " lot or bigger to run.").withStyle(ChatFormatting.GOLD);
            for (ServerPlayer p : sl.players()) if (p.blockPosition().distSqr(be.getBlockPos()) < 24 * 24) p.sendSystemMessage(msg);
        }
        return true;
    }
}
