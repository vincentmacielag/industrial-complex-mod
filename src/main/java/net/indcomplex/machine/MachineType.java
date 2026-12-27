/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.machine;

/**
 * Every multi-block machine and its size. W = width (to the right when facing the front), D = depth (backwards), H = height.
 * The controller block is the front-left-bottom cell.
 */
public enum MachineType {
    MANUAL_LATHE("manual_lathe", "Manual Lathe", 2, 1, 2, Kind.TURNING, 1, 0.6f, 800, 1),
    CNC_LATHE("cnc_lathe", "CNC Turning Center", 3, 2, 2, Kind.TURNING, 2, 1.0f, 6500, 2),
    MANUAL_MILL("manual_mill", "Manual Knee Mill", 2, 2, 2, Kind.MILLING, 1, 0.6f, 1100, 1),
    CNC_MILL("cnc_mill", "CNC Machining Center", 3, 2, 3, Kind.MILLING, 2, 1.0f, 9000, 2),
    FIVE_AXIS_MILL("five_axis_mill", "5-Axis Machining Center", 3, 3, 3, Kind.MILLING, 3, 1.1f, 40000, 3),
    LASER_CUTTER("laser_cutter", "Fiber Laser Cutter", 4, 2, 2, Kind.LASER, 2, 1.3f, 14000, 4),
    ASSEMBLY_BAY("assembly_bay", "Assembly Bay", 3, 3, 2, Kind.ASSEMBLY, 1, 1.0f, 4500, 1),
    MISSILE_LAUNCHER("missile_launcher", "Missile Launcher", 3, 12, 4, Kind.SPECIAL, 3, 1.0f, 40000, 1),
    PUMPJACK("oil_pumpjack", "Oil Pumpjack", 3, 9, 7, Kind.SPECIAL, 2, 1.0f, 18000, 1),
    REFINERY("refinery", "Oil Refinery", 7, 6, 12, Kind.SPECIAL, 3, 1.0f, 160000, 1),
    CRUCIBLE("crucible_furnace", "Crucible Furnace", 2, 2, 3, Kind.SPECIAL, 1, 1.0f, 1200, 1),
    ARC_FURNACE("electric_arc_furnace", "Electric Arc Furnace", 3, 3, 4, Kind.SPECIAL, 2, 1.0f, 9500, 1),
    VACUUM_FURNACE("vacuum_induction_furnace", "Vacuum Induction Furnace", 4, 3, 3, Kind.SPECIAL, 3, 1.0f, 75000, 1),
    GEN_PORTABLE("gen_portable", "Portable Generator", 1, 1, 1, Kind.SPECIAL, 1, 1.0f, 900, 1),
    GEN_DIESEL("gen_diesel", "Diesel Generator", 3, 2, 2, Kind.SPECIAL, 2, 1.0f, 6500, 1),
    GEN_SOLAR("gen_solar", "Solar Array", 4, 3, 2, Kind.SPECIAL, 2, 1.0f, 9000, 1),
    GEN_WIND("gen_wind", "Wind Turbine", 1, 1, 10, Kind.SPECIAL, 3, 1.0f, 24000, 1),
    GEN_STEAM("gen_steam", "Steam Turbine", 4, 2, 3, Kind.SPECIAL, 3, 1.0f, 45000, 1),
    GEN_GAS("gen_gas", "Gas Turbine", 5, 2, 3, Kind.SPECIAL, 4, 1.0f, 110000, 1),
    LAUNCH_PAD("launch_pad", "Launch Pad", 15, 15, 1, Kind.SPECIAL, 4, 1.0f, 2000000, 1),
    QUALITY_LAB("quality_lab", "CMM Quality Lab", 2, 2, 2, Kind.SPECIAL, 2, 1.0f, 7500, 1),
    // tier 4: production cells. Built-in bar feeder / pallet pool / sheet tower: they feed themselves from touching chests and push parts out.
    BAR_FED_LATHE("bar_fed_lathe", "Twin-Spindle Bar-Fed Lathe", 5, 2, 2, Kind.TURNING, 4, 1.4f, 140000, 6),
    HMC("horizontal_machining_center", "Horizontal Machining Center", 5, 3, 3, Kind.MILLING, 4, 1.3f, 180000, 8),
    LASER_CELL("laser_cell", "Laser Cell with Sheet Tower", 5, 3, 3, Kind.LASER, 4, 1.6f, 160000, 10),
    ROBOTIC_LINE("robotic_assembly_line", "Robotic Assembly Line", 6, 3, 2, Kind.ASSEMBLY, 4, 1.5f, 300000, 3),
    // composites (late game): ply cutter + layup cell, and the autoclave that cures parts under heat and pressure
    LAYUP_CELL("composite_layup_cell", "Composite Layup Cell", 3, 2, 2, Kind.LAYUP, 3, 1.0f, 150000, 1),
    AUTOCLAVE("autoclave", "Composite Autoclave", 3, 5, 3, Kind.CURING, 4, 1.0f, 600000, 2),
    DESKTOP_PRINTER("desktop_3d_printer", "Desktop 3D Printer", 1, 1, 1, Kind.PRINT, 1, 1.0f, 1200, 1),
    PRINT_FARM("print_farm", "Print Farm Rack", 3, 1, 2, Kind.PRINT, 1, 1.0f, 9500, 6),
    LARGE_PRINTER("large_format_printer", "Large-Format 3D Printer", 2, 2, 3, Kind.PRINT, 2, 0.9f, 16000, 1),
    METAL_PRINTER("metal_3d_printer", "Metal 3D Printer (SLM)", 4, 2, 3, Kind.PRINT, 3, 0.8f, 130000, 1),
    BENCH_LATHE("bench_lathe", "Bench Lathe", 1, 1, 1, Kind.TURNING, 1, 0.5f, 600, 1),
    BENCH_MILL("bench_mill", "Bench Mill", 1, 1, 1, Kind.MILLING, 1, 0.5f, 900, 1),
    TOOLROOM_LATHE("toolroom_lathe", "Toolroom CNC Lathe", 2, 2, 2, Kind.TURNING, 2, 0.9f, 3800, 1),
    GANG_LATHE("gang_tool_lathe", "Gang-Tool Lathe", 3, 2, 2, Kind.TURNING, 2, 1.1f, 9500, 4),
    SWISS_LATHE("swiss_lathe", "Swiss-Type Lathe", 4, 2, 2, Kind.TURNING, 3, 1.2f, 38000, 6),
    LATHE_15("lathe_15", "15-Inch Turning Center", 4, 3, 3, Kind.TURNING, 2, 0.9f, 22000, 2),
    BIG_BORE_LATHE("big_bore_lathe", "Big-Bore Heavy Lathe", 5, 4, 4, Kind.TURNING, 3, 0.8f, 95000, 1),
    VTL("vertical_turning_lathe", "Vertical Turning Lathe", 3, 3, 4, Kind.TURNING, 2, 1.0f, 75000, 1),
    DRILL_TAP("drill_tap_center", "Drill-Tap Center", 2, 2, 2, Kind.MILLING, 2, 1.5f, 18000, 3),
    MILL_50("mill_50_taper", "50-Taper Machining Center", 4, 3, 4, Kind.MILLING, 2, 1.0f, 36000, 2),
    GANTRY_MILL("gantry_mill", "Gantry Bridge Mill", 5, 4, 5, Kind.MILLING, 3, 0.9f, 200000, 1),
    FIVE_AXIS_SMALL("five_axis_small", "Compact 5-Axis Trunnion Mill", 2, 2, 2, Kind.MILLING, 3, 1.0f, 28000, 1),
    FIVE_AXIS_LARGE("five_axis_large", "Large 5-Axis Machining Center", 4, 4, 4, Kind.MILLING, 3, 1.0f, 110000, 2),
    COMPACT_LASER("compact_laser", "Compact Fiber Laser", 2, 1, 1, Kind.LASER, 1, 0.9f, 6000, 2),
    PLASMA_TABLE("plasma_table", "CNC Plasma Table", 4, 3, 2, Kind.PLASMA, 1, 1.0f, 5500, 2),
    WATERJET("waterjet", "Waterjet Cutter", 4, 3, 3, Kind.JET, 2, 0.8f, 34000, 1),
    WIRE_EDM("wire_edm", "Wire EDM", 2, 2, 2, Kind.EDM, 2, 0.8f, 32000, 1),
    SINKER_EDM("sinker_edm", "Sinker EDM", 2, 2, 2, Kind.EDM, 2, 0.7f, 36000, 1),
    SURFACE_GRINDER("surface_grinder", "Surface Grinder", 2, 2, 2, Kind.GRIND, 1, 1.0f, 7500, 2),
    CYL_GRINDER("cylindrical_grinder", "Cylindrical Grinder", 3, 2, 2, Kind.GRIND, 2, 1.0f, 27000, 1),
    PRESS_BRAKE("press_brake", "CNC Press Brake", 3, 2, 2, Kind.BEND, 1, 1.0f, 8500, 2),
    FORGING_PRESS("forging_press", "Hydraulic Forging Press", 3, 3, 4, Kind.FORGE, 2, 0.8f, 40000, 1),
    BAND_SAW("band_saw", "Cold Saw and Band Saw", 2, 1, 1, Kind.SAW, 1, 1.0f, 2800, 1),
    GEAR_HOBBER("gear_hobber", "Gear Hobber", 2, 2, 2, Kind.GEAR, 2, 1.0f, 32000, 2),
    TUBE_BENDER("tube_bender", "CNC Tube Bender", 3, 1, 1, Kind.TUBE, 1, 1.0f, 6500, 2),
    WELD_CELL("robot_weld_cell", "Robot Welding Cell", 4, 3, 3, Kind.WELD, 2, 1.0f, 65000, 1),
    HEAT_OVEN("heat_treat_oven", "Heat-Treat Oven", 2, 2, 2, Kind.HEAT, 1, 1.0f, 9000, 4),
    CNC_ROUTER("cnc_router", "CNC Router", 4, 3, 2, Kind.ROUTER, 1, 1.0f, 7000, 2),
    INJECTION_MOLDER("injection_molder", "Injection Molding Machine", 3, 2, 2, Kind.MOLD, 2, 1.0f, 36000, 8),
    DSX_CASTING_CELL("dsx_casting_cell", "Directional Solidification Casting Cell", 4, 3, 3, Kind.CAST, 3, 1.0f, 185000, 1),
    TBC_COATING_BOOTH("tbc_coating_booth", "Thermal Barrier Coating Booth", 3, 2, 2, Kind.COAT, 3, 1.0f, 120000, 1),
    AEROSTRUCTURE_HALL("aerostructure_hall", "Aerostructure Fabrication Hall", 8, 6, 5, Kind.AEROFAB, 4, 1.0f, 650000, 1),
    JET_ENGINE_ASSEMBLY_STAND("jet_engine_assembly_stand", "Jet Engine Assembly Stand", 9, 5, 5, Kind.JETASM, 4, 1.0f, 900000, 1),
    ROCKET_ENGINE_ASSEMBLY_CELL("rocket_engine_assembly_cell", "Rocket Engine Assembly Cell", 7, 7, 8, Kind.ROCKASM, 4, 1.0f, 1100000, 1),
    ENGINE_TEST_CELL("engine_test_cell", "Jet Engine Test Cell", 11, 7, 6, Kind.TEST, 4, 1.0f, 1500000, 1),
    STATIC_FIRE_STAND("static_fire_stand", "Static Fire Test Stand", 7, 7, 16, Kind.FIRE, 4, 1.0f, 1800000, 1),
    AIRCRAFT_FINAL_ASSEMBLY_JIG("aircraft_final_assembly_jig", "Aircraft Final Assembly Jig", 15, 11, 6, Kind.JIG, 4, 1.0f, 3200000, 1),
    PHARMA_CLEAN_ROOM("pharma_clean_room", "Pharma Clean Room", 6, 5, 4, Kind.PHARMA, 3, 1.0f, 60000, 4),
    MUNITIONS_CELL("munitions_assembly_cell", "Munitions Assembly Cell", 6, 4, 4, Kind.MUNITIONS, 3, 1.0f, 45000, 1),
    VEHICLE_LINE("vehicle_assembly_line", "Vehicle Assembly Line", 10, 5, 4, Kind.VEHICLE, 3, 1.0f, 180000, 1),
    COIL_WINDER("coil_winder", "Coil Winder", 4, 2, 2, Kind.COIL, 2, 1.0f, 18000, 1),
    MARINE_SHOP("marine_outfit_shop", "Marine Outfit Shop", 8, 5, 5, Kind.MARINE, 3, 1.0f, 85000, 1),
    CRYSTAL_PULLER("crystal_puller", "Crystal Growth Furnace", 3, 3, 6, Kind.CRYSTAL, 3, 1.0f, 180000, 1),
    WAFER_LINE("wafer_line", "Wafer Polishing Line", 5, 2, 3, Kind.WAFER, 3, 1.0f, 150000, 1),
    LITHOGRAPHY_CELL("lithography_cell", "Lithography Cell", 6, 4, 4, Kind.LITHO, 4, 1.0f, 1200000, 1),
    PROCESS_CLUSTER("process_cluster", "Thin-Film Process Cluster", 6, 5, 4, Kind.THINFILM, 4, 1.0f, 650000, 1),
    ASSEMBLY_TEST_LINE("assembly_test_line", "Chip Assembly and Test Line", 7, 3, 3, Kind.PACK, 4, 1.0f, 320000, 1),
    SMT_LINE("smt_line", "Electronics Assembly Line", 7, 3, 3, Kind.ELECTRONICS, 3, 1.0f, 120000, 1),
    PHARMA_REACTOR("pharma_reactor", "Formulation Reactor", 3, 3, 3, Kind.PHARMALAB, 3, 1.0f, 18000, 1),
    PHARMA_TABLET_LINE("pharma_tablet_line", "Tablet Press and Coater", 5, 3, 3, Kind.PHARMALAB, 3, 1.0f, 32000, 1),
    PHARMA_BLISTER_LINE("pharma_blister_line", "Blister and Packaging Line", 5, 2, 2, Kind.PHARMALAB, 3, 1.0f, 22000, 1),
    PHARMA_FILL_LINE("pharma_fill_line", "Vial Filling Line", 6, 3, 3, Kind.PHARMALAB, 3, 1.0f, 75000, 1),
    PHARMA_BIOREACTOR("pharma_bioreactor", "Bioreactor Suite", 4, 3, 4, Kind.PHARMALAB, 3, 1.0f, 60000, 1),
    PHARMA_CHROMATOGRAPHY("pharma_chromatography", "Chromatography Skid", 3, 2, 3, Kind.PHARMALAB, 3, 1.0f, 45000, 1),
    PHARMA_FREEZE_DRYER("pharma_freeze_dryer", "Production Freeze Dryer", 3, 3, 3, Kind.PHARMALAB, 3, 1.0f, 40000, 1),
    PHARMA_STABILITY_CHAMBER("pharma_stability_chamber", "Stability Chamber", 3, 2, 3, Kind.PHARMALAB, 3, 1.0f, 12000, 1),
    PHARMA_QC_LAB("pharma_qc_lab", "Pharma QC Lab", 4, 3, 3, Kind.PHARMALAB, 3, 1.0f, 25000, 1),
    COMPUTER_LINE("computer_line", "Computer Assembly Line", 7, 3, 3, Kind.PCLINE, 3, 1.0f, net.indcomplex.tech.TechNumbers.COMPUTER_LINE_PRICE, 1),
    BURN_IN_RACK("burn_in_rack", "Burn-in Rack", 3, 2, 3, Kind.BURNIN, 3, 1.0f, net.indcomplex.tech.TechNumbers.BURN_IN_RACK_PRICE, 1),
    WAFER_SAW("wafer_saw", "Crystal Wafer Saw", 3, 2, 3, Kind.SLICE, 3, 1.0f, 180000, 1),
    EUV_SCANNER("euv_scanner", "Lumarc EUV Scanner", 11, 5, 5, Kind.EUV, 4, 1.0f, 6000000, 1),
    GEN_REACTOR("gen_reactor", "Small Modular Reactor", 5, 4, 5, Kind.SPECIAL, 4, 1.0f, 420000, 1),
    GEN_FUSION("gen_fusion", "Fusion Reactor", 7, 7, 4, Kind.SPECIAL, 4, 1.0f, 1800000, 1),
    PLATE_MILL("plate_rolling_mill", "Plate Rolling Mill", 5, 3, 3, Kind.ROLL, 2, 1.0f, 18000, 4),
    // 043 satellite: the clean cell that builds satellites
    SATELLITE_STATION("satellite_assembly_station", "Satellite Assembly Station", 5, 4, 4, Kind.SATELLITE, 3, 1.0f, 120000, 1),
    // 043 yard: what a shipyard needs for warships
    YARD_GANTRY("yard_gantry_crane", "Heavy Gantry Crane", 9, 7, 5, Kind.GANTRY, 3, 1.0f, 850000, 1),
    SECTION_LINE("section_welding_line", "Section Welding Line", 7, 3, 4, Kind.WELD, 3, 1.5f, 480000, 1),
    FITTING_BAY("naval_fitting_bay", "Weapons and Radar Fitting Bay", 7, 5, 5, Kind.NAVAL, 3, 1.0f, 1250000, 1),
    // 043 defense_industry: armor, gun barrels and optics
    HEAVY_VEHICLE_LINE("heavy_vehicle_line", "Heavy Vehicle Line", 14, 6, 6, Kind.ARMORLINE, 4, 1.0f, 320000, 1),
    GUN_BARREL_LINE("gun_barrel_line", "Gun Barrel Line", 9, 3, 3, Kind.BARREL, 3, 1.0f, 110000, 1),
    OPTICS_CLEAN_ROOM("optics_clean_room", "Optics Clean Room", 6, 5, 4, Kind.OPTICS, 3, 1.0f, 160000, 1),
    // 043 nuclear_sub: specialized nuclear submarine construction machines
    MARINE_REACTOR_CELL("marine_reactor_cell", "Marine Reactor Assembly Bay", 4, 3, 4, Kind.MARINE_REACTOR, 4, 1.0f, 3200000, 1),
    ANECHOIC_HULL_BAY("anechoic_hull_bay", "Anechoic Pressure Hull Bay", 4, 3, 4, Kind.ANECHOIC_HULL, 4, 1.0f, 2400000, 1),
    PROPULSOR_MILL("propulsor_mill", "Pump-Jet Propulsor Mill", 3, 3, 3, Kind.PROPULSOR, 4, 1.0f, 1850000, 1),
    ;

