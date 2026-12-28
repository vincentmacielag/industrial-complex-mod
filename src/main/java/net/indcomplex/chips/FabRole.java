/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.machine.MachineType;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static net.indcomplex.machine.MachineType.Kind.*;

public enum FabRole {
    CRYSTAL("fab_crystal", "Crystal Grower", 500, "titanium_tech", Set.of(MachineType.Kind.CRYSTAL, MachineType.Kind.WAFER, MachineType.Kind.SLICE), Set.of("quartz_crucible"),
            "Makes silicon, grows rods and ingots, saws and polishes wafers, makes crucibles, mask blanks, ultrapure water and fab chemicals", "no new wafers are made"),
    LITHO("fab_litho", "Lithography Engineer", 700, "exec", Set.of(MachineType.Kind.LITHO, MachineType.Kind.EUV), Set.of(), "Writes the mask sets, prints the wafers and makes photoresist", "no wafer gets a circuit"),
    FILM("fab_film", "Thin Film Engineer", 500, "smelter_worker", Set.of(MachineType.Kind.THINFILM), Set.of("sputter_target"),
            "Etches and coats the printed wafers, makes sputter targets and process gas", "printed wafers pile up"),
    TEST("fab_test", "Test Technician", 450, "steelworker", Set.of(MachineType.Kind.PACK), Set.of("lead_frame", "package_substrate"),
            "Inspects wafers in the Quality Lab, dices and packages the chips, makes lead frames, substrates, epoxy and solder", "no finished chip comes out"),
    HANDLER("fab_handler", "Material Handler", 350, "machinist", "Carries goods between the chests and machines, and finished chips to the shipping crate"),

    PC_BOARD(Plant.COMPUTER, "pc_board", "Electronics Technician", 500, "exec", "smt_line", "",
            "Runs the Electronics Assembly Line: cards, memory, drives, servers", "no board is built"),
    PC_ASSEMBLER(Plant.COMPUTER, "pc_assembler", "Systems Assembler", 450, "titanium_tech", "computer_line", "",
            "Puts laptops and desktops together on the Computer Assembly Line", "no computer is put together"),
    PC_BURNIN(Plant.COMPUTER, "pc_burnin", "Burn-in Tester", 400, "steelworker", "burn_in_rack", "",
            "Tests workstations and loaded server racks on the Burn-in Rack", "no workstation or server rack is finished"),
    PC_PARTS(Plant.COMPUTER, "pc_parts", "Parts Fabricator", 450, "smelter_worker", "", "*",
            "Makes the cases, coolers and other parts on your other machines", "parts have to be bought or made by others"),
    PC_HANDLER(Plant.COMPUTER, "pc_handler", "Stock Clerk", 350),

    PH_CHEMIST(Plant.PHARMA, "ph_chemist", "Formulation Chemist", 600, "exec", "pharma_reactor pharma_tablet_line pharma_blister_line", "",
            "Blends powders, presses tablets and packs the medicine", "nothing is blended or packed"),
    PH_BIO(Plant.PHARMA, "ph_bio", "Bioprocess Engineer", 600, "titanium_tech", "pharma_bioreactor pharma_chromatography pharma_fill_line pharma_freeze_dryer", "",
            "Grows cultures, purifies them, fills and freeze dries vials", "no vial or injector is filled"),
    PH_QC(Plant.PHARMA, "ph_qc", "Quality Analyst", 500, "steelworker", "pharma_qc_lab pharma_stability_chamber", "",
            "Runs stability studies and releases each lot in the QC lab", "no medicine is released for sale"),
    PH_CLEAN(Plant.PHARMA, "ph_clean", "Clean Room Operator", 450, "smelter_worker", "pharma_clean_room", "*",
            "Runs the Clean Room and makes packaging and supplies on your other machines", "no clean room medicine or supplies are made"),
    PH_HANDLER(Plant.PHARMA, "ph_handler", "Warehouse Clerk", 350),

    JET_ENGINE(Plant.JET, "jet_engine", "Engine Assembly Mechanic", 700, "titanium_tech", "jet_engine_assembly_stand", "",
            "Builds rotors, cores and engines on the Jet Engine Assembly Stand", "no engine is assembled"),
    JET_TEST(Plant.JET, "jet_test", "Test Cell Engineer", 650, "exec", "kind:TEST", "",
            "Runs each engine on the test stand and certifies it", "no engine is certified"),
    JET_AIRFRAME(Plant.JET, "jet_airframe", "Airframe Assembler", 700, "steelworker", "kind:JIG kind:AEROFAB", "",
            "Builds wings and fuselages and joins the aircraft on the jig", "no aircraft is built"),
    JET_BLADES(Plant.JET, "jet_blades", "Blade and Casting Specialist", 600, "smelter_worker", "kind:CAST kind:COAT", "FORGE PRINT GRIND HEAT EDM CURING LAYUP MOLD",
            "Casts, forges, coats and finishes the engine blades and disks", "no blades or disks are made"),
    JET_MACHINIST(Plant.JET, "jet_machinist", "Aerospace Machinist", 550, "machinist", "", "-CAST COAT FORGE PRINT GRIND HEAT EDM CURING LAYUP MOLD",
            "Makes the other parts on your lathes, mills, welders and bays", "other parts have to be bought or made by others"),
    JET_HANDLER(Plant.JET, "jet_handler", "Hangar Stores Clerk", 350),

