/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;

import java.util.*;

import static net.indcomplex.machine.MachineType.*;

public final class Sizing {
    private Sizing() {}
    private static final Map<String, PartSize> JOB = new HashMap<>();
    private static final Map<String, Set<MachineType>> ONLY = new HashMap<>();
    private static final EnumMap<MachineType, PartSize> MAX = new EnumMap<>(MachineType.class);
    /** New bigger machines run small parts a bit slower (each size step below their limit). Old machines keep their numbers. */
    private static final EnumSet<MachineType> SIZE_AWARE = EnumSet.of(LATHE_15, BIG_BORE_LATHE, VTL, MILL_50, GANTRY_MILL, FIVE_AXIS_LARGE, WATERJET, WELD_CELL, FORGING_PRESS);

    public static void job(String id, PartSize s) { JOB.put(id, s); }
    public static void only(String id, MachineType... types) { ONLY.put(id, EnumSet.copyOf(Arrays.asList(types))); }

    static {
        for (MachineType t : MachineType.values()) MAX.put(t, PartSize.XL);
        mx(PartSize.M, MANUAL_LATHE, MANUAL_MILL, TOOLROOM_LATHE, GANG_LATHE, DRILL_TAP, FIVE_AXIS_SMALL, COMPACT_LASER, WIRE_EDM, SURFACE_GRINDER, BAND_SAW, INJECTION_MOLDER);
        mx(PartSize.S, BENCH_LATHE, BENCH_MILL, SWISS_LATHE);
        mx(PartSize.L, CNC_LATHE, CNC_MILL, FIVE_AXIS_MILL, LASER_CUTTER, PLASMA_TABLE, SINKER_EDM, CYL_GRINDER, PRESS_BRAKE, GEAR_HOBBER, TUBE_BENDER, HEAT_OVEN, CNC_ROUTER);
        // old jobs
        for (String s : new String[]{"cartridge_case", "bushing", "trigger_group", "bracket", "gear", "pistol_slide"}) JOB.put(s, PartSize.S);
        for (String s : new String[]{"hull_plate", "frame_rail", "body_panel", "heat_shield_panel", "combustion_chamber", "turbopump_housing"}) JOB.put(s, PartSize.L);
    }
    private static void mx(PartSize s, MachineType... ts) { for (MachineType t : ts) MAX.put(t, s); }

    public static PartSize of(Job j) { return JOB.getOrDefault(j.id(), PartSize.M); }
    public static PartSize max(MachineType t) { return MAX.getOrDefault(t, PartSize.XL); }
    public static boolean fits(MachineType t, Job j) { return of(j).ordinal() <= max(t).ordinal(); }
    /** Machine-specific jobs (wire vs sinker EDM, surface vs cylindrical grinder). */
    public static boolean allowed(MachineType t, Job j) { Set<MachineType> o = ONLY.get(j.id()); return o == null || o.contains(t); }

    /** Plain words for the screen when a job does not fit; null when it does. */
    public static String why(MachineType t, Job j) {
        if (fits(t, j)) return null;
        MachineType best = null;
        for (MachineType m : MachineType.values())
            if (m.kind == t.kind && m.canRun(j) && fits(m, j) && (best == null || m.price < best.price)) best = m;
        return best == null ? "Too big for this machine: " + of(j).tag + " part, limit " + max(t).tag + "."
                : "Too big for this machine: needs a " + best.display + " or larger.";
    }

    /** Speed factor for running a job on this machine (1 for old machines). */
    public static float speedMult(MachineType t, Job j) {
        if (j == null || !SIZE_AWARE.contains(t)) return 1f;
        int gap = max(t).ordinal() - of(j).ordinal();
        return gap <= 0 ? 1f : Math.max(0.65f, 1f - 0.12f * gap);
    }

    /** Machines of the same family, smallest to largest limit (compare screen "size limit" ordering). */
    public static List<MachineType> family(MachineType.Kind k) {
        List<MachineType> out = new ArrayList<>();
        for (MachineType t : MachineType.values()) if (t.kind == k && Jobs.forMachine(t) != null) out.add(t);
        return out;
    }
}
