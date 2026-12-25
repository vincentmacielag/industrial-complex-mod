/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import net.indcomplex.machine.MachineType.Kind;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Speed bonus of the aerospace crew: hired welders and aircraft technicians tending a machine, and welding / assembly robots standing next to it. */
public final class AeroBoost {
    private AeroBoost() {}
    /** controller pos -> {welding robot last seen (game time), assembly robot last seen}. Filled by AeroRobotBE. */
    static final Map<Long, long[]> ROBOTS = new ConcurrentHashMap<>();
    private static final Map<Long, long[]> CACHE = new ConcurrentHashMap<>();   // pos -> {time, value}
    public static final String WELDER = "welder", TECH = "aircraft_tech";

    static boolean weldWork(Kind k) { return k == Kind.WELD || k == Kind.AEROFAB || k == Kind.ROCKASM || k == Kind.JIG || k == Kind.ASSEMBLY || k == Kind.VEHICLE || k == Kind.MUNITIONS; }
    static boolean techWork(Kind k) { return k == Kind.AEROFAB || k == Kind.JETASM || k == Kind.ROCKASM || k == Kind.JIG || k == Kind.TEST || k == Kind.FIRE || k == Kind.ASSEMBLY || k == Kind.VEHICLE || k == Kind.MUNITIONS || k == Kind.PHARMA; }

    /** Product of the crew factors for this machine (1 = nobody helping). Server side; cached for 2 seconds. */
    public static float crew(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return 1f;
        Kind k = be.machineType().kind;
        if (!weldWork(k) && !techWork(k)) return 1f;
        long key = be.getBlockPos().asLong(), now = sl.getGameTime();
        long[] c = CACHE.get(key);
        if (c != null && now - c[0] < 40 && now >= c[0]) return Float.intBitsToFloat((int) c[1]);
        float f = 1f;
        long[] r = ROBOTS.get(key);
        if (r != null) {
            if (now - r[0] < 100 && weldWork(k)) f *= 1.30f;
            if (now - r[1] < 100 && techWork(k)) f *= 1.30f;
        }
        boolean welder = false, tech = false;
        for (IndustrialNpc n : sl.getEntitiesOfClass(IndustrialNpc.class, new AABB(be.getBlockPos()).inflate(24))) {
            if (!be.getBlockPos().equals(n.machinePos())) continue;
            if (n.role().equals(WELDER)) welder = true;
            if (n.role().equals(TECH)) tech = true;
        }
        if (welder && weldWork(k)) f *= 1.35f;
        if (tech && techWork(k)) f *= 1.35f;
        f = Math.min(f, 2.5f);
        if (c == null || Float.intBitsToFloat((int) c[1]) != f) net.indcomplex.IndComplex.LOG.info("aero: crew speed x{} on {} at {}", f, be.machineType().id, be.getBlockPos().toShortString());
        CACHE.put(key, new long[]{now, Float.floatToIntBits(f)});
        return f;
    }
}
