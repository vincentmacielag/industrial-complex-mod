/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.ChatFormatting;

import java.util.Map;

public final class NewNations {
    private NewNations() {}
    public static final String[] IDS = {"tarnfell", "kaldera", "sunreach"};
    /** Flag items of the three nations (models, textures and lang are in the assets). Called from Modules. */
    public static void init(net.neoforged.bus.api.IEventBus modBus) { for (String id : IDS) net.indcomplex.core.Reg.item("flag_" + id, net.indcomplex.core.Reg.Tab.ECONOMY); }
    public static boolean isNew(String id) { return id != null && (id.equals("tarnfell") || id.equals("kaldera") || id.equals("sunreach")); }

    static Nation nation(String id) {
        return switch (id) {
            case "tarnfell" -> new Nation("tarnfell", "Tarnfell Cantons", "Tarnfeller", "Landammann Hollin", ChatFormatting.WHITE, new String[]{}, 0,
                    new String[]{"Hollin", "Gletsch", "Brenner", "Aebi", "Zurbrugg", "Kappeler", "Imhof", "Sterchi", "Walder", "Furrer", "Tschan", "Rubin"},
                    "An armed, neutral league of mountain cantons. Private banks, precision work and the best prices for tight-tolerance parts, instruments and titanium.");
            case "kaldera" -> new Nation("kaldera", "Kaldera Combine", "Kalderan", "Director Basalt-Voss", ChatFormatting.LIGHT_PURPLE, new String[]{"sunreach", "ironhaven"}, -10,
                    new String[]{"Voss", "Karrow", "Dunmore", "Ashgrove", "Pellam", "Rourke", "Tamsin", "Hollis", "Brakke", "Orlin", "Quenby", "Strake"},
                    "A volcanic island run by its companies. Foundries, robots and armor for export, short of nickel and chromium, quick to threaten.");
            default -> new Nation("sunreach", "Sunreach Federation", "Sunreacher", "Chancellor Amara Tessel", ChatFormatting.YELLOW, new String[]{"kaldera"}, 5,
                    new String[]{"Tessel", "Amadi", "Wanjiru", "Okonkwo", "Moyo", "Ndlovu", "Sefu", "Banda", "Kiprop", "Zola", "Adebayo", "Mutua"},
                    "A federation of savanna traders with a spaceport. Peaceful, pays best for rocket, satellite and aircraft parts and for food.");
        };
    }

    static Policy policy(String id, Policy none) {
        if (id == null) return none;
        return switch (id) {
            case "tarnfell" -> new Policy("Armed neutral", "Private banking", "Joins no war, sells to everyone, and keeps every valley fortified.",
                    "Discreet banks, licensed guns, quiet and watchful streets.", 15, 75, Policy.GunLaw.LICENSED, 0.10, 70);
            case "kaldera" -> new Policy("Company power", "Company rule", "Threatens its rivals first and negotiates later; the Combine's board decides who is an enemy.",
                    "Company police, licensed guns, long shifts and short tempers.", 70, 80, Policy.GunLaw.LICENSED, 0.07, 50);
            case "sunreach" -> new Policy("Peaceful trader", "Open federation", "Wants open sea lanes and open skies, trades with everybody and avoids fights.",
                    "Light police, licensed guns, markets that never close.", 10, 45, Policy.GunLaw.LICENSED, 0.12, 20);
            default -> none;
        };
    }

    // ------------------------------------------------------------------ colours (ARGB, readable on a dark map)
    public static int argb(String id) {
        return switch (id == null ? "" : id) {
            case "tarnfell" -> 0xFFE8EEF4; case "kaldera" -> 0xFFE070D8; case "sunreach" -> 0xFFF2CF3C; default -> 0xFFFFFFFF;
        };
    }

