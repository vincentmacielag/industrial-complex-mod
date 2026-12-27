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
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/** Base price table for every item in the mod, plus who buys what (sell bids). Built lazily once registries are frozen. */
public final class Prices {
    private Prices() {}

    public static final String METAL = "METAL", PART = "PART", BOUGHT = "BOUGHT", TOOLING = "TOOLING", MACHINE = "MACHINE",
            GEAR = "GEAR", PRODUCT = "PRODUCT", SCRAP = "SCRAP",
            BLOCK = "BLOCK", MATERIAL = "MATERIAL", FOOD = "FOOD";

    private static final Map<String, Long> BASE = new LinkedHashMap<>();
    private static final Map<String, String> CAT = new HashMap<>();
    private static final Map<String, Metal> METAL_OF = new HashMap<>();
    private static boolean built;

    public static String idOf(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    public static String ind(String path) { return "indcomplex:" + path; }
    public static String path(String id) { return id.substring(id.indexOf(':') + 1); }
    public static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return Items.AIR;
        return BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
    }
    public static boolean exists(String id) { return item(id) != Items.AIR; }
    public static String nice(String id) {
        if (net.indcomplex.shipyard.Warships.is(path(id))) return net.indcomplex.shipyard.ShipTypes.get(path(id)).label();   // 043 yard
        if (path(id).startsWith("naval_")) { String n = net.minecraft.network.chat.Component.translatable("item.indcomplex." + path(id)).getString(); if (!n.startsWith("item.")) return n; }
        StringBuilder sb = new StringBuilder();
        for (String w : path(id).split("_")) { if (w.isEmpty()) continue; if (w.equals("ai") || w.equals("uhp") || w.equals("gps")) { sb.append(w.toUpperCase(java.util.Locale.ROOT)).append(' '); continue; } sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); }
        return sb.toString().trim();
    }

    private static final double MACH_RATE = 2.0, MARKUP_T1 = 1.15, MARKUP_STEP = 0.05;

    private static void put(String id, long price, String cat) {
        if (price < 1) price = 1;
        if (!exists(id)) return;
        BASE.put(id, price);
        CAT.put(id, cat);
    }
    private static void put(Item it, long price, String cat) { put(idOf(it), price, cat); }
    private static void ind(String path, long price, String cat) { put(ind(path), price, cat); }

    private static synchronized void build() {
        if (built) return;
        built = true;
        for (Metal m : Metal.values()) {
            long p = m.ingotPrice;
            meta(Materials.INGOT.get(m).get(), p, m);
            meta(Materials.NUGGET.get(m).get(), Math.max(1, Math.round(p / 9.0)), m);
            if (Materials.PLATE.get(m) != null) meta(Materials.PLATE.get(m).get(), Math.round(p * 2.2), m);
            if (Materials.BLOCK.get(m) != null) meta(Materials.BLOCK.get(m).get().asItem(), p * 9, m);
            if (Materials.RAW.get(m) != null) {
                long raw = Math.max(1, Math.round(p * 0.6));
                meta(Materials.RAW.get(m).get(), raw, m);
                if (Materials.RAW_BLOCK.get(m) != null) meta(Materials.RAW_BLOCK.get(m).get().asItem(), raw * 9, m);
            }
        }
        put(Items.IRON_INGOT, 8, SCRAP);
        put(Items.COPPER_INGOT, 6, SCRAP);

        vanilla();
        // bought components
        ind("military_salvage", 140, BOUGHT); ind("command_post", 1500, BOUGHT);
        ind("circuit_board", 45, BOUGHT); ind("wiring_harness", 30, BOUGHT); ind("battery_pack", 60, BOUGHT);
        ind("solar_cell", 35, BOUGHT); ind("spring_kit", 15, BOUGHT);
        ind("propellant_charge", 80, BOUGHT); ind("explosive_charge", 120, BOUGHT);
        ind("formula_drum", 40, "LABSUPPLY"); ind("culture_media", 120, "LABSUPPLY"); ind("vial_pack", 25, "LABSUPPLY");
        ind("pack_stock", 30, "LABSUPPLY"); ind("gmp_air_unit", 2500, "LABSUPPLY");
        ind("allergy_tablets", 46, PART); ind("rehydration_salts", 19, PART); ind("saline_vials", 50, PART);
        ind("vaccine_vials", 434, PART); ind("injector_pens", 681, PART);
        ind("logic_chip", 98, PART); ind("power_chip", 202, PART); ind("memory_chip", 262, PART);
        if (made("processor_chip")) ind("processor_chip", 793, PART);
        if (made("ai_chip")) ind("ai_chip", 2957, PART);
        ind("carbide_insert", 25, TOOLING); ind("ceramic_insert", 60, TOOLING); ind("cbn_insert", 140, TOOLING);
        ind("spindle_upgrade_1", 600, TOOLING); ind("spindle_upgrade_2", 4000, TOOLING); ind("spindle_upgrade_3", 10000, TOOLING);
        ind("coolant_system", 900, TOOLING); ind("automation_module", 1500, TOOLING); ind("precision_kit", 2500, TOOLING);
        // machines
        for (var e : Machines.MACHINE_ITEMS.entrySet()) put(e.getValue().get(), e.getKey().price, MACHINE);
        // assemblies and products
        // automation (Skyfield Robotics) and vehicles (Ironvale Defense): priced only if the item exists
        ind("conveyor_belt", 120, BOUGHT); ind("robot_arm", 2500, BOUGHT); ind("part_bin", 200, BOUGHT); ind("agv_robot", 4500, BOUGHT); ind("mining_robot", 7000, BOUGHT);
        ind("shop_robot", 6000, BOUGHT); ind("cargo_drone", 3500, BOUGHT); ind("drone_pad", 900, BOUGHT); ind("charging_dock", 800, BOUGHT);
        ind("task_tablet", 400, BOUGHT); ind("export_dock", 600, BOUGHT); ind("shop_computer", net.indcomplex.computer.Computers.PRICE, BOUGHT);
        ind("armored_truck", 28000, PRODUCT); ind("car_hatchback", 2500, PRODUCT); ind("car_sedan", 7500, PRODUCT); ind("car_pickup", 14000, PRODUCT); ind("car_van", 18000, PRODUCT); ind("car_box_truck", 26000, PRODUCT); ind("car_sports", 45000, PRODUCT); ind("marine_engine", 3500, PRODUCT);
        ind("pickup_truck", 12000, PRODUCT); ind("forklift", 7500, PRODUCT); ind("apc", 30000, PRODUCT);
        // armor and tools: ingots used x1.5
        String[] gear = {"helmet", "chestplate", "leggings", "boots", "sword", "pickaxe", "axe", "shovel", "hoe"};
        int[] n = {5, 8, 7, 4, 2, 3, 3, 1, 2};
        for (Metal m : new Metal[]{Metal.STEEL, Metal.ALUMINUM, Metal.TITANIUM, Metal.INCONEL})
            for (int i = 0; i < gear.length; i++) ind(m.id + "_" + gear[i], Math.round(m.ingotPrice * n[i] * 1.5), GEAR);
        // its job is declared before the warhead's, so the sum below priced the warhead at nothing (10 instead of 109)
        ind("grenade_40mm", 109, PART);
        // 043 defense_industry: frozen bases for existing defense items, 15 components, and new twins
        net.indcomplex.defense.industry.DefenseBase.apply((id, price) -> put(id, price, PART));
        // machined parts from the job table
        for (Job j : Jobs.forPricing()) {   // includes retired jobs: the price of a jet or ship does not move
            Item out = j.output().get();
            String id = idOf(out);
            if (BASE.containsKey(id) || ProductLine.KEEP_LIST_PRICE.contains(id) || net.indcomplex.shipyard.NavalParts.listed(id) || net.indcomplex.defense.industry.DefenseBase.listed(id)) continue;
            double mat = 0;
            for (Job.Input in : j.inputs()) {
                ItemStack[] items = in.ingredient().getItems();
                if (items.length == 0) continue;
                mat += base(idOf(items[0].getItem())) * in.count();
            }
            double secs = j.ticks() / 20.0;
            double machining = secs * MACH_RATE * (1 + 0.4 * (j.minTier() - 1));
            double markup = MARKUP_T1 + MARKUP_STEP * (j.minTier() - 1);
            put(id, Math.max(2, Math.round((mat * markup + machining) / j.outCount())), PART);
        }
    }

    private static boolean made(String path) { return Jobs.forPricing().stream().anyMatch(j -> idOf(j.output().get()).equals(ind(path))); }

    private static void meta(Item it, long price, Metal m) {
        String id = idOf(it);
        put(id, price, METAL);
        if (BASE.containsKey(id)) METAL_OF.put(id, m);
    }

    public static long base(String id) {
        build();
        Long b = BASE.get(id);
        if (b != null) return b;
        var x = net.indcomplex.core.Shops.EXTRA.get(id);
        return x != null && exists(id) ? x.price() : 0L;
    }
    public static boolean priced(String id) { return base(id) > 0; }
    public static String cat(String id) {
        build();
        String c = CAT.get(id);
        if (c != null) return c;
        var x = net.indcomplex.core.Shops.EXTRA.get(id);
        return x != null ? x.category() : "";
    }
    public static Metal metalOf(String id) { build(); return METAL_OF.get(id); }
    public static Set<String> allIds() {
        build();
        Set<String> out = new LinkedHashSet<>(BASE.keySet());
        for (String k : net.indcomplex.core.Shops.EXTRA.keySet()) if (exists(k)) out.add(k);
        return out;
    }

    private static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static void mc(String path, long price, String cat) { put("minecraft:" + path, price, cat); }
    private static void vanilla() {
        for (String s : "stone,cobblestone,stone_bricks,mossy_cobblestone,smooth_stone,granite,diorite,andesite,polished_granite,polished_diorite,polished_andesite,deepslate,cobbled_deepslate,polished_deepslate,deepslate_bricks,deepslate_tiles,bricks,nether_bricks,sandstone,smooth_sandstone,cut_sandstone,red_sandstone,quartz_block,quartz_bricks,smooth_quartz,quartz_pillar,blackstone,polished_blackstone,prismarine,end_stone,tuff,calcite,dripstone_block,basalt,mud_bricks,terracotta".split(",")) {
            long p = s.startsWith("quartz") || s.equals("smooth_quartz") ? 12 : s.contains("polished") || s.contains("bricks") || s.contains("tiles") || s.contains("smooth") || s.contains("cut_") ? 4 : s.equals("cobblestone") ? 1 : 3;
            mc(s, p, BLOCK);
        }
        mc("obsidian", 40, BLOCK); mc("glass", 4, BLOCK); mc("glass_pane", 1, BLOCK); mc("tinted_glass", 18, BLOCK); mc("glowstone", 12, BLOCK);
        mc("sea_lantern", 15, BLOCK); mc("lantern", 8, BLOCK); mc("soul_lantern", 9, BLOCK); mc("torch", 1, BLOCK); mc("iron_bars", 6, BLOCK);
        mc("dirt", 1, BLOCK); mc("grass_block", 2, BLOCK); mc("podzol", 2, BLOCK); mc("mud", 2, BLOCK); mc("sand", 1, MATERIAL); mc("red_sand", 1, MATERIAL);
        mc("gravel", 1, MATERIAL); mc("clay", 12, MATERIAL); mc("clay_ball", 3, MATERIAL); mc("snow_block", 3, BLOCK); mc("ice", 4, BLOCK);
        for (String s : new String[]{"copper_block", "cut_copper", "exposed_copper", "weathered_copper", "oxidized_copper", "exposed_cut_copper", "weathered_cut_copper", "oxidized_cut_copper"}) mc(s, 54, BLOCK);
        mc("iron_block", 72, BLOCK); mc("gold_block", 810, BLOCK); mc("diamond_block", 4500, BLOCK); mc("emerald_block", 3600, BLOCK);
        mc("lapis_block", 180, BLOCK); mc("redstone_block", 90, BLOCK); mc("coal_block", 54, BLOCK);
        for (String w : new String[]{"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"}) {
            mc(w + "_log", 6, BLOCK); mc(w + "_planks", 2, BLOCK); mc("stripped_" + w + "_log", 7, BLOCK); mc(w + "_wood", 7, BLOCK);
            mc(w + "_stairs", 3, BLOCK); mc(w + "_slab", 1, BLOCK); mc(w + "_fence", 3, BLOCK); mc(w + "_door", 5, BLOCK);
        }
        mc("bamboo_block", 4, BLOCK); mc("bamboo_planks", 2, BLOCK);
        for (String c : COLORS) {
            mc(c + "_wool", 6, BLOCK); mc(c + "_concrete", 3, BLOCK); mc(c + "_concrete_powder", 2, BLOCK); mc(c + "_terracotta", 4, BLOCK);
            mc(c + "_glazed_terracotta", 7, BLOCK); mc(c + "_stained_glass", 5, BLOCK); mc(c + "_dye", 3, MATERIAL);
        }
        for (String s : "stone_stairs,stone_slab,cobblestone_stairs,cobblestone_slab,stone_brick_stairs,brick_stairs,sandstone_stairs,quartz_stairs,quartz_slab,cobblestone_wall,brick_slab".split(",")) mc(s, 2, BLOCK);
        // raw materials
        mc("coal", 4, MATERIAL); mc("charcoal", 4, MATERIAL); mc("raw_iron", 7, MATERIAL); mc("raw_copper", 5, MATERIAL); mc("raw_gold", 80, MATERIAL);
        mc("iron_nugget", 1, MATERIAL); mc("gold_ingot", 90, MATERIAL); mc("gold_nugget", 10, MATERIAL); mc("redstone", 6, MATERIAL); mc("lapis_lazuli", 10, MATERIAL);
        mc("diamond", 500, MATERIAL); mc("emerald", 400, MATERIAL); mc("amethyst_shard", 15, MATERIAL); mc("quartz", 6, MATERIAL); mc("flint", 2, MATERIAL);
        mc("string", 3, MATERIAL); mc("leather", 8, MATERIAL); mc("feather", 2, MATERIAL); mc("bone", 3, MATERIAL); mc("slime_ball", 12, MATERIAL);
        mc("gunpowder", 8, MATERIAL); mc("paper", 2, MATERIAL); mc("stick", 1, MATERIAL); mc("ink_sac", 5, MATERIAL); mc("glowstone_dust", 4, MATERIAL);
        mc("blaze_rod", 30, MATERIAL); mc("ender_pearl", 40, MATERIAL); mc("honeycomb", 10, MATERIAL); mc("bone_meal", 2, MATERIAL); mc("brick", 2, MATERIAL);
        // farming and food
        String[][] food = {{"bread", "5"}, {"apple", "4"}, {"wheat", "2"}, {"wheat_seeds", "1"}, {"carrot", "2"}, {"potato", "2"}, {"baked_potato", "3"},
                {"beetroot", "2"}, {"melon_slice", "1"}, {"melon", "8"}, {"pumpkin", "6"}, {"sugar_cane", "2"}, {"sugar", "3"}, {"cocoa_beans", "3"}, {"egg", "2"},
                {"milk_bucket", "12"}, {"cooked_beef", "9"}, {"cooked_porkchop", "9"}, {"cooked_chicken", "7"}, {"cooked_mutton", "8"}, {"cooked_cod", "6"},
                {"cooked_salmon", "7"}, {"beef", "5"}, {"porkchop", "5"}, {"chicken", "4"}, {"mutton", "4"}, {"cod", "3"}, {"salmon", "4"}, {"cake", "40"},
                {"pumpkin_pie", "12"}, {"cookie", "2"}, {"golden_apple", "300"}, {"golden_carrot", "60"}, {"sweet_berries", "2"}, {"honey_bottle", "12"},
                {"mushroom_stew", "8"}, {"hay_block", "18"}, {"kelp", "1"}, {"dried_kelp", "1"}, {"cactus", "2"}, {"bamboo", "1"}, {"beetroot_seeds", "1"},
                {"pumpkin_seeds", "1"}, {"melon_seeds", "1"}, {"oak_sapling", "2"}, {"red_mushroom", "3"}, {"brown_mushroom", "3"}};
        for (String[] f : food) mc(f[0], Long.parseLong(f[1]), FOOD);
    }

    // ------------------------------------------------------------------ fluctuation

    /** Deterministic value in [0,1) from (day, a, b). */
    public static double rnd(long day, String a, String b) {
        Random r = new Random(day * 1_000_003L + a.hashCode() * 31L + b.hashCode());
        r.nextDouble();
        return r.nextDouble();
    }
    /** Daily price fluctuation, +-15%. */
    public static double fluct(long day, String supplier, String id) { return 0.85 + 0.30 * rnd(day, supplier, id); }
    public static double bulk(int qty) { return qty >= 64 ? 0.88 : qty >= 16 ? 0.95 : 1.0; }

    // ------------------------------------------------------------------ sell side

    /** unit = whole dollars for the list; exact = what one really pays (normal Minecraft items can be worth cents). */
    public record Bid(String company, long unit, double exact) {}

    // ---- normal Minecraft items: one table of sell values (resource indcomplex_vanilla_prices.txt, made by tools/gen_vanilla_prices.py).
    // Hand-set for what you dig, farm or loot; anything craftable is worth its ingredients, so crafting never prints money.
    public static final String MINERS = "miners_exchange";
    public static final double MINERS_PAY = 0.60;
    private static Map<String, Double> VAN;
    private static synchronized Map<String, Double> van() {
        if (VAN != null) return VAN;
        Map<String, Double> m = new HashMap<>();
        try (var in = Prices.class.getResourceAsStream("/indcomplex_vanilla_prices.txt")) {
            if (in != null) for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String[] p = line.trim().split(" ");
                if (p.length == 2) m.put("minecraft:" + p[0], Double.parseDouble(p[1]));
            }
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("vanilla price table", e); }
        return VAN = m;
    }
    /** Sell value of a normal Minecraft item (0 = nobody buys it). */
    public static double vanillaValue(String id) { return van().getOrDefault(id, 0.0); }
    /** Worn tools and armor are worth what is left of them. */
    public static double wear(ItemStack s) { return s.isDamageableItem() && s.getMaxDamage() > 0 ? Math.max(0.1, 1.0 - s.getDamageValue() / (double) s.getMaxDamage()) : 1.0; }

    private static final Map<String, Map<String, Double>> ISSUER = new HashMap<>();
    private static void issuer(String company, double f, String paths) {
        Map<String, Double> m = ISSUER.computeIfAbsent(company, k -> new HashMap<>());
        for (String p : paths.split(",")) m.put(ind(p.trim()), f);
    }
    static {
        issuer("fdpa", 1.15, "service_pistol,carbine,battle_rifle,shotgun,rail_rifle,pistol_ammo,rifle_ammo,shotgun_shells,rail_slug,tactical_missile,warhead,solid_rocket_motor,guidance_unit,patrol_boat");
        issuer("fdpa", 1.08, "pistol_barrel,rifle_barrel,receiver,motor_casing");
        issuer("northgate_arms", 1.20, "service_pistol,carbine,battle_rifle,shotgun,rail_rifle,pistol_ammo,rifle_ammo,shotgun_shells,rail_slug");
        issuer("northgate_arms", 1.12, "pistol_barrel,rifle_barrel,receiver,pistol_slide,trigger_group,cartridge_case");
        issuer("fdpa", 1.15, "bullpup_rifle,anti_materiel_rifle,combat_shotgun,grenade_launcher,minigun,manpads,manpads_missile,heavy_mg_50cal,bmg_ammo,grenade_40mm,ammo_belt,ammo_can_50,anti_ship_missile");
        issuer("northgate_arms", 1.20, "bullpup_rifle,combat_shotgun,bmg_ammo,grenade_40mm,ammo_belt");
        issuer("atlas_aerospace", 1.18, "rocket_engine,avionics_bay,payload_fairing,fuel_tank,recon_satellite,comms_satellite,gps_satellite");
        issuer("atlas_aerospace", 1.10, "nose_cone,fin_set,heat_shield_panel,solar_panel_frame,guidance_housing,gimbal_mount");
        issuer("helix_propulsion", 1.20, "rocket_engine,solid_rocket_motor");
        issuer("helix_propulsion", 1.15, "nozzle,combustion_chamber,turbine_disk,turbopump_housing,injector_plate,impeller,manifold,motor_casing,gimbal_mount");
        issuer("meridian_motors", 1.12, "shaft,gear,bracket,bushing,motor_casing,body_panel,frame_rail,propeller,pistol_slide,manifold");
        issuer("orbital_launch_services", 1.12, "recon_satellite,comms_satellite,gps_satellite,fuel_tank,payload_fairing,avionics_bay,rocket_engine");
        issuer("port_authority", 1.10, "cargo_freighter,patrol_boat");
        issuer("ironvale_defense", 1.12, "car_hatchback,car_sedan,car_pickup,car_van,car_box_truck,car_sports,pickup_truck,armored_truck,apc,fighter_jet,helicopter,forklift,tank,attack_helicopter,transport_helicopter,heavy_lift_helicopter,stealth_jet,stealth_skin_panel,composite_armor_plate,composite_rotor_blade");
        issuer("meridian_motors", 1.02, "display_wind_turbine_set");
    }

    private static double supplierBuyFactor(String company, String id, String cat) {
        switch (cat) {
            case METAL: {
                Metal m = METAL_OF.get(id);
                return switch (company) {
                    case "skyline_metals" -> 0.50;
                    case "keystone_steel", "great_lakes_steel" -> m == Metal.STEEL ? 0.57 : 0;
                    case "bauxite_bay" -> m == Metal.ALUMINUM ? 0.58 : 0;
                    case "northfield_titanium" -> m == Metal.TITANIUM ? 0.58 : 0;
                    case "apex_superalloys" -> (m == Metal.NICKEL || m == Metal.INCONEL) ? 0.58 : 0;
                    default -> 0;
                };
            }
            case BOUGHT: return switch (company) {
                case "volt_wire" -> path(id).matches("circuit_board|wiring_harness|battery_pack|solar_cell|spring_kit") ? 0.5 : 0;
                case "redline_chemical" -> path(id).endsWith("_charge") ? 0.5 : 0;
                case "skyline_metals" -> 0.42;
                default -> 0;
            };
            case TOOLING: return company.equals("sparrow_tooling") ? 0.5 : 0;
            case MACHINE: return company.equals("hartmann_machine_tools") ? 0.45 : 0;
            case GEAR: return company.equals("skyline_metals") ? 0.45 : 0;
            case SCRAP: return company.equals("skyline_metals") ? 0.5 : 0;
            case BLOCK: case MATERIAL: return company.equals("bedrock_builders") ? 0.55 : 0;
            case FOOD: return company.equals("greenfield_farms") ? 0.55 : 0;
            case PRODUCT: return company.equals("bayside_shipyard") && path(id).equals("marine_engine") ? 0.5 : 0;
            case PART: return company.equals("bayside_shipyard") && path(id).matches("hull_plate|propeller") ? 0.5 : 0;
            default: return 0;
        }
    }

    /** Items worth less than this are left alone: buying cheap in one region and selling in another is part of the game. */
    static final double PROTECT_FROM = 10;
    /** 042 airdef: whole dollars to charge for one thing bought at a fixed spot or as a reload: list price + 10%, or more when somebody would pay more than that
     *  today or on one of the next 60 days, so nobody can buy here and sell there. 0 = no price, do not sell. */
    public static long spotPrice(String id, long day) {
        double p = base(id) * 1.1;
        if (p <= 0) return 0;
        for (long d = day; d <= day + 60; d++) p = Math.max(p, topAny(id, d) * 1.02);
        return (long) Math.ceil(p);
    }
    private static double dayMult(Companies.Company c, String id, String cat, long day) {
        return (0.92 + 0.16 * rnd(day, "bid" + c.id(), id)) * MarketEvents.bidMult(c.id(), id, cat, day);
    }
    /** Share of the base price this company pays for the item (0 = not interested). */
    private static double buyFactor(Companies.Company c, String id, String cat, boolean van, long day) {
        double f = 0;
        if (net.indcomplex.pharmalab.PharmaLabPay.noBuyer(id)) return 0;
        if (c.kind() == Companies.Kind.ISSUER) {
            f = ISSUER.getOrDefault(c.id(), Map.of()).getOrDefault(id, 0.0);
            var ib = net.indcomplex.core.Shops.BUYERS.get(c.id()); // modules (printing: drones/robots) add issuer bids here
            if (ib != null) f = Math.max(f, ib.of(id, day));
        }
        else if (c.kind() == Companies.Kind.SUPPLIER) {
            if (c.id().equals("rustys_salvage")) f = 0.30;
            else if (c.id().equals(MINERS)) f = van ? MINERS_PAY : 0;
            else f = supplierBuyFactor(c.id(), id, cat);
        } else if (c.kind() == Companies.Kind.TRADER || c.kind() == Companies.Kind.FACTION) {
            var bf = net.indcomplex.core.Shops.BUYERS.get(c.id());
            if (bf != null) f = Math.max(0, bf.of(id, day));
        }
        return f;
    }
    private static final java.util.regex.Pattern VANILLA_METAL = java.util.regex.Pattern.compile(
            "minecraft:((raw_)?(iron|copper|gold)(_ingot|_nugget|_block)?|raw_(iron|copper|gold)_block|(deepslate_)?(iron|copper|gold)_ore|nether_gold_ore|netherite_(ingot|scrap|block)|ancient_debris)");
    /** Buy-and-resell protection (shops ask more than any buyer pays, buyers never pay more than it costs): everything, except cheap vanilla metals. */
    static boolean protect(String id, double base) { return base >= PROTECT_FROM || !id.startsWith("minecraft:") || !VANILLA_METAL.matcher(id).matches(); }
    private static final Map<String, Double> TOP = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long topDay = Long.MIN_VALUE;
    public static double topBid(String id, long day) {
        if (topDay != day) { TOP.clear(); topDay = day; }
        Double t = TOP.get(id);
        if (t != null) return t;
        build();
        boolean van = id.startsWith("minecraft:");
        double base = van ? vanillaValue(id) : base(id), top = 0;
        String cat = cat(id);
        if (protect(id, base)) for (Companies.Company c : Companies.ALL.values()) {
            if (net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(c.id())) continue;
            double f = buyFactor(c, id, cat, van, day);
            if (f > 0) top = Math.max(top, base * f * dayMult(c, id, cat, day));
        }
        TOP.put(id, top);
        return top;
    }

    /** 040 parity2: the most ANY buyer pays today for one in good shape, the counters you have to walk to included. */
    public static double topAny(String id, long day) {
        build();
        boolean van = id.startsWith("minecraft:");
        double base = van ? vanillaValue(id) : base(id), top = 0;
        if (base <= 0) return 0;
        String cat = cat(id);
        for (Companies.Company c : Companies.ALL.values()) {
            double f = buyFactor(c, id, cat, van, day);
            if (f > 0) top = Math.max(top, base * f * dayMult(c, id, cat, day));
        }
        return top;
    }

    public static final double USED_SHARE = 0.30;
    /** A pickup, forklift or APC that has been placed before (it carries the hull stamp). */
    public static boolean usedMilitary(ItemStack s) {
        return !s.isEmpty() && (net.indcomplex.airdef.AirDef.isUsed(s)   // 042: radars, launchers and rounds that were set up before
                || Contracts.used(s) && path(idOf(s.getItem())).matches("pickup_truck|forklift|apc"));
    }

    /** Old list prices: what one taken from an army (hotwired or repainted) is still worth, so stealing pays no more than it did. */
    private static final Map<String, Long> ARMY_WAS = Map.of("pickup_truck", 836L, "forklift", 794L, "apc", 2296L);
    /** What a stack is worth out of its list value: a used army vehicle counts at USED_SHARE, one that was an army's at its old price at most. */
    public static double usedValue(ItemStack s, double value) {
        if (!usedMilitary(s)) return value;
        double used = value * USED_SHARE;
        return s.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag().getBoolean("Army") ? Math.min(used, ARMY_WAS.get(path(idOf(s.getItem())))) : used;
    }

    /** All bids for an item, best first. quality: part stack (for grade multiplier) or empty. restrictTo: in-person company or "" for all. */
    public static List<Bid> bids(String id, long day, ItemStack stack, String restrictTo) {
        build();
        if (!stack.isEmpty() && net.indcomplex.managerbuy.Supplies.isImport(stack)) return List.of();   // 043 defense_industry: imported/parts-desk goods are never bought back
        boolean van = id.startsWith("minecraft:");
        double base = van ? vanillaValue(id) : base(id);
        if (!van && !stack.isEmpty()) base = net.indcomplex.machine.ListPaid.base(stack, Math.round(base));
        base = usedValue(stack, base);   // a hotwired army vehicle packed up and sold
        if (base <= 0) return List.of();
        String cat = cat(id);
        double q = stack.isEmpty() ? 1.0 : van ? wear(stack) : Machines.qualityMultiplier(stack);
        long satBase = Math.max(1, Math.round(base));
        double floor = protect(id, base) ? CostFloor.of(id, day) : 0, cap = floor > 0 ? floor * 0.95 : Double.MAX_VALUE;
        double shopCap = stack.isEmpty() ? PriceRules.cap(id, day) : PriceRules.cap(stack, day);
        List<Bid> out = new ArrayList<>();
        for (Companies.Company c : Companies.ALL.values()) {
            if (!restrictTo.isEmpty() && !restrictTo.equals(c.id())) continue;
            double f = buyFactor(c, id, cat, van, day);
            if (f > 0 && c.id().equals("meridian_motors") && !stack.isEmpty() && net.indcomplex.machine.ListPaid.oldSpindleStack(stack)) f = 0.88;
            if (restrictTo.isEmpty() && net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(c.id())) continue;
            if (f <= 0) continue;
            double plain = Math.min(cap, base * f * dayMult(c, id, cat, day)) * q, sat = Saturation.mult(id, day, satBase);
            double raw = Math.min(Math.min(plain, shopCap) * sat, shopCap);
            long unit = Math.max(1, Math.round(raw));
            if (unit > shopCap) unit = Math.max(1, (long) Math.floor(shopCap + 1e-6));   // rounding never lifts it over the shop-price cap
            out.add(new Bid(c.id(), unit, van || base < PROTECT_FROM || plain > shopCap ? raw : Math.min(unit, shopCap)));
        }
        out.sort((a, b) -> Double.compare(b.exact(), a.exact()));
        return out;
    }
}
