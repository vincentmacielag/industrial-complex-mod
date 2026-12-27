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
import net.indcomplex.material.Metal;

import java.util.*;

import static net.indcomplex.machine.MachineType.*;

public final class Specs {
    private Specs() {}

    public enum Family {
        LATHE("Lathes"), MILL("Mills"), FIVE("5-axis"), CUT("Laser, plasma, jet"), EDM_GRIND("EDM and grinding"), FORM("Forming and heat"),
        SAW_GEAR("Saw, gear, tube, weld"), PLASTIC("Plastic, wood, printers"), LINE("Cells and assembly"), OTHER("Other");
        public final String label;
        Family(String l) { label = l; }
    }

    public static Family family(MachineType t) {
        return switch (t) {
            case MANUAL_LATHE, BENCH_LATHE, TOOLROOM_LATHE, GANG_LATHE, SWISS_LATHE, CNC_LATHE, LATHE_15, BIG_BORE_LATHE, VTL, BAR_FED_LATHE -> Family.LATHE;
            case MANUAL_MILL, BENCH_MILL, DRILL_TAP, CNC_MILL, MILL_50, GANTRY_MILL, HMC -> Family.MILL;
            case FIVE_AXIS_MILL, FIVE_AXIS_SMALL, FIVE_AXIS_LARGE -> Family.FIVE;
            case LASER_CUTTER, COMPACT_LASER, LASER_CELL, PLASMA_TABLE, WATERJET -> Family.CUT;
            case WIRE_EDM, SINKER_EDM, SURFACE_GRINDER, CYL_GRINDER -> Family.EDM_GRIND;
            case PRESS_BRAKE, FORGING_PRESS, HEAT_OVEN, PLATE_MILL -> Family.FORM;
            case BAND_SAW, GEAR_HOBBER, TUBE_BENDER, WELD_CELL -> Family.SAW_GEAR;
            case CNC_ROUTER, INJECTION_MOLDER, DESKTOP_PRINTER, PRINT_FARM, LARGE_PRINTER, METAL_PRINTER -> Family.PLASTIC;
            case ASSEMBLY_BAY, ROBOTIC_LINE, QUALITY_LAB, LAYUP_CELL, AUTOCLAVE, PHARMA_CLEAN_ROOM, MUNITIONS_CELL, VEHICLE_LINE -> Family.LINE;
            case PHARMA_REACTOR, PHARMA_TABLET_LINE, PHARMA_BLISTER_LINE, PHARMA_FILL_LINE, PHARMA_BIOREACTOR, PHARMA_CHROMATOGRAPHY, PHARMA_FREEZE_DRYER, PHARMA_STABILITY_CHAMBER, PHARMA_QC_LAB -> Family.LINE;
            case COIL_WINDER -> Family.LINE;
            case MARINE_SHOP -> Family.LINE;
            case CRYSTAL_PULLER, WAFER_LINE, LITHOGRAPHY_CELL, PROCESS_CLUSTER, ASSEMBLY_TEST_LINE -> Family.LINE;
            case WAFER_SAW, EUV_SCANNER -> Family.LINE;
            case SMT_LINE -> Family.LINE;
            case COMPUTER_LINE, BURN_IN_RACK, SATELLITE_STATION -> Family.LINE;
            // 043 yard
            case YARD_GANTRY, SECTION_LINE, FITTING_BAY -> Family.LINE;
            // 043 defense_industry
            case HEAVY_VEHICLE_LINE, GUN_BARREL_LINE, OPTICS_CLEAN_ROOM -> Family.LINE;
            default -> Family.OTHER;
        };
    }

    /** Machines the catalog lists: every production machine (not the oil, launch and missile structures). */
    public static List<MachineType> catalog() {
        List<MachineType> out = new ArrayList<>();
        for (MachineType t : MachineType.values()) if (t.kind.production() || t == QUALITY_LAB) out.add(t);
        return out;
    }

    /** Rated power in kW for comparing machines. A catalog figure from the price class, not a measured draw. */
    public static float kw(MachineType t, Brand b) {
        float base = (float) (Math.round(Math.sqrt(net.indcomplex.machine.ListPaid.old(t) / 1000.0) * 20) / 10.0);
        return Math.max(0.8f, base) * b.power;
    }