    // ------------------------------------------------------------------ market (what the nation sells to / buys from players)
    /** price factor the nation charges (0 = does not sell this item); null = not a new nation. */
    static Double sell(String nation, String id) {
        return switch (nation) {
            case "tarnfell" -> has(id, "deepslate", "stone_brick", "spruce", "wool", "milk", "bread", "cobblestone", "titanium_ingot", "bearing", "spring") ? 0.9 : 0.0;
            case "kaldera" -> has(id, "steel", "armor", "chestplate", "helmet", "plate", "blackstone", "basalt", "robot", "coal", "magma") ? 0.82 : 0.0;
            case "sunreach" -> has(id, "sandstone", "acacia", "gold", "honey", "melon", "bread", "wheat", "copper", "cooked", "carrot", "apple") ? 0.78 : 0.0;
            default -> null;
        };
    }
    static Double buy(String nation, String id) {
        return switch (nation) {
            case "tarnfell" -> has(id, "titanium", "bearing", "spindle", "gauge", "sensor", "nozzle", "spring", "lens", "instrument", "inconel", "part") ? 1.4 : has(id, "gold", "diamond") ? 1.2 : 0.0;
            case "kaldera" -> has(id, "nickel", "chrom", "inconel", "coal", "iron_ingot", "raw_iron", "copper") ? 1.35 : has(id, "ammo", "rifle") ? 1.2 : 0.0;
            case "sunreach" -> has(id, "rocket", "satellite", "jet", "aircraft", "wing", "engine", "bread", "wheat", "cooked", "carrot", "apple", "melon", "potato", "baked") ? 1.38 : 0.0;
            default -> null;
        };
    }
    /** Shop price factors (sm = what the nation's shops charge, bm = what they pay). */
    static double[] shopMul(String nation) {
        return switch (nation) { case "tarnfell" -> new double[]{1.05, 1.1}; case "kaldera" -> new double[]{0.9, 1.1}; case "sunreach" -> new double[]{0.92, 1.12}; default -> null; };
    }
    private static boolean has(String id, String... k) { String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id; for (String s : k) if (p.contains(s)) return true; return false; }

    static String[] supply(String nation) {
        return switch (nation) {
            case "tarnfell" -> new String[]{"indcomplex:titanium_ingot", "minecraft:deepslate", "minecraft:gold_ingot"};
            case "kaldera" -> new String[]{"indcomplex:steel_ingot", "indcomplex:steel_plate", "minecraft:blackstone"};
            case "sunreach" -> new String[]{"minecraft:copper_ingot", "minecraft:sandstone", "minecraft:honey_bottle"};
            default -> null;
        };
    }
    public static double bearing(String id) { return switch (id) { case "tarnfell" -> -20.0; case "kaldera" -> 105.0; default -> 165.0; }; }
    public static String[] biomes(String id) {
        return switch (id) { case "tarnfell" -> new String[]{"snowy", "peak", "slope", "grove", "taiga", "frozen"}; case "kaldera" -> new String[]{"cherry", "forest", "bamboo", "stony_peaks"};
            default -> new String[]{"plains", "sunflower", "forest", "birch", "beach"}; };
    }
    public static String byBiome(String bio) {
        if (bio.contains("sunflower") || bio.contains("birch")) return "sunreach";
        if (bio.contains("cherry") || bio.contains("bamboo")) return "kaldera";
        if (bio.contains("peak") || bio.contains("slopes") || bio.contains("windswept")) return "tarnfell";
        return null;
    }

    // ------------------------------------------------------------------ dialogue
    static final Map<String, String[]> LINES = Map.of(
            "tarnfell", new String[]{"In Tarnfell a promise is kept to the thousandth. Ask the bankers.", "We stay neutral, and we keep the cannons oiled. Both are traditions."},
            "kaldera", new String[]{"The Combine pays on time and works you the same way.", "Mind the geysers by the harbour. And the foremen, they bite harder."},
            "sunreach", new String[]{"Sunreach rockets go up at noon, if the market closes early.", "Every stall in the Federation is open to anyone with honest coin."});
    public static String[] lines(String id) { return LINES.get(id); }
}