    RK_ENGINE(Plant.ROCKET, "rk_engine", "Propulsion Engineer", 700, "titanium_tech", "kind:ROCKASM", "",
            "Assembles thrust chambers, powerheads, rocket engines and launch vehicles", "no rocket engine is assembled"),
    RK_FIRE(Plant.ROCKET, "rk_fire", "Hot Fire Test Engineer", 650, "exec", "kind:FIRE", "",
            "Fires each engine on the test stand and certifies it", "no heavy engine is certified"),
    RK_SPACE(Plant.ROCKET, "rk_space", "Spacecraft Assembler", 650, "steelworker", "kind:AEROFAB", "",
            "Builds tanks, fairings and spacecraft sections", "no tank or fairing is built"),
    RK_MACHINIST(Plant.ROCKET, "rk_machinist", "Rocket Machinist", 600, "machinist", "", "*",
            "Makes the chambers, pumps, nozzles and other parts on your other machines", "parts have to be bought or made by others"),
    RK_HANDLER(Plant.ROCKET, "rk_handler", "Pad Stores Clerk", 350),

    // 043: the satellite workshop
    SAT_TECH(Plant.SATELLITE, "sat_tech", "Satellite Technician", 650, "titanium_tech", "kind:SATELLITE", "",
            "Builds and tests satellites in the Satellite Assembly Station", "no satellite is built"),
    SAT_PARTS(Plant.SATELLITE, "sat_parts", "Satellite Parts Fabricator", 500, "steelworker", "", "*",
            "Makes panels, boards, tanks and other parts on your other machines", "parts have to be bought or made by others"),
    SAT_HANDLER(Plant.SATELLITE, "sat_handler", "Clean Room Stores Clerk", 350),

    // 040 parity: the plate mill
    ML_ROLL(Plant.MILL, "ml_roll", "Rolling Mill Operator", 450, "smelter_worker", "kind:ROLL", "",
            "Rolls ingots into plate on the Plate Rolling Mill", "no plate is rolled"),
    ML_HANDLER(Plant.MILL, "ml_handler", "Plate Yard Clerk", 350),
    // 040 parity2: below - ingot mill
    ING_FURNACE(Plant.INGOT, "ing_furnace", "Furnace Operator", 450, "smelter_worker", "", "",
            "Loads ore and fuel from the chests by the furnace and takes the ingots out", "nothing is melted"),
    ING_BUYER(Plant.INGOT, "ing_buyer", "Ore and Fuel Buyer", 400, "exec", "", "",
            "Buys ore and coal into the chests, up to the amount you set for a game day", "you bring the ore and coal"),
    ING_HANDLER("ing_handler", Plant.INGOT, "Ingot Yard Clerk", 350, "Sells the ingots you tick from the shipping crate", "you sell the ingots yourself"),
    // 043 defense_industry: Armor Plant crew
    ARMOR_WELDER(Plant.ARMOR, "armor_welder", "Armor Welder", 650, "smelter_worker", "kind:WELD", "",
            "Welds armored hulls and turrets on the Robot Welding Cell and Section Welding Line", "no hulls or turrets are welded"),
    ARMOR_GUN(Plant.ARMOR, "armor_gun", "Gun Machinist", 600, "machinist", "kind:BARREL", "TURNING MILLING GRIND FORGE HEAT",
            "Bores and builds heavy guns and autocannons on the Gun Barrel Line", "no heavy guns or autocannons are built"),
    ARMOR_FITTER(Plant.ARMOR, "armor_fitter", "Vehicle Fitter", 600, "steelworker", "kind:ARMORLINE kind:VEHICLE robotic_assembly_line", "*",
            "Assembles tanks, fighting vehicles, engine packs and drives on the Heavy Vehicle Line", "no armored vehicle is assembled"),
    ARMOR_HANDLER(Plant.ARMOR, "armor_handler", "Yard Handler", 350),
    // 043 defense_industry: Weapons Plant crew
    WP_OPTICS(Plant.WEAPONS, "wp_optics", "Optics Technician", 700, "exec", "kind:OPTICS", "",
            "Builds fire control sets, missile seekers and laser units in the Optics Clean Room", "no fire control or seekers are built"),
    WP_FITTER(Plant.WEAPONS, "wp_fitter", "Weapons Fitter", 650, "titanium_tech", "robotic_assembly_line kind:ELECTRONICS kind:PCLINE", "*",
            "Assembles close-in guns, turrets, compact radars and mission computers", "no turrets or radars are assembled"),
    WP_MUNITIONS(Plant.WEAPONS, "wp_munitions", "Munitions Handler", 600, "smelter_worker", "kind:MUNITIONS", "",
            "Assembles interceptors, missiles, heavy shells and air defense guns in the Munitions Cell", "no missiles or heavy shells are built"),
    WP_TEST(Plant.WEAPONS, "wp_test", "Test Engineer", 700, "steelworker", "kind:ASSEMBLY quality_lab", "",
            "Tests and inspects weapons assemblies and components", "components are not tested"),
    WP_HANDLER(Plant.WEAPONS, "wp_handler", "Armory Handler", 350);

