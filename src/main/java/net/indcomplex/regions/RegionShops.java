/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Shops;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** Regional traders: companies, what each sells (cheap where the region produces it), what each pays extra for. */
public final class RegionShops {
    private RegionShops() {}

    private static final Map<String, Map<String, Double>> SELL = new HashMap<>(), BUY = new HashMap<>();

    private static void trader(String id, String name, String skin, String sells) {
        Companies.register(id, name, Companies.Kind.TRADER, skin, sells);
        Shops.IN_PERSON_ONLY.add(id);
        SELL.put(id, new HashMap<>()); BUY.put(id, new HashMap<>());
        Shops.SELLERS.put(id, (item, day) -> SELL.get(id).getOrDefault(item, 0.0));
        Shops.BUYERS.put(id, (item, day) -> BUY.get(id).getOrDefault(item, 0.0));
    }
    /** Sell list: "factor" then item paths (minecraft: by default; "indcomplex:..." keeps its namespace). */
    private static void sell(String id, double factor, String... items) { for (String i : items) SELL.get(id).put(full(i), factor); }
    private static void buy(String id, double factor, String... items) { for (String i : items) BUY.get(id).put(full(i), factor); }
    private static String full(String i) { return i.contains(":") ? i : "minecraft:" + i; }
    private static void price(String path, long p, String cat) { Shops.price(full(path), p, cat); }
    private static final String[] WOODS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry", "mangrove"};
    private static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static String[] suffix(String[] bases, String suf) { String[] o = new String[bases.length]; for (int i = 0; i < o.length; i++) o[i] = bases[i] + suf; return o; }
    private static String[] cat(String[]... arrs) {
        java.util.List<String> l = new java.util.ArrayList<>(); for (String[] a : arrs) l.addAll(java.util.List.of(a)); return l.toArray(new String[0]); }