    public enum Kind { TURNING, MILLING, LASER, ASSEMBLY, LAYUP, CURING, PRINT, SPECIAL,
        EDM, GRIND, JET, PLASMA, BEND, FORGE, TUBE, SAW, GEAR, WELD, HEAT, ROUTER, MOLD,
        CAST, COAT, AEROFAB, JETASM, ROCKASM, TEST, FIRE, JIG,
        PHARMA, MUNITIONS, VEHICLE,
        COIL,
        MARINE,
        CRYSTAL, WAFER, LITHO, THINFILM, PACK,
        ELECTRONICS,
        PHARMALAB,
        PCLINE, BURNIN,
        SLICE, EUV,
        ROLL,
        // 043 satellite
        SATELLITE,
        // 043 yard
        GANTRY, NAVAL,
        // 043 defense_industry
        ARMORLINE, BARREL, OPTICS,
        // 043 nuclear_sub
        MARINE_REACTOR, ANECHOIC_HULL, PROPULSOR,
        ;
        public boolean production() { return this != SPECIAL; }
        public boolean cutsWithInsert() { return this == TURNING || this == MILLING; } }

    public final String id, display;
    public final int w, d, h, tier;
    public final Kind kind;
    public final float speed;
    /** Dealer price in credits. */
    public final int price;
    /** Parts made per cycle (volume). */
    public final int batch;

    MachineType(String id, String display, int w, int d, int h, Kind kind, int tier, float speed, int price, int batch) {
        this.id = id; this.display = display; this.w = w; this.d = d; this.h = h; this.kind = kind; this.tier = tier;
        this.speed = speed; this.price = price; this.batch = batch;
    }

    /** Can this machine run the given job? 5-axis jobs need tier 3 mills; manual machines only tier-1 jobs. */
    public boolean canRun(Job job) {
        return job.kind() == kind && job.minTier() <= tier && net.indcomplex.machine.brand.Sizing.allowed(this, job);
    }

    /** Tier-4 cells feed themselves (bar feeder, pallet pool, sheet tower) from touching chests and push parts out. */
    public boolean builtInFeed() { return tier >= 4 && kind.production(); }

    public String sizeText() { return w + "x" + d + "x" + h; }
}
