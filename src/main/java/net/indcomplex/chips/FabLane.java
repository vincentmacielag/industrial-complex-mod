/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.chips;

import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachineType;

import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

public final class FabLane {
    private FabLane() {}

    public static boolean on() { return Lanes.on("fab"); }

    private static final Set<String> NEW_IMPORTS = Set.of("processor_chip", "ai_chip", "accelerator_card");
    private static final Set<String> JOBS = Set.of("sawn_wafer_saw", "processor_euv_wafer", "ai_euv_wafer", "processor_chip_euv", "ai_chip_euv");

    private static String path(String id) { return id.substring(id.indexOf(':') + 1); }

    public static boolean soldByVoltWire(String id) {
        if (!id.startsWith("indcomplex:") || !on()) return false;
        return NEW_IMPORTS.contains(path(id)) || id.equals("indcomplex:tin_cartridge");
    }

    public static boolean keepsFee(String item) { return NEW_IMPORTS.contains(path(item)); }

    public static boolean scannerChip(String item) { return on() && (path(item).equals("processor_chip") || path(item).equals("ai_chip")); }

    public static boolean held(String job) { return JOBS.contains(job) && !on(); }

    public static boolean planned(String job, boolean on, Predicate<String> hasMachineFor, ToIntFunction<String> held) {
        if (!JOBS.contains(job)) return true;
        if (!on) return false;
        if (job.equals("sawn_wafer_saw")) return hasMachineFor.test(job);
        String wafer = job.startsWith("ai_") ? "ai_euv_wafer" : "processor_euv_wafer";
        return hasMachineFor.test(wafer) || held.applyAsInt(wafer) >= 4;
    }

    static void init() {
        ChipJobs.supply("tin_cartridge", 400);
        ChipJobs.item("processor_euv_wafer", "Silicon");
        ChipJobs.item("ai_euv_wafer", "Silicon");

        // the saw: registered after the old sawn_wafer job, so a sawn wafer keeps its price
        ChipJobs.job("sawn_wafer_saw", "sawn_wafer", MachineType.Kind.SLICE, 3, 12, 20, false,
                ChipJobs.in("silicon_ingot", 1), ChipJobs.in("fab_chemicals", 1));

        scanner("processor", 3, 16, 16, 16, 12);
        scanner("ai", 4, 32, 32, 24, 24);

        ChipJobs.job("processor_chip_euv", "processor_chip", MachineType.Kind.PACK, 3, 32, 200, false,
                ChipJobs.inspected("processor_euv_wafer", 4), ChipJobs.in("uhp_water", 2), ChipJobs.in("package_substrate", 32),
                ChipJobs.in("solder_reel", 8), ChipJobs.in("epoxy_resin", 8));
        ChipJobs.job("ai_chip_euv", "ai_chip", MachineType.Kind.PACK, 4, 16, 340, false,
                ChipJobs.inspected("ai_euv_wafer", 4), ChipJobs.in("uhp_water", 2), ChipJobs.in("package_substrate", 64),
                ChipJobs.in("solder_reel", 8), ChipJobs.in("epoxy_resin", 8));
    }

    private static void scanner(String f, int tier, int resist, int gas, int chemicals, int target) {
        ChipJobs.job(f + "_euv_wafer", f + "_euv_wafer", MachineType.Kind.EUV, tier, 16, 240, true,
                ChipJobs.in(f + "_mask_set", 1), ChipJobs.in("silicon_wafer", 16), ChipJobs.in("photoresist", resist),
                ChipJobs.in("process_gas", gas), ChipJobs.in("fab_chemicals", chemicals), ChipJobs.in("sputter_target", target),
                ChipJobs.in("tin_cartridge", 1));
    }
}