    public static void init() {
        // ---- base prices for vanilla items the regional markets trade (economy keeps its own price when it already has one)
        for (String w : WOODS) { price(w + "_log", 3, Shops.BLOCK); price(w + "_planks", 1, Shops.BLOCK); price("stripped_" + w + "_log", 4, Shops.BLOCK); }
        price("bamboo_block", 4, Shops.BLOCK); price("bamboo", 1, Shops.MATERIAL);
        for (String d : DYES) { price(d + "_dye", 3, Shops.MATERIAL); price(d + "_wool", 5, Shops.BLOCK); price(d + "_stained_glass", 3, Shops.BLOCK); price(d + "_terracotta", 5, Shops.BLOCK); price(d + "_concrete", 4, Shops.BLOCK); }
        for (String s : new String[]{"sand", "red_sand", "gravel", "clay", "sandstone", "smooth_sandstone", "cut_sandstone", "red_sandstone", "smooth_red_sandstone", "terracotta",
                "glass", "stone", "cobblestone", "stone_bricks", "bricks", "deepslate", "granite", "diorite", "andesite", "dirt", "podzol", "snow_block", "packed_ice", "blue_ice"})
            price(s, switch (s) { case "sand", "red_sand", "gravel", "dirt", "cobblestone", "podzol" -> 1; case "glass", "stone", "andesite", "diorite", "granite", "deepslate" -> 2;
                case "bricks" -> 10; case "blue_ice" -> 14; case "clay" -> 8; default -> 4; }, Shops.BLOCK);
        price("glass_pane", 1, Shops.BLOCK); price("glass_bottle", 2, Shops.MATERIAL); price("lantern", 14, Shops.BLOCK); price("candle", 4, Shops.BLOCK);
        price("coal", 8, Shops.MATERIAL); price("charcoal", 6, Shops.MATERIAL); price("coal_block", 70, Shops.BLOCK);
        price("raw_iron", 12, Shops.MATERIAL); price("raw_copper", 7, Shops.MATERIAL); price("raw_gold", 28, Shops.MATERIAL);
        price("iron_ingot", 18, Shops.MATERIAL); price("copper_ingot", 10, Shops.MATERIAL); price("gold_ingot", 40, Shops.MATERIAL);
        price("iron_block", 160, Shops.BLOCK); price("copper_block", 90, Shops.BLOCK); price("gold_block", 360, Shops.BLOCK);
        price("redstone", 6, Shops.MATERIAL); price("lapis_lazuli", 8, Shops.MATERIAL); price("quartz", 12, Shops.MATERIAL); price("diamond", 400, Shops.MATERIAL); price("emerald", 120, Shops.MATERIAL);
        price("amethyst_shard", 10, Shops.MATERIAL); price("gunpowder", 12, Shops.MATERIAL); price("tnt", 90, Shops.MATERIAL); price("string", 3, Shops.MATERIAL);
        price("leather", 8, Shops.MATERIAL); price("feather", 2, Shops.MATERIAL); price("sugar", 3, Shops.MATERIAL); price("cocoa_beans", 5, Shops.MATERIAL); price("slime_ball", 14, Shops.MATERIAL);
        price("stick", 1, Shops.MATERIAL); price("paper", 2, Shops.MATERIAL); price("bone_meal", 2, Shops.MATERIAL); price("blaze_powder", 20, Shops.MATERIAL);
        price("wheat", 2, Shops.FOOD); price("wheat_seeds", 1, Shops.FOOD); price("carrot", 2, Shops.FOOD); price("potato", 2, Shops.FOOD); price("beetroot", 2, Shops.FOOD);
        price("apple", 3, Shops.FOOD); price("bread", 5, Shops.FOOD); price("melon_slice", 1, Shops.FOOD); price("melon", 8, Shops.FOOD); price("pumpkin", 6, Shops.FOOD);
        price("sweet_berries", 2, Shops.FOOD); price("baked_potato", 4, Shops.FOOD); price("cooked_beef", 8, Shops.FOOD); price("cooked_porkchop", 8, Shops.FOOD);
        price("cooked_chicken", 6, Shops.FOOD); price("cooked_mutton", 7, Shops.FOOD); price("beef", 4, Shops.FOOD); price("porkchop", 4, Shops.FOOD); price("chicken", 3, Shops.FOOD);
        price("cod", 3, Shops.FOOD); price("salmon", 4, Shops.FOOD); price("cooked_cod", 5, Shops.FOOD); price("cooked_salmon", 6, Shops.FOOD); price("tropical_fish", 6, Shops.FOOD);
        price("pufferfish", 9, Shops.FOOD); price("kelp", 1, Shops.FOOD); price("dried_kelp", 2, Shops.FOOD); price("honey_bottle", 12, Shops.FOOD); price("cake", 30, Shops.FOOD);
        price("hay_block", 18, Shops.BLOCK); price("egg", 1, Shops.FOOD); price("milk_bucket", 6, Shops.FOOD); price("golden_carrot", 40, Shops.FOOD);
        price("white_bed", 30, Shops.BLOCK); price("barrel", 6, Shops.BLOCK); price("chest", 8, Shops.BLOCK); price("campfire", 12, Shops.BLOCK); price("bucket", 20, Shops.GEAR);
        price("oak_boat", 20, Shops.GEAR); price("spruce_boat", 20, Shops.GEAR); price("jungle_boat", 20, Shops.GEAR); price("birch_boat", 20, Shops.GEAR); price("bamboo_raft", 22, Shops.GEAR);
        price("fishing_rod", 18, Shops.GEAR); price("lead", 8, Shops.GEAR); price("saddle", 120, Shops.GEAR); price("rail", 6, Shops.MATERIAL); price("minecart", 40, Shops.GEAR);
        price("powered_rail", 20, Shops.MATERIAL); price("oak_sapling", 2, Shops.MATERIAL); price("water_bucket", 22, Shops.MATERIAL); price("lava_bucket", 40, Shops.MATERIAL);
        price("leather_helmet", 14, Shops.GEAR); price("leather_chestplate", 22, Shops.GEAR); price("leather_leggings", 20, Shops.GEAR); price("leather_boots", 12, Shops.GEAR);
        price("iron_pickaxe", 70, Shops.GEAR); price("iron_axe", 70, Shops.GEAR); price("iron_shovel", 40, Shops.GEAR); price("iron_sword", 60, Shops.GEAR);
        price("shears", 30, Shops.GEAR); price("compass", 40, Shops.GEAR); price("spyglass", 60, Shops.GEAR); price("clock", 50, Shops.GEAR); price("anvil", 180, Shops.BLOCK);
        price("white_carpet", 2, Shops.BLOCK); price("snowball", 1, Shops.MATERIAL); price("white_banner", 15, Shops.BLOCK); price("bell", 50, Shops.BLOCK);
        price("prismarine", 6, Shops.BLOCK); price("prismarine_shard", 5, Shops.MATERIAL); price("sea_lantern", 30, Shops.BLOCK); price("sponge", 40, Shops.BLOCK);
        price("ink_sac", 4, Shops.MATERIAL); price("nautilus_shell", 90, Shops.MATERIAL); price("turtle_scute", 40, Shops.MATERIAL);
        price("moss_block", 6, Shops.BLOCK); price("vine", 2, Shops.MATERIAL); price("cocoa_beans", 5, Shops.FOOD); price("bamboo_planks", 2, Shops.BLOCK);
        price("sticky_piston", 60, Shops.MATERIAL); price("piston", 40, Shops.MATERIAL); price("hopper", 70, Shops.MATERIAL); price("iron_bars", 6, Shops.BLOCK); price("chain", 7, Shops.BLOCK);
        price("stone_slab", 1, Shops.BLOCK); price("polished_andesite", 3, Shops.BLOCK); price("smooth_stone", 3, Shops.BLOCK);
        price("netherite_scrap", 600, Shops.MATERIAL); price("ancient_debris", 900, Shops.MATERIAL); price("obsidian", 24, Shops.BLOCK); price("crying_obsidian", 80, Shops.BLOCK);
        price("raw_iron_block", 108, Shops.BLOCK); price("raw_copper_block", 63, Shops.BLOCK); price("raw_gold_block", 250, Shops.BLOCK);
        // black-market items, priced here only if the defense/economy modules left them without a price
        price("indcomplex:rpg_launcher", 2800, Shops.ARMS); price("indcomplex:rpg_rocket", 280, Shops.ARMS); price("indcomplex:frag_grenade", 120, Shops.ARMS);
        price("indcomplex:c4_charge", 450, Shops.ARMS); price("indcomplex:flashbang", 60, Shops.ARMS); price("indcomplex:smg", 1200, Shops.ARMS);
        price("indcomplex:machine_pistol", 900, Shops.ARMS); price("indcomplex:sniper_rifle", 2600, Shops.ARMS); price("indcomplex:machine_gun", 3400, Shops.ARMS);
        price("indcomplex:body_armor", 900, Shops.GEAR);

        // ================= SANDREACH BAZAAR
        trader("sandreach_spice", "Al-Rashid Spice & Glass", "trader_desert", "sand, glass, dyes, spices, food");
        sell("sandreach_spice", 0.6, "sand", "red_sand", "glass", "glass_pane", "glass_bottle", "sandstone", "smooth_sandstone", "cut_sandstone", "red_sandstone", "terracotta");
        sell("sandreach_spice", 0.7, cat(suffix(DYES, "_dye"), suffix(DYES, "_stained_glass"), suffix(DYES, "_terracotta")));
        sell("sandreach_spice", 0.8, "sugar", "cocoa_beans", "dried_kelp", "bread", "baked_potato", "melon_slice", "cooked_chicken", "sweet_berries", "honey_bottle", "cake", "lantern", "candle");
        buy("sandreach_spice", 1.35, "emerald", "lapis_lazuli", "amethyst_shard", "gold_ingot", "quartz", "string", "leather");
        trader("sandreach_metals", "Dune Metal Traders", "trader_dealer", "iron, copper, gold, steel, aluminum");
        sell("sandreach_metals", 0.75, "iron_ingot", "copper_ingot", "gold_ingot", "raw_iron", "raw_copper", "raw_gold", "iron_block", "copper_block", "gold_block", "raw_iron_block", "raw_copper_block", "raw_gold_block");
        sell("sandreach_metals", 0.85, "indcomplex:steel_ingot", "indcomplex:aluminum_ingot", "indcomplex:titanium_ingot", "indcomplex:nickel_ingot", "indcomplex:steel_plate", "indcomplex:aluminum_plate", "indcomplex:steel_nugget");
        buy("sandreach_metals", 1.3, "coal", "charcoal", "redstone", "coal_block", "diamond", "obsidian");
        trader("sandreach_arms", "Scorpion's Den (black market)", "trader_arms", "guns, ammo, RPGs, grenades, explosives");
        String[] arms = {"indcomplex:service_pistol", "indcomplex:carbine", "indcomplex:battle_rifle", "indcomplex:rail_rifle", "indcomplex:shotgun", "indcomplex:pistol_ammo", "indcomplex:rifle_ammo", "indcomplex:shotgun_shells",
                "indcomplex:rail_slug", "indcomplex:explosive_charge", "indcomplex:rpg_launcher", "indcomplex:rpg_rocket", "indcomplex:frag_grenade", "indcomplex:c4_charge", "indcomplex:smg", "indcomplex:machine_pistol", "indcomplex:flashbang",
                "indcomplex:sniper_rifle", "indcomplex:machine_gun", "indcomplex:body_armor", "tnt", "gunpowder",
                "indcomplex:bullpup_rifle", "indcomplex:combat_shotgun", "indcomplex:grenade_launcher", "indcomplex:grenade_40mm", "indcomplex:bmg_ammo", "indcomplex:ammo_belt", "indcomplex:anti_materiel_rifle", "indcomplex:manpads", "indcomplex:manpads_missile", "indcomplex:heavy_mg_50cal", "indcomplex:minigun"};
        sell("sandreach_arms", 1.1, arms);
        buy("sandreach_arms", 1.2, "gold_ingot", "diamond", "emerald", "gold_block", "netherite_scrap", "indcomplex:steel_plate", "indcomplex:titanium_plate");

        // ================= FROSTPINE TRADING POST
        trader("frostpine_timber", "Frostpine Timber Co.", "trader_lumber", "logs, planks, charcoal, sticks");
        sell("frostpine_timber", 0.6, cat(suffix(WOODS, "_log"), suffix(WOODS, "_planks"), suffix(WOODS, "_boat")));
        sell("frostpine_timber", 0.65, "stripped_spruce_log", "stripped_oak_log", "stick", "charcoal", "barrel", "chest", "campfire", "bamboo_block", "bamboo_planks", "oak_sapling");
        buy("frostpine_timber", 1.25, "iron_ingot", "copper_ingot", "wheat", "bread", "cooked_beef", "wheat");
        trader("frostpine_furs", "Northwind Furs & Gear", "trader_fur", "furs, leather, wool, warm gear");
        sell("frostpine_furs", 0.7, "leather", "string", "feather", "snowball", "snow_block", "packed_ice", "blue_ice", "white_wool", "gray_wool", "light_gray_wool", "white_carpet", "white_bed", "cooked_mutton", "cooked_beef");
        sell("frostpine_furs", 0.75, "leather_helmet", "leather_chestplate", "leather_leggings", "leather_boots", "lead", "saddle", "white_banner");
        buy("frostpine_furs", 1.3, "gold_ingot", "emerald", "diamond", "honey_bottle", "cake", "bread");
        trader("frostpine_mining", "Frostpine Mining Supply", "trader_miner", "coal, iron, copper, rails, mining tools");
        sell("frostpine_mining", 0.65, "coal", "coal_block", "raw_iron", "raw_copper", "iron_ingot", "copper_ingot", "raw_iron_block", "raw_copper_block", "stone", "cobblestone", "deepslate", "gravel");
        sell("frostpine_mining", 0.75, "rail", "powered_rail", "minecart", "iron_pickaxe", "iron_axe", "iron_shovel", "shears", "lantern", "chain", "tnt", "hopper");
        buy("frostpine_mining", 1.3, "redstone", "lapis_lazuli", "diamond", "gold_ingot", "bread", "cooked_beef");

        // ================= MANGROVE LANDING
        trader("mangrove_bauxite", "Delta Bauxite Traders", "trader_smuggler", "bauxite, aluminum, jungle goods");
        sell("mangrove_bauxite", 0.55, "indcomplex:raw_bauxite", "indcomplex:aluminum_ingot", "indcomplex:aluminum_nugget", "indcomplex:aluminum_plate", "indcomplex:aluminum_block", "indcomplex:raw_bauxite_block");
        sell("mangrove_bauxite", 0.7, "jungle_log", "jungle_planks", "bamboo", "bamboo_block", "bamboo_planks", "cocoa_beans", "vine", "mangrove_log", "mangrove_planks", "melon_slice", "melon", "tropical_fish");
        buy("mangrove_bauxite", 1.3, "iron_ingot", "copper_ingot", "indcomplex:steel_ingot", "gunpowder", "redstone");
        trader("mangrove_rare", "Rare Goods & Curiosities", "trader_rare", "emeralds, amethyst, slime, shells, rare goods");
        sell("mangrove_rare", 0.85, "emerald", "amethyst_shard", "slime_ball", "nautilus_shell", "turtle_scute", "prismarine_shard", "honey_bottle", "ink_sac", "blaze_powder", "diamond", "lapis_lazuli", "quartz", "sea_lantern", "sponge");
        buy("mangrove_rare", 1.4, "gold_ingot", "gold_block", "indcomplex:titanium_ingot", "netherite_scrap", "ancient_debris");
        trader("mangrove_arms", "Smugglers' Cove Arms (black market)", "trader_arms", "guns, ammo, grenades, explosives");
        sell("mangrove_arms", 1.0, arms);
        buy("mangrove_arms", 1.25, "emerald", "diamond", "indcomplex:aluminum_plate", "indcomplex:titanium_ingot", "gold_ingot");

        // ================= COPPERHEAD GULCH
        trader("copperhead_assay", "Copperhead Assay Office", "trader_miner", "gold, copper, titanium, nickel");
        sell("copperhead_assay", 0.6, "raw_gold", "gold_ingot", "gold_block", "raw_gold_block", "raw_copper", "copper_ingot", "copper_block", "raw_copper_block", "redstone", "lapis_lazuli");
        sell("copperhead_assay", 0.7, "indcomplex:raw_titanium", "indcomplex:titanium_ingot", "indcomplex:titanium_plate", "indcomplex:raw_nickel", "indcomplex:nickel_ingot", "indcomplex:titanium_block", "indcomplex:raw_titanium_block");
        sell("copperhead_assay", 0.75, "terracotta", "red_sand", "red_sandstone", "smooth_red_sandstone", "orange_terracotta", "red_terracotta", "yellow_terracotta", "brown_terracotta");
        buy("copperhead_assay", 1.3, "diamond", "coal", "iron_ingot", "emerald", "bread", "cooked_beef");
        trader("copperhead_powder", "Gulch Powder & Blasting", "trader_blaster", "TNT, gunpowder, charges, rails");
        sell("copperhead_powder", 0.75, "tnt", "gunpowder", "indcomplex:explosive_charge", "indcomplex:propellant_charge", "coal", "charcoal", "blaze_powder", "rail", "powered_rail", "minecart", "iron_pickaxe", "lantern", "chain");
        buy("copperhead_powder", 1.3, "sugar", "string", "iron_ingot", "indcomplex:steel_ingot");
        trader("copperhead_arms", "Back Alley Iron (black market)", "trader_arms", "guns, ammo, RPGs, grenades");
        sell("copperhead_arms", 1.0, arms);
        buy("copperhead_arms", 1.3, "gold_ingot", "gold_block", "raw_gold", "diamond", "copper_ingot", "indcomplex:titanium_plate");

        // ================= CROSSROADS MARKET
        trader("crossroads_farm", "Crossroads Farm Market", "trader_farmer", "crops, food, wool, wood");
        sell("crossroads_farm", 0.6, "wheat", "wheat_seeds", "carrot", "potato", "beetroot", "apple", "bread", "melon", "melon_slice", "pumpkin", "sweet_berries", "baked_potato", "egg", "milk_bucket", "hay_block", "beef", "porkchop", "chicken");
        sell("crossroads_farm", 0.65, "cooked_beef", "cooked_porkchop", "cooked_chicken", "cooked_mutton", "cake", "honey_bottle", "golden_carrot", "bone_meal");
        sell("crossroads_farm", 0.7, cat(suffix(DYES, "_wool")));
        sell("crossroads_farm", 0.7, "oak_log", "birch_log", "oak_planks", "birch_planks", "dirt", "podzol", "leather", "string", "feather");
        buy("crossroads_farm", 1.3, "iron_ingot", "gold_ingot", "indcomplex:steel_plate", "coal", "redstone");
        trader("crossroads_parts", "Highway 9 Truck Parts", "trader_trucker", "vehicle parts, fuel, tires, tools");
        sell("crossroads_parts", 0.85, "indcomplex:hull_plate", "indcomplex:body_panel", "indcomplex:frame_rail", "indcomplex:marine_engine", "indcomplex:circuit_board", "indcomplex:battery_pack", "indcomplex:wiring_harness",
                "indcomplex:spring_kit", "indcomplex:gear", "indcomplex:shaft", "indcomplex:bushing", "indcomplex:bracket", "coal", "charcoal", "bucket", "iron_ingot", "rail", "minecart", "compass", "clock", "anvil", "chain");
        buy("crossroads_parts", 1.2, "indcomplex:steel_ingot", "indcomplex:aluminum_ingot", "copper_ingot");

        // ================= GULL HARBOR
        trader("gull_fish", "Gull Harbor Fish Market", "trader_fisher", "fish, kelp, salt, prismarine");
        sell("gull_fish", 0.55, "cod", "salmon", "cooked_cod", "cooked_salmon", "tropical_fish", "pufferfish", "kelp", "dried_kelp", "ink_sac", "sand", "gravel", "prismarine", "prismarine_shard", "sea_lantern", "sponge", "nautilus_shell", "blue_ice", "water_bucket");
        buy("gull_fish", 1.3, "bread", "carrot", "potato", "iron_ingot", "gold_ingot");
        trader("gull_chandlery", "Gull Harbor Chandlery", "trader_dock", "boat parts, ropes, marine engines");
        sell("gull_chandlery", 0.75, cat(suffix(WOODS, "_boat")));
        sell("gull_chandlery", 0.75, "bamboo_raft", "fishing_rod", "lead", "string", "chain", "bell", "lantern", "barrel", "chest", "compass", "spyglass", "oak_log", "spruce_log", "spruce_planks", "oak_planks", "bucket", "water_bucket");
        sell("gull_chandlery", 0.8, "indcomplex:marine_engine", "indcomplex:propeller", "indcomplex:hull_plate");
        buy("gull_chandlery", 1.25, "indcomplex:steel_plate", "indcomplex:aluminum_plate", "iron_ingot", "copper_ingot");

        // ================= INDUSTRY SHOPS (small)
        trader("lumber_store", "Pinewood Mill Store", "trader_lumber", "cut lumber");
        sell("lumber_store", 0.55, cat(suffix(WOODS, "_planks"), suffix(WOODS, "_log"), suffix(WOODS, "_boat")));
        sell("lumber_store", 0.6, "stick", "charcoal", "barrel", "chest", "stripped_oak_log", "stripped_spruce_log", "bamboo_planks");
        buy("lumber_store", 1.2, "iron_ingot", "coal", "bread", "cooked_beef");
        trader("quarry_store", "Granite Ridge Quarry Store", "trader_miner", "stone, bricks, cement, concrete");
        sell("quarry_store", 0.5, "stone", "cobblestone", "andesite", "diorite", "granite", "deepslate", "gravel", "sand", "stone_bricks", "polished_andesite", "smooth_stone", "stone_slab", "bricks", "clay");
        sell("quarry_store", 0.6, cat(suffix(DYES, "_concrete")));
        buy("quarry_store", 1.25, "coal", "iron_ingot", "tnt", "gunpowder", "bread");
        trader("oil_store", "Black Mesa Wildcat Oil", "trader_oilman", "fuel, crude, drums");
        sell("oil_store", 0.7, "coal", "coal_block", "charcoal", "blaze_powder", "lava_bucket", "bucket", "barrel", "chain", "iron_bars", "iron_ingot", "campfire", "lantern", "indcomplex:propellant_charge");
        buy("oil_store", 1.2, "iron_ingot", "indcomplex:steel_plate", "bread", "cooked_beef");
    }

    /** True if item id exists at runtime (skips arms that other modules did not add). */
    public static boolean exists(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl != null && BuiltInRegistries.ITEM.containsKey(rl);
    }
}