    public static List<Job> jobs(MachineType t) { List<Job> l = Jobs.forMachine(t); return l == null ? List.of() : l; }

    /** One short sentence: what this machine (with this brand) is best at. */
    public static String bestAt(MachineType t, Brand b) {
        if (!b.plain()) return b.best;
        List<Job> js = jobs(t);
        if (js.isEmpty()) return "special jobs";
        Map<Metal, Integer> cnt = new EnumMap<>(Metal.class);
        for (Job j : js) if (j.metal() != null) cnt.merge(j.metal(), 1, Integer::sum);
        String mat = "";
        int best = 0;
        for (var e : cnt.entrySet()) if (e.getValue() > best) { best = e.getValue(); mat = e.getKey().display.toLowerCase(Locale.ROOT); }
        PartSize max = Sizing.max(t);
        String size = switch (max) { case S -> "small"; case M -> "medium"; case L -> "large"; case XL -> "big"; };
        String what = switch (t.kind) {
            case TURNING -> "turned parts"; case MILLING -> "milled parts"; case LASER, PLASMA, JET -> "cut sheet"; case EDM -> "hard, fine shapes";
            case GRIND -> "ground, precise parts"; case BEND -> "formed sheet"; case FORGE -> "forged blanks"; case ROLL -> "rolled plate"; case TUBE -> "bent tube"; case SAW -> "bar blanks";
            case GEAR -> "gears"; case WELD -> "welded frames"; case HEAT -> "hardened parts"; case ROUTER -> "wood and plastic panels"; case MOLD -> "molded plastic";
            case PRINT -> "printed parts";
            case PHARMA -> "medicine and lab equipment"; case MUNITIONS -> "missiles, warheads and grenades"; case VEHICLE -> "cars, trucks and armored carriers";
            case PHARMALAB -> "medicines"; case SATELLITE -> "satellites";
            case COIL -> "wound stators, rotors and transformers";
            case MARINE -> "ship equipment";
            case CRYSTAL -> "silicon crystals"; case WAFER -> "silicon wafers"; case LITHO -> "chip patterns"; case THINFILM -> "chip layers"; case PACK -> "packaged chips"; case SLICE -> "sawn wafers"; case EUV -> "scanner wafers";
            case ELECTRONICS -> "boards, computers and server gear";
            case PCLINE -> "laptops and desktop computers"; case BURNIN -> "workstations and loaded server racks";
            case GANTRY -> "hull blocks for warships"; case NAVAL -> "ship radars, guns and missile cells";   // 043 yard
            // 043 defense_industry
            case ARMORLINE -> "tanks, fighting vehicles and heavy air defense";
            case BARREL -> "heavy guns and autocannons";
            case OPTICS -> "fire control optics, missile seekers and laser units";
            default -> "assembled products";
        };
        if (t.kind == MachineType.Kind.PHARMA || t.kind == MachineType.Kind.MUNITIONS || t.kind == MachineType.Kind.VEHICLE
                || t.kind == MachineType.Kind.ARMORLINE || t.kind == MachineType.Kind.BARREL || t.kind == MachineType.Kind.OPTICS) return what;
        return (mat.isEmpty() ? size + " " + what : size + " " + mat + " " + what);
    }

    /** True for the machines we point a new player to first: cheap, easy and with enough jobs to be useful. */
    public static boolean goodFirstBuy(MachineType t) {
        return t.price <= 9000 && t.tier <= 2 && t.kind.production() && t.kind != MachineType.Kind.ASSEMBLY && jobs(t).size() >= 3;
    }

    /** Cheapest machine of this family that is a good first buy, for the hint line. */
    public static MachineType firstBuyOf(Family f) {
        MachineType best = null;
        for (MachineType t : catalog()) if (family(t) == f && goodFirstBuy(t) && (best == null || t.price < best.price)) best = t;
        return best;
    }

    public static String footprint(MachineType t) { return t.w + " x " + t.d + " x " + t.h + " blocks"; }
}