    /** The kind of factory: its crew, the machines that make it one, and what can be ordered (nothing for weapons). */
    public enum Plant {
        CHIP("Chip Fab", "chip", 4, ""),
        COMPUTER("Computer Plant", "computer", 4, "boxed_cpu ram_kit graphics_card laptop gaming_desktop workstation loaded_server_rack desktop_computer compute_server storage_server ai_server network_switch network_key sensor_suite radar_processor radar_console command_console video_wall_panel lockdown_switch mri_scanner flight_computer engine_control_unit inertial_nav_unit star_tracker satcom_unit encrypted_radio"),
        PHARMA("Pharma Plant", "medicine", 4, "allergy_tablets rehydration_salts saline_vials vaccine_vials injector_pens painkillers antidote trauma_kit adrenaline_shot stim_shot"),
        JET("Jet Factory", "aircraft", 1, "jet_engine turbojet_engine turbofan_ti_engine turbofan_cf_engine civil_plane private_jet passenger_airliner business_jet airliner transport_aircraft fighter_jet stealth_jet jet_light_w jet_light_e jet_medium_e jet_strike_w jet_stealth_e bomber_stealth_w bomber_fast_w bomber_heavy_w bomber_fast_e bomber_heavy_e helicopter attack_helicopter transport_helicopter heavy_lift_helicopter heli_attack_e heli_transport_e"),
        ROCKET("Rocket Factory", "space", 1, "rocket_engine heavy_rocket_engine vacuum_rocket_engine orbital_rocket fuel_tank payload_fairing"),
        /** 043: the Satellite Assembly Station. */
        SATELLITE("Satellite Workshop", "satellite", 1, "comms_satellite gps_satellite recon_satellite"),
        /** 040 parity. Keep it last: a place is named after the first kind it has. */
        MILL("Plate Mill", "plate", 8, "steel_plate aluminum_plate titanium_plate inconel_plate"),
        /** 040 parity2: furnaces. Has no machines with orders: its desk runs it (hq.my.Ingots). */
        INGOT("Ingot Mill", "ingot", 16, ""),
        /** 043 defense_industry: Armor Plant and Weapons Plant crews. */
        ARMOR("Armor Plant", "armor", 1, "heavy_engine_pack track_set wheel_drive_set rotor_gearbox armored_hull armored_turret heavy_gun autocannon armored_truck tank tank_e ifv_w ifv_e apc carrier_e mrap_w mrap_e shorad_w shorad_e laser_w missile_battery sam_long_e array_radar sam_radar_e coastal_asm_launcher coastal_asm_launcher_e heavy_naval_radar"),
        WEAPONS("Weapons Plant", "weapons", 1, "fire_control_set seeker_head laser_unit compact_radar mission_computer weapon_station_set cockpit_set radar_dish radar_dish_e aa_gun aa_gun_e shore_battery tactical_missile anti_ship_missile anti_ship_missile_e interceptor_missile interceptor_e short_missile_e air_missile_e tow_missile spike_missile atgm_missile_e sentry_cram sentry_cram_e sentry_bofors sentry_bofors_e sentry_5in sentry_5in_e sentry_light sentry_light_e sentry_heavy sentry_heavy_e sentry_rifle sentry_rifle_e sentry_50 sentry_50_e sentry_robot_e ammo_30mm_belt ammo_130mm_shell");

        /** 040 parity2: metal works that many workshops also have; such a place stays a workshop when more stands on it. */
        public boolean metal() { return this == MILL || this == INGOT; }

        public final String title, word;
        /** How many runs of the last job one press of Make orders. */
        public final int batch;
        /** Item paths the Make buttons offer (the chip fab's come from the chip families). */
        public final List<String> products;

