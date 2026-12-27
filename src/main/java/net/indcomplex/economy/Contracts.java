/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.core.Companies;
import net.indcomplex.machine.Machines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Contract generation, sealed-bid closing, delivery and failure. */
public final class Contracts {
    private Contracts() {}

    private record Pool(String item, int minQ, int maxQ, String issuer, int tier, int minGrade) {}
    private static final List<Pool> POOL = new ArrayList<>();
    private static void p(String item, int a, int b, String issuer, int tier, int grade) { POOL.add(new Pool(Prices.ind(item), a, b, issuer, tier, grade)); }
    /** Other modules add contract items (printing: drones + robots). item = path without namespace, tier 0-3, minGrade -1 = any. */
    public static void addPool(String item, int minQ, int maxQ, String issuer, int tier, int minGrade) { p(item, minQ, maxQ, issuer, tier, minGrade); }
    static {
        p("shaft", 4, 12, "meridian_motors", 0, -1); p("bushing", 8, 24, "meridian_motors", 0, -1);
        p("bracket", 4, 12, "meridian_motors", 0, -1); p("gear", 4, 10, "meridian_motors", 0, -1);
        p("cartridge_case", 16, 64, "northgate_arms", 0, -1);
        p("motor_casing", 2, 6, "meridian_motors", 1, -1); p("body_panel", 4, 12, "meridian_motors", 1, -1);
        p("frame_rail", 4, 12, "meridian_motors", 1, -1); p("propeller", 2, 4, "meridian_motors", 1, -1);
        p("pistol_barrel", 2, 8, "northgate_arms", 1, -1); p("receiver", 2, 6, "northgate_arms", 1, 1);
        p("pistol_slide", 2, 8, "northgate_arms", 1, -1); p("trigger_group", 2, 6, "northgate_arms", 1, -1);
        p("nose_cone", 2, 6, "atlas_aerospace", 1, -1); p("fin_set", 2, 8, "atlas_aerospace", 1, -1);
        p("solar_panel_frame", 2, 6, "atlas_aerospace", 1, -1);
        p("nozzle", 1, 4, "helix_propulsion", 2, -1); p("combustion_chamber", 1, 3, "helix_propulsion", 2, -1);
        p("turbine_disk", 1, 3, "helix_propulsion", 2, 1); p("manifold", 2, 6, "helix_propulsion", 2, -1);
        p("gimbal_mount", 1, 3, "atlas_aerospace", 2, -1); p("guidance_housing", 2, 5, "atlas_aerospace", 2, -1);
        p("heat_shield_panel", 4, 10, "atlas_aerospace", 2, -1);
        p("service_pistol", 1, 3, "northgate_arms", 2, -1); p("carbine", 1, 2, "northgate_arms", 2, -1);
        p("shotgun", 1, 2, "northgate_arms", 2, -1); p("pistol_ammo", 32, 128, "fdpa", 2, -1);
        p("rifle_ammo", 32, 128, "fdpa", 2, -1); p("rifle_barrel", 2, 5, "northgate_arms", 2, -1);
        p("tactical_missile", 1, 3, "fdpa", 3, -1); p("anti_ship_missile", 1, 2, "fdpa", 3, -1); p("warhead", 1, 2, "fdpa", 3, -1);
        p("guidance_unit", 1, 2, "fdpa", 3, -1); p("solid_rocket_motor", 1, 2, "helix_propulsion", 3, -1);
        p("rail_rifle", 1, 2, "fdpa", 3, -1); p("battle_rifle", 1, 3, "fdpa", 3, -1);
        p("injector_plate", 1, 2, "helix_propulsion", 3, 0); p("turbopump_housing", 1, 2, "helix_propulsion", 3, -1);
        p("impeller", 1, 3, "helix_propulsion", 3, -1);
        p("cargo_freighter", 1, 1, "port_authority", 3, -1); p("rocket_engine", 1, 1, "atlas_aerospace", 3, -1);
        p("comms_satellite", 1, 1, "orbital_launch_services", 4, -1); p("gps_satellite", 1, 1, "orbital_launch_services", 4, -1);
        p("recon_satellite", 1, 1, "atlas_aerospace", 4, -1);
        p("pickup_truck", 1, 2, "ironvale_defense", 2, -1); p("armored_truck", 1, 1, "ironvale_defense", 3, -1);
        p("apc", 1, 1, "ironvale_defense", 3, -1); p("tank", 1, 1, "ironvale_defense", 3, -1); p("forklift", 1, 2, "meridian_motors", 2, -1);
        p("stealth_skin_panel", 2, 6, "fdpa", 3, -1); p("composite_armor_plate", 4, 12, "ironvale_defense", 3, -1); p("composite_rotor_blade", 2, 6, "atlas_aerospace", 3, -1); p("helicopter", 1, 1, "ironvale_defense", 3, -1); p("fighter_jet", 1, 1, "ironvale_defense", 3, -1);
    }
    /** More customers and parts, "customer tier: item min max, ...". Unpriced items are skipped when contracts are made. */
    private static final String[] MORE = {
            "meridian_motors 0: spur_gear_set 4 12, piston_rod 4 10, exhaust_pipe 4 12, ground_shaft 2 8, valve_stem 8 24, bearing_race 4 12, drilled_bracket 8 24, hardened_gear 2 8",
            "skyfield_robotics 0: plastic_housing 6 20, connector_set 8 24, plastic_panel_set 3 8, electronics_enclosure 2 8, thin_slot_plate 1 2, gimbal_housing 2 4",
            "bedrock_builders 0: ductwork_panel 6 16, structural_gusset 6 20, steel_sheet_blank 8 24, router_jig_plate 2 5, aluminum_gasket_set 8 24, steel_cut_panel 4 10",
            "hartmann_machine_tools 0: fixture_plate 2 6, ground_plate 3 8, foundry_pattern 2 6, tapped_manifold_block 4 12, steel_bar_blanks 12 32, forged_gear_blank 4 12",
            "greenfield_farms 0: hydraulic_line_set 6 16, steel_shovel 4 10, steel_hoe 3 8, steel_axe 2 6, gear_fidget 2 6",
            "cornerstone_realty 0: light_tube 6 16, light_wall 4 12, desk_dragon 1 4, rocket_model 1 4, mini_tank 1 3",
            "volt_wire 0: battery_case 6 16, aluminum_bar_blanks 12 32",
            "meridian_motors 1: brake_rotor 4 8, flywheel 2 6, engine_block 1 4, gearbox_housing 2 5, vehicle_fender 3 8, roll_cage_tubes 2 6, forged_crank_blank 2 5, helical_gear 3 8, transmission_gearset 2 4",
            "hartmann_machine_tools 1: gauge_block_set 2 6, bearing_ring 3 8, hardened_shaft 3 8, die_insert 4 10, mold_cavity 2 5, mold_base 1 3, forging_die 1 4, annealed_plate_stack 3 8, carbide_insert 8 24",
            "skyfield_robotics 1: formed_chassis 2 6, drone_frame 3 8, propeller_set 3 8, robot_shell 2 5, brushless_motor_set 1 3, camera_module 1 3",
            "bayside_shipyard 1: hydraulic_ram_rod 3 8, hydraulic_tube 2 6, welded_frame 2 5, propeller 2 4",
            "bedrock_builders 1: street_light 3 8, light_highbay 3 8, light_flood 4 10, welded_frame 2 6, steel_plate 24 64, aluminum_plate 16 48",
            "volt_wire 1: cooling_fin_stack 1 3, battery_bank 1 3, electronics_enclosure 6 16",
            "atlas_aerospace 1: titanium_bar_blanks 8 24, airframe_tube_set 2 5",
            "northgate_arms 1: hardened_barrel 3 8, vertical_grip 4 10, extended_mag 3 8, magnum_ammo 64 160",
            "industrial_bank 1: titanium_cut_panel 3 8, steel_chestplate 2 5",
            "hartmann_machine_tools 2: cbn_insert 6 16, spindle_upgrade_1 1 3, precision_kit 1 1, coolant_system 1 2, inconel_cut_panel 3 8",
            "atlas_aerospace 2: wing_spar 2 5, titanium_landing_forging 2 4, fuel_tank 2 5, avionics_bay 2 4, uav_airframe 1 4, prepreg_sheet 2 6, micro_screw 64 160",
            "helix_propulsion 2: blisk_rotor 2 4, turbine_main_shaft 1 3, turbine_blade 12 32, vehicle_engine 1 3, pressure_vessel 2 5, inconel_plate 8 24",
            "bayside_shipyard 2: welded_hull_section 2 6, main_shaft_bearing_s 2 5, cooling_pump_s 2 5",
            "machinist_union 2: knee_implant 6 16, titanium_fixation_pin 24 64",
            "skyfield_robotics 2: robot_chassis 1 4, servo_pack 1 3, robot_arm 1 1, agv_robot 1 1, cargo_drone 1 1",
            "northgate_arms 2: red_dot_sight 3 8, holo_sight 2 5, scope_4x 3 8, scope_8x 2 5, laser_module 3 8",
            "ironclad_security 2: ballistic_helmet 2 6, ballistic_vest 2 5, titanium_plate 16 48",
            "orbital_launch_services 2: payload_fairing 1 4, solar_panel_frame 8 20",
            "atlas_aerospace 3: jet_engine 1 2, composite_panel 2 5, titanium_lattice_bracket 2 5",
            "helix_propulsion 3: inconel_injector 1 3, inconel_turbopump_impeller 1 3, gas_blade_set_m 1 4, nozzle_ring_m 2 5",
            "ironvale_defense 3: exo_helmet 1 3, exo_chestplate 1 2, power_cell 2 6, sentry_turret_housing 2 5, stealth_inlet_duct 1 2, attack_helicopter 1 1, transport_helicopter 1 1, heavy_lift_helicopter 1 1, ifv_w 1 2, mrap_w 1 2, shorad_w 1 1, laser_w 1 1",
            "bayside_shipyard 3: generator_set_m 1 2",
            "skyfield_robotics 3: shop_robot 1 2, sensor_suite 1 2, automation_module 2 4",
            "ironvale_defense 4: stealth_jet 1 1, jet_strike_w 1 1, jet_light_w 1 2, bomber_stealth_w 1 1, bomber_fast_w 1 1, bomber_heavy_w 1 1"};
    static {
        for (String l : MORE) {
            String[] h = l.substring(0, l.indexOf(':')).split(" ");
            for (String e : l.substring(l.indexOf(':') + 1).split(",")) { String[] f = e.trim().split(" "); p(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), h[0], Integer.parseInt(h[1]), -1); }
        }
    }
    public static void addQuick(String item) { if (!QUICK.contains(item)) QUICK.add(item); }
    public static void addExport(String item, int min, int max, int tier) { EXPORTS.add(new Object[]{item, min, max, tier}); }

    /** An order for this item under another customer's name, with the numbers of the first existing order for it. False when there is none. */
    public static boolean copyPool(String item, String issuer) {
        String id = Prices.ind(item);
        for (Pool pl : POOL) if (pl.item.equals(id)) { POOL.add(new Pool(id, pl.minQ, pl.maxQ, issuer, pl.tier, pl.minGrade)); return true; }
        return false;
    }
    /** Open bid contracts per tier: something for every rank. */
    private static final int[] OPEN_BIDS = {20, 24, 20, 20, 10};
    private static final int OPEN_QUICK = 30, OPEN_EXPORTS = 16;
    /** New orders one server tick makes at most, so filling the board never makes a long tick. */
    private static final int PER_TICK = 20;

    /** Bluewater Shipping bulk exports: item, min, max qty, tier. */
    private static final List<Object[]> EXPORTS = new ArrayList<>(Arrays.asList(new Object[][] {
            {"steel_plate", 256, 512, 1}, {"aluminum_plate", 128, 256, 1}, {"shaft", 32, 64, 1}, {"gear", 48, 96, 1}, {"bushing", 96, 192, 1},
            {"bracket", 64, 128, 1}, {"titanium_ingot", 64, 128, 2}, {"steel_ingot", 256, 448, 0}, {"frame_rail", 48, 96, 2},
            {"structural_gusset", 96, 192, 1}, {"exhaust_pipe", 64, 128, 1}, {"bearing_race", 48, 96, 1}, {"steel_sheet_blank", 96, 192, 1}, {"hydraulic_line_set", 96, 192, 1}, {"spur_gear_set", 96, 192, 1},
            {"brake_rotor", 32, 64, 2}, {"engine_block", 16, 32, 2}, {"flywheel", 16, 48, 2}, {"hull_plate", 32, 80, 2}, {"nickel_ingot", 96, 192, 1}, {"aluminum_ingot", 256, 448, 0}, {"titanium_plate", 64, 128, 2}, {"inconel_plate", 32, 96, 2}}));
    /** Contract awards and big purchases this day, per stock id (consumed by the stock market). */
    public static final Map<String, Integer> AWARDS = new HashMap<>();
    public static void award(String company, int w) {
        String s = switch (company) { case "fdpa" -> "northgate_arms"; case "port_authority" -> "bluewater_shipping"; default -> company; };
        AWARDS.merge(s, w, Integer::sum);
    }
    private static final List<String> QUICK = new ArrayList<>(Arrays.asList(new String[] {"shaft", "bushing", "bracket", "gear", "cartridge_case", "pistol_barrel", "nose_cone", "fin_set",
            "frame_rail", "body_panel", "pistol_slide",
            "piston_rod", "valve_stem", "spur_gear_set", "exhaust_pipe", "bearing_race", "ground_shaft", "drilled_bracket", "plastic_housing", "connector_set", "plastic_panel_set",
            "ductwork_panel", "structural_gusset", "steel_sheet_blank", "aluminum_gasket_set", "steel_cut_panel", "fixture_plate", "ground_plate", "foundry_pattern", "forged_gear_blank",
            "tapped_manifold_block", "hydraulic_line_set", "battery_case", "electronics_enclosure", "router_jig_plate", "die_insert", "helical_gear", "brake_rotor", "vehicle_fender",
            "desk_dragon", "rocket_model", "gear_fidget", "mini_tank", "steel_plate", "aluminum_plate", "titanium_plate", "inconel_plate"}));

    static {
        for (String q : new String[]{"nav_light_set", "watertight_door", "anchor_chain_shot"}) addQuick(q);
        addExport("anchor_chain_shot", 48, 96, 1); addExport("hatch_cover", 16, 32, 2);
        p("command_console", 1, 3, "fdpa", 2, -1);
        p("video_wall_panel", 4, 16, "fdpa", 2, -1);
        p("lockdown_switch", 4, 16, "fdpa", 2, -1);
    }

    public static final String USED = "Orders do not take used goods or imported parts.";
    /** a vehicle item that was placed before: packUp and wreckStack put the hull (stampHealth) on it, a freshly built one has nothing */
    public static boolean used(ItemStack s) { return (s.getItem() instanceof net.indcomplex.vehicles.VehicleItem || s.getItem() instanceof net.indcomplex.defense.industry.DefenseItems.DefenseUnitItem) && s.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)
            || net.indcomplex.airdef.AirDef.isUsed(s); }   // 042 airdef: radars, launchers and rounds that were set up before
    /** used, or bought as an import: it can be built into something, but handing it in as it is would pay an order's fee for no work */
    public static boolean refused(ItemStack s) { return used(s) || net.indcomplex.managerbuy.Supplies.isImport(s); }
    /** For the check: does this board ever ask for it? */
    public static boolean asks(String item) {
        return POOL.stream().anyMatch(x -> x.item.equals(item)) || QUICK.stream().anyMatch(x -> Prices.ind(x).equals(item)) || EXPORTS.stream().anyMatch(x -> Prices.ind((String) x[0]).equals(item));
    }
    /** the player is short of this item and carries a used or imported one of it */
    public static boolean onlyUsed(ServerPlayer p, String item, int minGrade, int qty) {
        if (count(p, item, minGrade) >= qty) return false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (refused(s) && Prices.idOf(s.getItem()).equals(item)) return true; }
        return false;
    }
    public static boolean matches(ItemStack s, String item, int minGrade) {
        if (s.isEmpty() || refused(s) || !Prices.idOf(s.getItem()).equals(item)) return false;
        if (net.indcomplex.pharmalab.PharmaLab.unreleased(s, item)) return false;
        if (minGrade < 0) return true;
        Integer g = s.get(Machines.GRADE.get());
        return g != null && g <= minGrade;
    }
    public static int count(ServerPlayer p, String item, int minGrade) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (matches(s, item, minGrade)) n += s.getCount(); }
        return n;
    }
    public static int take(ServerPlayer p, String item, int minGrade, int n) {
        int own = 0;
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!matches(s, item, minGrade)) continue;
            int t = Math.min(n, s.getCount());
            if (net.indcomplex.clients.ClientMath.own(s)) own += t;
            s.shrink(t); n -= t;
        }
        return own;
    }

    public static final long ORBIT_BUDGET = 400_000;
    public static int repGain(ContractBoard.Contract c) { return c.kind == ContractBoard.QUICK ? 1 : 2 + 2 * c.tier; }

    // ------------------------------------------------------------------ generation

    /** Order fee on top of the goods value, by tier 0-4: honest work has to keep up with crime. Rivals bid 72-100 % of the budget, so a won bid brings about 80 % of it. */
    static final long[] FEE = {2000, 5000, 15000, 32000, 100000};
    /** Bulk exports take twice these; they keep the fees they had. */
    static final long[] EXPORT_FEE = {5000, 9000, 15000, 32000, 100000};
    static final long QUICK_FEE = 800;
    /** New quick jobs per game day. They pay at once, so without a cap they would be endless money. */
    static final int QUICK_PER_DAY = 45;
    /** The fee: grows with the order size (70-130 %), and is 40 % for things a shop sells (no easy buy-and-hand-over money). */
    static long fee(String item, long full, int qty, int lo, int hi, long now) {
        double size = hi > lo ? 0.7 + 0.6 * (qty - lo) / (hi - lo) : 1.0;
        long day = now / ContractBoard.DAY;
        if (!net.indcomplex.chips.FabLane.keepsFee(item))   // chips that became buyable keep the full fee: their orders take fab chips only
        for (String sup : Catalog.suppliers()) if (!sup.equals("rustys_salvage") && Catalog.sells(sup, item, day)) { size *= 0.4; break; }
        return Math.round(full * size);
    }
    private static int quickToday(ContractBoard b, long day) {
        int n = 0;
        for (var c : b.contracts) if (c.kind == ContractBoard.QUICK && (c.closeAt - (c.rush ? ContractBoard.DAY / 3 : ContractBoard.DAY)) / ContractBoard.DAY == day) n++;
        return n;
    }

    /** Their orders are left as they were before this fix, old and new (standing order on launcher and radar items). Empty it to drop that. */
    private static final Set<String> KEEP_AS_IS = Set.of("indcomplex:manpads_missile");   // 042: launcher and dish have places of their own (OrderSlots) and are handed in; an old order keeps its pay

    /** Only what the launch pad takes as payload can be an orbital order: orbited() is all that pays one. */
    static boolean satellite(String item) {
        return net.indcomplex.defense.Perks.perkFor(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))) != null;
    }

    /** Open and won orbital orders for something no rocket carries become normal orders. Only the kind changes. */
    static boolean toHandIn(ContractBoard.Contract c) {
        if (c.kind != ContractBoard.ORBITAL || c.state != ContractBoard.S_BIDDING && c.state != ContractBoard.S_AWARDED || satellite(c.item) || KEEP_AS_IS.contains(c.item)) return false;
        c.kind = ContractBoard.BID;
        return true;
    }

    private static ContractBoard.Contract make(Random r, Pool pl, int kind, long now, ContractBoard b) {
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++;
        c.kind = kind; c.item = pl.item; c.issuer = pl.issuer; c.tier = kind == ContractBoard.QUICK ? 0 : pl.tier;
        c.qty = pl.minQ + r.nextInt(pl.maxQ - pl.minQ + 1);
        c.minGrade = kind == ContractBoard.QUICK ? -1 : pl.minGrade;
        double mult = kind == ContractBoard.QUICK ? 1.30 + 0.1 * r.nextDouble() : 1.35 + 0.55 * r.nextDouble();
        double raw = newRaw(pl, kind, c.qty, mult, now);
        long step = raw > 5000 ? 100 : raw > 500 ? 10 : 5;
        c.budget = Math.max(step, Math.round(raw / step) * step);
        if (pl.tier == 4 && (satellite(pl.item) || KEEP_AS_IS.contains(pl.item))) c.kind = ContractBoard.ORBITAL;
        if (net.indcomplex.clients.Clients.on() && ContractSections.of(pl.item).equals("electronics"))
            c.budget = net.indcomplex.clients.ClientMath.boosted(c.budget, pl.item, c.qty, c.minGrade >= 0 && FabMade.item(pl.item), now / ContractBoard.DAY);
        if (c.kind == ContractBoard.ORBITAL && satellite(pl.item) && net.indcomplex.core.Lanes.on("space")) c.budget = ORBIT_BUDGET;
        c.state = ContractBoard.S_BIDDING;
        long day = now / ContractBoard.DAY;
        if (MarketEvents.has(day, MarketEvents.Type.DEFENSE_BOOST) && (pl.issuer.equals("fdpa") || pl.issuer.equals("northgate_arms") || pl.issuer.equals("ironvale_defense")))
            c.budget = Math.round(c.budget * 1.25 / 5) * 5;
        c.closeAt = now + ContractBoard.DAY;
        if (kind == ContractBoard.QUICK && MarketEvents.has(day, MarketEvents.Type.RUSH_ORDERS)) {
            c.rush = true; c.budget *= 2; c.closeAt = now + ContractBoard.DAY / 3;
        }
        c.launchOnly = OrderPay.ship(pl.item) != null;
        long floor = OrderPay.shipFloor(pl.item, c.qty);
        if (floor > 0) c.budget = Math.max(c.budget, (long) Math.ceil(floor * (1.10 + 0.10 * r.nextDouble()) / 100) * 100);
        // 042 airdef: below (after every bonus: buying one ready-made and handing it in always loses)
        boolean boom = MarketEvents.has(day, MarketEvents.Type.DEFENSE_BOOST) && (pl.issuer.equals("fdpa") || pl.issuer.equals("ironvale_defense"));
        long set = net.indcomplex.airdef.AirMake.budget(pl.item, c.qty, (mult - 1.35) / 0.55, boom ? 1.25 : 1);
        if (set > 0) c.budget = set;
        c.deliverBy = c.closeAt + 3 * ContractBoard.DAY;
        return c;
    }

    private static double oldRaw(Pool pl, int kind, int qty, double mult, long now) {
        return Prices.base(pl.item) * Math.max(net.indcomplex.aero.AeroPay.k(pl.item), net.indcomplex.pharma.PharmaPay.k(pl.item)) * net.indcomplex.pharmalab.PharmaLabPay.k(pl.item) * qty * mult + orderFee(pl, kind, qty, now);
    }
    private static long orderFee(Pool pl, int kind, int qty, long now) {
        long full = kind == ContractBoard.QUICK ? QUICK_FEE : FEE[Math.min(pl.tier, 4)];
        if (kind != ContractBoard.QUICK && basic(pl.item, pl.tier)) full = basicFee(full, Prices.base(pl.item) * Math.max(net.indcomplex.aero.AeroPay.k(pl.item), net.indcomplex.pharma.PharmaPay.k(pl.item)) * net.indcomplex.pharmalab.PharmaLabPay.k(pl.item) * qty);
        return fee(pl.item, full, qty, pl.minQ, pl.maxQ, now);
    }
    /** No machine bonus, no own order group, not a ship, not electronics, not one of the items left as they were. */
    static boolean basic(String item, int tier) {
        return (tier == 2 || tier == 3) && OrderPay.bonus(item) == 0 && OrderSlots.group(item) == null && OrderPay.ship(item) == null
                && !OrderPay.NO_BONUS.contains(OrderPay.path(item)) && !net.indcomplex.economy.FabMade.item(item) && !satellite(item) && !KEEP_AS_IS.contains(item);
    }
    static long basicFee(long full, double goods) { return Math.min(full, Math.round(full / 4.0 + 8 * goods)); }
    /** For the check: {fee now, fee before} of the first tier 2 or 3 pool order that is (or is not) basic, smallest size. */
    static Object[] feeSample(boolean basic, long now) {
        for (Pool pl : POOL) if ((pl.tier == 2 || pl.tier == 3) && Prices.priced(pl.item) && basic(pl.item, pl.tier) == basic && (basic ? Prices.base(pl.item) * pl.minQ < 1000 : OrderPay.bonus(pl.item) > 0))
            return new Object[]{pl.item, orderFee(pl, ContractBoard.BID, pl.minQ, now), fee(pl.item, FEE[pl.tier], pl.minQ, pl.minQ, pl.maxQ, now)};
        return null;
    }
    /** The old sum, or goods + fee + equipment bonus where that is more (a high AeroPay/PharmaPay factor is kept). */
    private static double newRaw(Pool pl, int kind, int qty, double mult, long now) {
        long set = net.indcomplex.airdef.AirMake.budget(pl.item, qty, (mult - 1.35) / 0.55, 1);   // 042: air defense pays by the ready-made price
        if (set > 0) return set;
        double goods = (double) Prices.base(pl.item) * qty * mult + orderFee(pl, kind, qty, now);
        goods += OrderPay.extra(pl.item);
        return Math.max(oldRaw(pl, kind, qty, mult, now), goods);
    }
    /** For checks: one full board of its own (the live board is not touched). */
    public static ContractBoard scratch(MinecraftServer s, long day, int firstId) { ContractBoard b = new ContractBoard(); b.nextId = firstId; generate(s, b, day); return b; }
    /** Milliseconds for one full day's orders on an empty scratch board (the live board is not touched). */
    static long timeGenerate(MinecraftServer s, long day) {
        long t = System.nanoTime();
        generate(s, new ContractBoard(), day);
        return (System.nanoTime() - t) / 1_000_000;
    }
    /** {qty, old budget, new budget} of one order for the report: smallest quantity, middle roll, no market event. */
    static long[] samplePay(String item, long now) { return samplePay(item, 0, 0, now); }
    /** As samplePay(item, now) with a set quantity and tier (0 = a quick job) for the report; qty 0 = the pool's smallest. */
    static long[] samplePay(String item, int qty, int tier, long now) {
        Pool pl = null;
        for (Pool p : POOL) if (p.item.equals(item)) { pl = p; break; }
        if (pl == null) pl = new Pool(item, 1, 1, "fdpa", 3, -1);
        if (qty > 0) pl = new Pool(item, qty, qty, pl.issuer, tier, pl.minGrade);
        double mult = pl.tier == 0 ? 1.35 : 1.625;
        int kind = pl.tier == 0 ? ContractBoard.QUICK : ContractBoard.BID;
        long old = rounded(oldRaw(pl, kind, pl.minQ, mult, now)), neu = rounded(newRaw(pl, kind, pl.minQ, mult, now));
        long floor = OrderPay.shipFloor(item, pl.minQ);
        if (floor > 0) neu = Math.max(neu, (long) Math.ceil(floor * 1.15 / 100) * 100);
        return new long[]{pl.minQ, old, neu};
    }
    /** For the check: the smallest budget a board order of exactly this many can have today (lowest roll), 0 = the board never asks for so many. */
    public static long leastBudget(String item, int qty, long now) {
        long least = 0;
        for (Pool p : POOL) {
            if (!p.item.equals(item) || qty < p.minQ || qty > p.maxQ) continue;
            long b = rounded(newRaw(p, ContractBoard.BID, qty, 1.35, now));
            if (net.indcomplex.clients.Clients.on() && ContractSections.of(item).equals("electronics"))
                b = net.indcomplex.clients.ClientMath.boosted(b, item, qty, p.minGrade >= 0 && FabMade.item(item), now / ContractBoard.DAY);
            if (least == 0 || b < least) least = b;
        }
        return least;
    }
    private static long rounded(double raw) {
        long step = raw > 5000 ? 100 : raw > 500 ? 10 : 5;
        return Math.max(step, Math.round(raw / step) * step);
    }

    private static int open(ContractBoard b, boolean quick) {
        int n = 0;
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.mark.isEmpty() && c.kind != ContractBoard.EXPORT && (c.kind == ContractBoard.QUICK) == quick && !net.indcomplex.clients.Customers.is(c.issuer)) n++;
        return n;
    }
    private static int openExport(ContractBoard b) {
        int n = 0;
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.kind == ContractBoard.EXPORT) n++;
        return n;
    }

    /** The budget a new bid order of this size would get today, at the middle roll. */
    public static long freshBudget(String item, int qty, int tier, long now) { return samplePay(item, qty, tier, now)[2]; }
    /** False for ships, launches, medicine, aircraft and other orders that have their own places. */
    public static boolean plainOrder(String item) { return !net.indcomplex.satellite.Retired.is(item) && OrderSlots.group(item) == null && OrderPay.ship(item) == null && !OrderPay.special(item) && !satellite(item); }
    /** True when a machine job gives this item a quality grade. */
    public static boolean graded(String item) {
        for (var j : net.indcomplex.machine.Jobs.all()) if (j.graded() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(j.result().getItem()).toString().equals(item)) return true;
        return false;
    }

    public static void generate(MinecraftServer s, ContractBoard b, long day) { generate(s, b, day, Integer.MAX_VALUE); }

    /** The next few orders of a board that is being filled, one call per server tick. Does nothing on a full board. */
    static void fill(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        if (!b.filling) return;
        long t = System.nanoTime();
        int made = generate(s, b, Bank.now(s) / ContractBoard.DAY, PER_TICK);
        b.filling = made >= PER_TICK;
        net.indcomplex.IndComplex.LOG.info("contracts fill: {} new in {} ms{}", made, (System.nanoTime() - t) / 1_000_000, b.filling ? "" : ", board full");
    }

    /** Makes at most max new orders, returns how many. */
    private static int generate(MinecraftServer s, ContractBoard b, long day, int max) {
        int made = 0;
        long now = Bank.now(s);
        Random r = new Random(s.overworld().getSeed() * 31 + day * 977 + b.nextId);
        // quick jobs, simple parts; nothing that was on the board in the last two days as long as there is something else
        int want = OPEN_QUICK;
        List<ContractBoard.Contract> fresh = new ArrayList<>();
        int guard = 0;
        while (open(b, true) < want && quickToday(b, day) < QUICK_PER_DAY && made < max && guard++ < 600) {
            String it = Prices.ind(QUICK.get(r.nextInt(QUICK.size())));
            if (!Prices.priced(it)) continue;
            boolean dup = false;
            for (var c : b.contracts) if ((c.state == ContractBoard.S_BIDDING || guard < 120) && c.kind == ContractBoard.QUICK && c.item.equals(it)) dup = true;
            if (dup) continue;
            long unit = Prices.base(it); int qMax = it.endsWith("cartridge_case") ? 48 : unit <= 6 ? 20 : unit <= 30 ? 10 : unit <= 60 ? 6 : 4;
            Pool pl = new Pool(it, it.endsWith("cartridge_case") ? 16 : 2, qMax, issuerFor(it), 0, -1);
            var c = make(r, pl, ContractBoard.QUICK, now, b);
            b.contracts.add(c); fresh.add(c); made++;
        }
        // the places of their own (medicine, clean-room equipment, ships, aircraft), first, so an older world has them at once
        for (OrderSlots.Group g : OrderSlots.Group.values()) made = slots(b, r, now, made, max, g);
        // 043: finished satellites, handed in (one order per customer)
        for (String[] o : net.indcomplex.satellite.SatOrders.missing(b, r)) if (made < max && Prices.priced(o[1])) { b.contracts.add(make(r, new Pool(o[1], 1, 2, o[0], 3, -1), ContractBoard.BID, now, b)); made++; }
        // bid contracts: keep some open in every tier
        guard = 0;
        int[] have = new int[OPEN_BIDS.length];
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.mark.isEmpty() && c.kind != ContractBoard.QUICK && c.kind != ContractBoard.EXPORT && !net.indcomplex.satellite.SatOrders.is(c.issuer) && OrderSlots.group(c.item) == null && !net.indcomplex.clients.Customers.is(c.issuer)) have[Math.min(c.tier, 4)]++;
        for (int tier = 0; tier < OPEN_BIDS.length; tier++) {
            List<Pool> pick = new ArrayList<>();
            for (Pool pl : POOL) if (pl.tier == tier && Prices.priced(pl.item) && !net.indcomplex.core.Lanes.hidden(pl.item)
                    && (!satellite(pl.item) || net.indcomplex.core.Lanes.on(net.indcomplex.satellite.Satellites.LANE))   // 043: nobody can build one while it is off
                    && OrderSlots.group(pl.item) == null && (!OrderPay.special(pl.item) || OrderPay.equipped(s, null, pl.item))) pick.add(pl);
            if (!net.indcomplex.core.Lanes.on("command")) pick.removeIf(pl -> pl.item.endsWith(":command_console") || pl.item.endsWith(":video_wall_panel") || pl.item.endsWith(":lockdown_switch"));   // switched off: no new orders
            Collections.shuffle(pick, r);
            for (int pass = 0; pass < 2; pass++) for (Pool pl : pick) {   // first pass: only what was not on the board in the last two days
                if (have[tier] >= OPEN_BIDS[tier] || made >= max) break;
                boolean dup = false;
                for (var c : b.contracts) if (c.mark.isEmpty() && !net.indcomplex.satellite.SatOrders.is(c.issuer) && (pass == 0 || c.state == ContractBoard.S_BIDDING) && c.kind != ContractBoard.QUICK && c.kind != ContractBoard.EXPORT && c.item.equals(pl.item) && !net.indcomplex.clients.Customers.is(c.issuer)) { dup = true; break; }
                if (dup) continue;
                b.contracts.add(make(r, pl, ContractBoard.BID, now, b)); have[tier]++; made++;
            }
        }
        // Bluewater export orders
        guard = 0;
        while (openExport(b) < OPEN_EXPORTS && made < max && guard++ < 300) {
            Object[] e = EXPORTS.get(r.nextInt(EXPORTS.size()));
            String it = Prices.ind((String) e[0]);
            if (!Prices.priced(it) || net.indcomplex.core.Lanes.hidden(it)) continue;
            boolean dup = false;
            for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.kind == ContractBoard.EXPORT && c.item.equals(it)) dup = true;
            if (dup) continue;
            int lo = (Integer) e[1], hi = (Integer) e[2];
            Pool pl = new Pool(it, lo, hi, "bluewater_shipping", (Integer) e[3], -1);
            var c = make(r, pl, ContractBoard.EXPORT, now, b);
            if (lo >= 16) c.qty = (c.qty / 16) * 16;   // small orders (computers, racks) would round to 0
            c.budget = Math.max(100, Math.round((Prices.base(it) * c.qty * (1.30 + 0.30 * r.nextDouble()) + fee(it, 2 * EXPORT_FEE[(Integer) e[3]], c.qty, lo, hi, now) + OrderPay.extra(it)) / 50) * 50);
            if (net.indcomplex.clients.Clients.on() && ContractSections.of(it).equals("electronics"))
                c.budget = net.indcomplex.clients.ClientMath.boosted(c.budget, it, c.qty, false, day);
            c.closeAt = now + 2 * ContractBoard.DAY;
            b.contracts.add(c); fresh.add(c); made++;
        }
        MarketAnnounce.rushBroadcast(s, fresh.stream().filter(c -> c.rush).toList());
        b.setDirty();
        return made;
    }

    /** One entry per item of this group that can be ordered in this world. */
    private static List<Pool> slotPool(OrderSlots.Group g) {
        Map<String, Pool> out = new LinkedHashMap<>();
        for (Pool pl : POOL) if (OrderSlots.group(pl.item) == g && Prices.priced(pl.item) && !net.indcomplex.core.Lanes.hidden(pl.item) && OrderSlots.deliverable(pl.item, g)) out.putIfAbsent(pl.item, pl);
        return new ArrayList<>(out.values());
    }
    private static Map<String, Integer> openSlots(ContractBoard b, OrderSlots.Group g) {
        Map<String, Integer> open = new HashMap<>();
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING && c.mark.isEmpty() && c.kind != ContractBoard.QUICK && c.kind != ContractBoard.EXPORT && OrderSlots.group(c.item) == g && !net.indcomplex.clients.Customers.is(c.issuer))
            open.merge(c.item, 1, Integer::sum);
        return open;
    }
    /** How many of one item may be open together so the group can reach its number. */
    private static int each(OrderSlots.Group g, int items) { return items == 0 ? 0 : (g.want + items - 1) / items; }
    private static boolean slotShort(ContractBoard b) {
        for (OrderSlots.Group g : OrderSlots.Group.values()) {
            int items = slotPool(g).size();
            int want = g.want - OrderSlots.waiting(b, g);
            if (openSlots(b, g).values().stream().mapToInt(i -> i).sum() < Math.min(want, items * each(g, items))) return true;
        }
        return false;
    }
    /** Fills the group's places: the item with the fewest open orders goes first, starter medicines before the others. */
    private static int slots(ContractBoard b, Random r, long now, int made, int max, OrderSlots.Group g) {
        List<Pool> pool = slotPool(g);
        Collections.shuffle(pool, r);
        Map<String, Integer> open = openSlots(b, g);
        int have = open.values().stream().mapToInt(i -> i).sum(), cap = each(g, pool.size()), want = g.want - OrderSlots.waiting(b, g);
        while (have < want && made < max) {
            Pool best = null;
            for (Pool pl : pool) {
                int n = open.getOrDefault(pl.item, 0);
                if (n >= cap) continue;
                int m = best == null ? Integer.MAX_VALUE : open.getOrDefault(best.item, 0);
                if (n < m || n == m && g == OrderSlots.Group.MEDICINE && pl.tier == 0 && best.tier != 0) best = pl;
            }
            if (best == null) break;
            b.contracts.add(make(r, best, ContractBoard.BID, now, b));
            open.merge(best.item, 1, Integer::sum); have++; made++;
        }
        return made;
    }

    private static String issuerFor(String it) {
        for (Pool p : POOL) if (p.item.equals(it)) return p.issuer;
        return "meridian_motors";
    }

    private static void fail(MinecraftServer s, ContractBoard b, EconData d, ContractBoard.Contract c, long now, String how) {
        end(c, ContractBoard.S_FAILED, now);
        if (c.winner != null && !c.excused.contains(c.winner)) net.indcomplex.progress.Feed.failed(s, c);
        if (c.winner != null && !c.excused.contains(c.winner)) {   // excused: taken before the recipe moved
            int pen = penalty(c);
            d.rep.put(c.winner, Math.max(0, d.rep(c.winner) - pen));
            Bank.tell(s, c.winner, "Contract #" + c.id + how + ", -" + pen + " reputation.", false);
        }
        b.setDirty();
        d.setDirty();
    }
    /** 043 crew: what giving up a won contract costs, the same as not delivering it in time. */
    public static int penalty(ContractBoard.Contract c) { return c.winner == null || c.excused.contains(c.winner) ? 0 : 3 + c.tier; }
    /** The winner gives up a contract. "" = done, else why not. */
    public static String drop(MinecraftServer s, UUID who, int cid) {
        ContractBoard b = ContractBoard.get(s);
        ContractBoard.Contract c = b.find(cid);
        if (c == null || c.state != ContractBoard.S_AWARDED) return "That contract is not open any more.";
        if (!who.equals(c.winner)) return "Only the one who won it can drop it.";
        if (c.delivered > 0 || net.indcomplex.ship.Ship.inTransit(s, c.id) || net.indcomplex.ship.Ship.arrivedFor(s, c.id)) return "Its goods are already on the way.";
        fail(s, b, EconData.get(s), c, Bank.now(s), " was dropped");
        return "";
    }

    // ------------------------------------------------------------------ tick

    public static void tick(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        long now = Bank.now(s), day = now / ContractBoard.DAY;
        EconData d = EconData.get(s);
        for (var c : b.contracts) {
            if (c.kind == ContractBoard.QUICK && c.state == ContractBoard.S_BIDDING && now >= c.closeAt) { end(c, ContractBoard.S_EXPIRED, now); b.setDirty(); }
            else if (c.kind != ContractBoard.QUICK && c.state == ContractBoard.S_BIDDING && now >= c.closeAt) { close(s, b, d, c, now); b.setDirty(); }
            else if (c.state == ContractBoard.S_LOADED && now >= c.closeAt) { payExport(s, b, d, c, now, "no ship came, the dock paid out on the fallback timer"); }
            else if (c.state == ContractBoard.S_AWARDED && now > c.deliverBy && !net.indcomplex.ship.Ship.arrivedFor(s, c.id)) {
                net.indcomplex.shipyard.YardDeals.failed(s, c);   // 043 yard: a country takes its step payments back
                net.indcomplex.defense.industry.DefenseContracts.failed(s, c);   // 043 defense_industry: takes signing advance back
                fail(s, b, d, c, now, " was NOT delivered in time: cancelled");
            }
        }
        boolean removed = b.contracts.removeIf(c -> c.endedAt > 0 && now - c.endedAt > 2 * ContractBoard.DAY);
        if (removed) b.setDirty();
        Stocks.tick(s, day);
        DockLabel.refresh(s);
        if (b.lastDay != day || open(b, false) < 66 || (open(b, true) < 22 && quickToday(b, day) < QUICK_PER_DAY) || openExport(b) < 12
                || slotShort(b) || net.indcomplex.satellite.SatOrders.shortOf(b)) { b.lastDay = day; b.filling = true; }
    }

    private static void end(ContractBoard.Contract c, int state, long now) { c.state = state; c.endedAt = now; }

    public static void closeNow(MinecraftServer s, int cid) {
        ContractBoard b = ContractBoard.get(s);
        var c = b.find(cid);
        if (c != null && c.state == ContractBoard.S_BIDDING) close(s, b, EconData.get(s), c, Bank.now(s));
    }

    private static void close(MinecraftServer s, ContractBoard b, EconData d, ContractBoard.Contract c, long now) {
        Map<String, Long> rivals = ContractBoard.rivalBids(c);
        UUID bp = null; long bv = Long.MAX_VALUE;
        for (var e : c.bids.entrySet()) {
            long v = e.getValue();
            if (!c.mark.isEmpty() && !net.indcomplex.progress.Certified.mayWin(s, e.getKey())) continue;
            if (v < bv || (v == bv && bp != null && d.rep(e.getKey()) > d.rep(bp))) { bp = e.getKey(); bv = v; }
        }
        String rb = null; long rv = Long.MAX_VALUE;
        for (var e : rivals.entrySet()) if (e.getValue() < rv) { rv = e.getValue(); rb = e.getKey(); }
        String item = Prices.nice(c.item);
        if (bp != null && bv <= rv) {
            c.state = ContractBoard.S_AWARDED; c.winner = bp; c.winBid = bv; c.winnerName = c.bidderNames.getOrDefault(bp, "A player");
            c.deliverBy = now + (c.kind == ContractBoard.EXPORT ? 5 : 3) * ContractBoard.DAY;
            if (!c.mark.isEmpty()) { c.deliverBy = now + 6 * ContractBoard.DAY; net.indcomplex.progress.Certified.won(s, c); }
            long given = net.indcomplex.clients.Customers.is(c.issuer) ? net.indcomplex.clients.ClientOrders.won(s, c) : 0;
            award(c.issuer, 1 + c.tier);
            if (c.kind == ContractBoard.BID && c.mark.isEmpty() && !net.indcomplex.clients.Customers.is(c.issuer)) OrderSlots.hold(b, c.item);
            Bank.tell(s, bp, "You WON contract #" + c.id + ": " + c.qty + "x " + item + " for " + Money.fmt(bv) + ". "
                    + (c.kind == ContractBoard.EXPORT ? "Load it into an Export Dock within 5 days (buy the dock on the Market from Bayside Shipyard, place it anywhere)." : OrderPay.ship(c.item) != null ? "Deliver within 3 days: build her at your shipyard and launch her there (not at the market desk)."
                    : given > 0 ? "Deliver within " + given / 1200 + " minutes!" : !c.mark.isEmpty() ? "Deliver inspected parts by hand within 6 days." : "Deliver within 3 days!"), true);
            for (UUID u : c.bids.keySet()) if (!u.equals(bp))
                Bank.tell(s, u, "Lost contract #" + c.id + " (" + item + ") to " + c.winnerName + " at " + Money.fmt(bv) + ".", false);
        } else {
            end(c, ContractBoard.S_LOST, now);
            c.winnerName = Companies.get(rb) != null ? Companies.get(rb).name() : "a rival";
            c.winBid = rv;
            for (UUID u : c.bids.keySet())
                Bank.tell(s, u, "Lost contract #" + c.id + " (" + item + ") to " + c.winnerName + " at " + Money.fmt(rv) + " (you bid " + Money.fmt(c.bids.get(u)) + ").", false);
        }
        boolean ours = c.state == ContractBoard.S_AWARDED;
        net.indcomplex.prog3.Rivals.closed(s, c, ours ? c.winner : null, rb, rivals.keySet());
        if (!ours && rb != null) c.winnerName = net.indcomplex.prog3.Rivals.name(s, rb, c.winnerName);
        net.indcomplex.news.News.contractClosed(s, c, rv, rb);
        net.indcomplex.manage.Crew.bidClosed(s, c.id, c.qty + "x " + item, c.state == ContractBoard.S_AWARDED);
        if (c.state == ContractBoard.S_AWARDED) net.indcomplex.chain.ChainNet.autoStart(s, c);
    }

    /** Pay out an awarded/quick contract after items were taken. */
    public static void complete(ServerPlayer p, ContractBoard.Contract c) { complete(p, c, 0, null); }

    public static long complete(ServerPlayer p, ContractBoard.Contract c, long express) { return complete(p, c, express, null); }

    public static long complete(ServerPlayer p, ContractBoard.Contract c, long express, net.minecraft.core.BlockPos originPos) {
        MinecraftServer s = p.server;
        EconData d = EconData.get(s);
        long base = c.kind == ContractBoard.QUICK ? c.budget : c.winBid;
        long now = Bank.now(s);
        long extra = net.indcomplex.clients.ClientOrders.extra(s, c);
        long regular = c.kind == ContractBoard.QUICK ? 0 : net.indcomplex.progress.Regulars.extra(s, c, c.winner);
        long pay = base + extra + express + regular;
        end(c, ContractBoard.S_DONE, now);
        if (c.kind == ContractBoard.QUICK) { c.winner = p.getUUID(); c.winnerName = p.getGameProfile().getName(); c.winBid = c.budget; }
        boolean limited = c.kind == ContractBoard.ORBITAL && satellite(c.item) && net.indcomplex.space.contracts.Payouts.limited(p, pay);
        if (!limited) net.indcomplex.manage.Crew.contractPaid(p, c.id, pay, () -> Bank.deposit(p, pay, "Contract #" + c.id + " " + Prices.nice(c.item)));
        if (!limited && !c.launchOnly && c.winner != null) {
            net.minecraft.core.BlockPos pos = originPos;
            if (pos == null) {
                var om = net.indcomplex.orders.OrderManager.get(s);
                for (var o : om.orders(c.winner)) {
                    if (o.contractId == c.id) { pos = om.target(o); if (pos != null) break; }
                }
                if (pos == null) pos = om.crateOf(c.winner);
            }
            net.indcomplex.hq.my.PlantDesk.recordContractIncome(s, c.winner, pos, c.item, pay);
        }
        int gain = repGain(c);
        int before = d.tier(p.getUUID());
        d.rep.merge(p.getUUID(), gain, Integer::sum);
        int after = d.tier(p.getUUID());
        d.setDirty();
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Market] Contract #" + c.id + " complete: +" + Money.fmt(pay) + (limited ? " (counts toward the hourly satellite pay limit)" : "") + (regular > 0 && !limited ? " (" + Money.fmt(regular) + " regular customer bonus)" : "") + ", +" + gain + " rep."
                + (after > before ? " Promoted to " + EconData.TIER_NAMES[after] + "!" : "")));
        Bank.sound(p, net.indcomplex.core.ModSounds.CONTRACT_WIN.get());
        net.indcomplex.news.News.contractDelivered(p, c, pay);
        net.indcomplex.arms.Arms.contractDelivered(p, c.issuer, Math.min(pay, Math.round(Prices.base(c.item) * c.qty * 1.6)));
        award(c.issuer, 1 + c.tier);
        net.indcomplex.progress.Feed.done(s, c, limited ? 0 : pay);
        return pay;
    }

    // ------------------------------------------------------------------ exports

    public static void payExport(MinecraftServer s, ContractBoard b, EconData d, ContractBoard.Contract c, long now, String why) {
        end(c, ContractBoard.S_DONE, now);
        net.minecraft.core.BlockPos dockPos = c.dock != 0 ? net.minecraft.core.BlockPos.of(c.dock) : null;
        if (dockPos != null) DockLabel.clear(s.overworld(), dockPos);
        long extra = net.indcomplex.clients.ClientOrders.extra(s, c);
        extra += net.indcomplex.progress.Regulars.extra(s, c, c.winner);
        long totalPay = c.winBid + extra;
        net.indcomplex.manage.ManageData md = net.indcomplex.manage.ManageData.get(s);
        String account = md.contracts.remove(c.id);
        if (account != null) {
            md.own.remove(c.id);
            md.setDirty();
        }
        if (account != null && account.startsWith("b:") && net.indcomplex.business.BizData.get(s).biz.containsKey(net.indcomplex.manage.Crew.bizId(account))) {
            net.indcomplex.manage.Crew.credit(s, account, totalPay, "Export #" + c.id + " " + Prices.nice(c.item));
        } else {
            Bank.pay(s, c.winner, totalPay, "Export #" + c.id + " " + Prices.nice(c.item));
        }
        if (!c.launchOnly && c.winner != null) {
            net.indcomplex.hq.my.PlantDesk.recordContractIncome(s, c.winner, dockPos, c.item, totalPay);
        }
        int gain = repGain(c);
        d.rep.merge(c.winner, gain, Integer::sum);
        d.setDirty(); b.setDirty();
        award(c.issuer, 2 + c.tier);
        Bank.tell(s, c.winner, "Export #" + c.id + " shipped (" + why + "): +" + Money.fmt(totalPay) + ", +" + gain + " rep.", true);
        net.indcomplex.progress.Feed.done(s, c, totalPay);
    }

    /** Hooks.shipDeparted: pay every loaded export dock within 64 blocks of the departing ship's dock. */
    public static void shipDeparted(MinecraftServer s, net.minecraft.core.BlockPos dock) {
        ContractBoard b = ContractBoard.get(s);
        EconData d = EconData.get(s);
        long now = Bank.now(s);
        for (var c : new ArrayList<>(b.contracts)) {
            if (c.state != ContractBoard.S_LOADED) continue;
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.of(c.dock);
            if (pos.distSqr(dock) <= 64 * 64) payExport(s, b, d, c, now, "cargo ship departed");
        }
    }

    /** Hooks.payloadOrbited: a satellite reached orbit for this player. */
    public static void orbited(ServerPlayer p, ItemStack payload) {
        net.indcomplex.news.News.orbited(p, payload);
        ContractBoard b = ContractBoard.get(p.server);
        String id = Prices.idOf(payload.getItem());
        for (var c : b.contracts) {
            if ((c.kind == ContractBoard.ORBITAL || net.indcomplex.satellite.Retired.handIn(p.server, c.id)) && c.state == ContractBoard.S_AWARDED && p.getUUID().equals(c.winner) && c.item.equals(id)) {
                complete(p, c); b.setDirty();
                return;
            }
        }
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Market] " + Prices.nice(id) + " reached orbit, but you have no matching orbital contract."));
    }

    /** Dev: open orders per kind and tier, whether each can be delivered, and what the board costs to make and send. */
    public static int boardAudit(net.minecraft.commands.CommandSourceStack src) {
        MinecraftServer s = src.getServer(); ContractBoard b = ContractBoard.get(s);
        var log = net.indcomplex.IndComplex.LOG;
        Map<String, List<ContractBoard.Contract>> open = new TreeMap<>();
        for (var c : b.contracts) if (c.state == ContractBoard.S_BIDDING)
            open.computeIfAbsent(c.kind == ContractBoard.QUICK ? "quick" : c.kind == ContractBoard.EXPORT ? "export" : "tier" + c.tier, k -> new ArrayList<>()).add(c);
        int total = 0, bad = 0; Random r = new Random(b.nextId);
        for (var e : open.entrySet()) {
            total += e.getValue().size();
            log.info("board open {} {}", e.getKey(), e.getValue().size());
            for (var c : e.getValue()) if (maker(s, c).isEmpty()) { bad++; log.info("board NOMAKER {} #{} kind {} {}", e.getKey(), c.id, c.kind, c.item); }
            var c = e.getValue().get(r.nextInt(e.getValue().size()));
            log.info("board sample {} #{} {}x {} pay {} made by: {}", e.getKey(), c.id, c.qty, c.item, c.budget, maker(s, c));
        }
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(s.overworld());
        net.minecraft.nbt.CompoundTag args = new net.minecraft.nbt.CompoundTag(); args.putString("tab", "contracts");
        EconNet.state(p, args, "", true, true);   // warm up
        long t = System.nanoTime();
        var tag = EconNet.state(p, args, "", true, true);
        long sendUs = (System.nanoTime() - t) / 1000;
        var buf = io.netty.buffer.Unpooled.buffer();
        net.minecraft.network.FriendlyByteBuf.writeNbt(buf, tag);
        int bytes = buf.readableBytes(); buf.release();
        String line = "board total open " + total + ", all entries " + b.contracts.size() + ", without maker " + bad + ", generate " + timeGenerate(s, Bank.now(s) / ContractBoard.DAY)
                + " ms, state " + sendUs / 1000.0 + " ms, packet " + bytes + " bytes (" + tag.getList("contracts", 10).size() + " entries)";
        log.info(line);
        src.sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
        return 1;
    }
    /** What makes the item of an order: a machine a shop sells, a crafting recipe, a dry dock, or for a satellite the pad. Empty = nothing. */
    private static String maker(MinecraftServer s, ContractBoard.Contract c) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.item));
        if (c.kind == ContractBoard.ORBITAL && !satellite(c.item)) return KEEP_AS_IS.contains(c.item) ? "kept as before (orbital)" : "";
        if (OrderPay.ship(c.item) != null) return "shipyard";
        for (var m : net.indcomplex.machine.MakesIndex.machinesFor(item)) if (Prices.priced(Prices.ind(m.id))) return m.id;
        for (var rec : s.getRecipeManager().getRecipes()) if (rec.value().getResultItem(s.registryAccess()).is(item)) return "crafting";
        return "";
    }
    /** Dev: {orders seen, qty sum, pay sum, pay min, pay max} of this item's bulk export orders over 600 fresh boards. Touches no saved data. */
    public static long[] exportSample(MinecraftServer s, String item) { return exportSamples(s, List.of(item)).get(item); }

    /** The same for several products from one set of boards: 600 boards per product froze the server. */
    public static Map<String, long[]> exportSamples(MinecraftServer s, List<String> items) {
        long day = Bank.now(s) / ContractBoard.DAY;
        Map<String, long[]> out = new LinkedHashMap<>();
        for (String item : items) out.put(item, new long[]{0, 0, 0, Long.MAX_VALUE, 0});
        for (int i = 0; i < 600; i++) { ContractBoard x = new ContractBoard(); x.nextId = i * 50 + 1; generate(s, x, day); for (var c : x.contracts) { long[] v = c.kind == ContractBoard.EXPORT ? out.get(c.item) : null; if (v != null) { v[0]++; v[1] += c.qty; v[2] += c.budget; v[3] = Math.min(v[3], c.budget); v[4] = Math.max(v[4], c.budget); } } }
        return out;
    }

    /** Dev: average pay per kind and tier over 400 fresh boards, and how many quick jobs one day can bring. Touches no saved data. */
    public static int payAudit(net.minecraft.commands.CommandSourceStack src) {
        MinecraftServer s = src.getServer(); long day = Bank.now(s) / ContractBoard.DAY;
        Map<String, long[]> m = new TreeMap<>(); Random r = new Random(5); ContractBoard b = new ContractBoard();
        for (int i = 0; i < 4000; i++) { Pool pl = POOL.get(r.nextInt(POOL.size())); if (Prices.priced(pl.item)) add(m, "bid tier " + pl.tier, make(r, pl, ContractBoard.BID, Bank.now(s), b)); }
        for (int i = 0; i < 400; i++) { ContractBoard x = new ContractBoard(); x.nextId = i * 50 + 1; generate(s, x, day); for (var c : x.contracts) if (c.kind != ContractBoard.BID && c.kind != ContractBoard.ORBITAL) add(m, (c.kind == ContractBoard.QUICK ? "quick" : "export") + (c.rush ? " rush" : ""), c); }
        for (var e : m.entrySet()) { long[] v = e.getValue(); net.indcomplex.IndComplex.LOG.info("contractpay {}: n {} pay avg {} min {} max {} | goods avg {}", e.getKey(), v[0], v[1] / v[0], v[2], v[3], v[4] / v[0]); }
        Set<String> bad = new TreeSet<>(), all = new TreeSet<>(), cust = new TreeSet<>();
        for (Pool pl : POOL) { if (Prices.priced(pl.item)) { all.add(pl.item); cust.add(pl.issuer); if (Companies.get(pl.issuer) == null) bad.add("customer " + pl.issuer); } else bad.add(pl.item); }
        for (String x : QUICK) if (!Prices.priced(Prices.ind(x))) bad.add("quick " + x);
        for (Object[] x : EXPORTS) if (!Prices.priced(Prices.ind((String) x[0]))) bad.add("export " + x[0]);
        net.indcomplex.IndComplex.LOG.info("contractpay variety: {} different bid items, {} customers, {} quick items, {} export items; wrong names: {}", all.size(), cust.size(), QUICK.size(), EXPORTS.size(), bad);
        ContractBoard w = new ContractBoard(); Set<String> seen = new TreeSet<>(); int made = 0, again = 0; long t0 = System.nanoTime();
        for (int d = 0; d < 5; d++) {   // five days, everything on the board ends each day
            generate(s, w, day + d); Map<String, Integer> k = new TreeMap<>(); Set<String> today = new TreeSet<>();
            for (var c : w.contracts) if (c.state == ContractBoard.S_BIDDING) { today.add(c.item); k.merge(c.kind == ContractBoard.QUICK ? "quick" : c.kind == ContractBoard.EXPORT ? "export" : "tier " + c.tier, 1, Integer::sum); made++; end(c, ContractBoard.S_EXPIRED, d); }
            for (String x : today) if (!seen.add(x)) again++;
            net.indcomplex.IndComplex.LOG.info("contractpay day {}: open {} {}", d, k, today.stream().map(Prices::path).toList());
            int old = d - 1; w.contracts.removeIf(c -> c.endedAt < old);
            for (var c : w.contracts) c.closeAt -= ContractBoard.DAY;
        }
        net.indcomplex.IndComplex.LOG.info("contractpay five days: {} contracts, {} different items, {} came back, {} ms", made, seen.size(), again, (System.nanoTime() - t0) / 1000000);
        ContractBoard q = new ContractBoard(); int done = 0;
        for (int k = 0; k < 50; k++) { generate(s, q, day); for (var c : q.contracts) if (c.kind == ContractBoard.QUICK && c.state == ContractBoard.S_BIDDING) { end(c, ContractBoard.S_DONE, 1); done++; } }
        int fd = done; src.sendSuccess(() -> net.minecraft.network.chat.Component.literal("contractpay: done, quick jobs in one day at most " + fd), false);
        return 1;
    }
    private static void add(Map<String, long[]> m, String k, ContractBoard.Contract c) {
        long[] v = m.computeIfAbsent(k, x -> new long[]{0, 0, Long.MAX_VALUE, 0, 0}); v[0]++; v[1] += c.budget; v[2] = Math.min(v[2], c.budget); v[3] = Math.max(v[3], c.budget); v[4] += Prices.base(c.item) * c.qty;
    }
}