        Plant(String title, String word, int batch, String products) {
            this.title = title; this.word = word; this.batch = batch;
            this.products = products.isEmpty() ? List.of() : List.of(products.split(" "));
        }

        /** Does a machine of this type make a place this kind of factory? */
        public boolean has(MachineType t) {
            return switch (this) {
                case CHIP -> Chips.fabKind(t.kind);
                case COMPUTER -> t == MachineType.COMPUTER_LINE || t == MachineType.BURN_IN_RACK || t == MachineType.SMT_LINE;
                case PHARMA -> t.kind == PHARMALAB || t.kind == MachineType.Kind.PHARMA;
                case JET -> t.kind == JETASM || t.kind == JIG || t.kind == MachineType.Kind.TEST || t.kind == AEROFAB || t.kind == CAST || t.kind == COAT;
                case ROCKET -> t.kind == ROCKASM || t.kind == FIRE;
                case SATELLITE -> t.kind == MachineType.Kind.SATELLITE;
                case MILL -> t.kind == MachineType.Kind.ROLL;
                case INGOT -> false;   // furnaces are on their own list
                case ARMOR -> t.kind == ARMORLINE || t.kind == BARREL;
                case WEAPONS -> t.kind == OPTICS || t.kind == MUNITIONS;
            };
        }

        public List<FabRole> roles() { return Arrays.stream(FabRole.values()).filter(r -> r.plant == this).toList(); }
    }

    public final Plant plant;
    public final String id, title, skin, does, without;
    public final int wage;
    /** Carries goods instead of standing at machines. */
    public final boolean porter;
    public final Set<MachineType.Kind> kinds;
    public final Set<String> extra;
    private final String own, support;

    /** A chip fab role. */
    FabRole(String id, String title, int wage, String skin, Set<MachineType.Kind> kinds, Set<String> extra, String does, String without) {
        this.plant = Plant.CHIP; this.id = id; this.title = title; this.wage = wage; this.skin = skin; this.kinds = kinds; this.extra = extra;
        this.does = does; this.without = without; this.porter = false; this.own = ""; this.support = "";
    }

    FabRole(String id, String title, int wage, String skin, String does) {
        this.plant = Plant.CHIP; this.id = id; this.title = title; this.wage = wage; this.skin = skin; this.kinds = Set.of(); this.extra = Set.of();
        this.does = does; this.without = "the crew fetches and puts away everything itself, which is slower"; this.porter = true; this.own = ""; this.support = "";
    }

    FabRole(Plant plant, String id, String title, int wage, String skin, String own, String support, String does, String without) {
        this.plant = plant; this.id = id; this.title = title; this.wage = wage; this.skin = skin; this.kinds = Set.of(); this.extra = Set.of();
        this.does = does; this.without = without; this.porter = false; this.own = own; this.support = support;
    }

    FabRole(Plant plant, String id, String title, int wage) {
        this.plant = plant; this.id = id; this.title = title; this.wage = wage; this.skin = "machinist"; this.kinds = Set.of(); this.extra = Set.of();
        this.does = "Carries goods between the chests and machines, and finished goods to the shipping crate";
        this.without = "the crew fetches and puts away everything itself, which is slower"; this.porter = true; this.own = ""; this.support = "";
    }

    FabRole(String id, Plant plant, String title, int wage, String does, String without) {
        this.plant = plant; this.id = id; this.title = title; this.wage = wage; this.skin = "machinist"; this.kinds = Set.of(); this.extra = Set.of();
        this.does = does; this.without = without; this.porter = true; this.own = ""; this.support = "";
    }

    /** One of this role's own machines (not for the chip fab, which goes by {@link #kinds}). */
    public boolean owns(MachineType t) {
        for (String s : own.split(" ")) if (s.equals(t.id) || s.equals("kind:" + t.kind.name())) return true;
        return false;
    }

    public boolean helps(MachineType.Kind k) {
        if (support.isEmpty() || k == MachineType.Kind.SPECIAL || Chips.fabKind(k)) return false;
        if (support.equals("*")) return true;
        boolean not = support.startsWith("-");
        return Arrays.asList(support.substring(not ? 1 : 0).split(" ")).contains(k.name()) != not;
    }

    /** The job title of a crew role id; any other role as it is. */
    public static String title(String role) {
        FabRole r = of(role);
        return r == null ? role : r.title;
    }

    public static FabRole of(String id) {
        for (FabRole r : values()) if (r.id.equals(id)) return r;
        return null;
    }

    /** Is this worker role the carrier of a factory crew? */
    public static boolean porter(String role) {
        FabRole r = of(role);
        return r != null && r.porter;
    }
}
