/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Every fictional company in the world. Shared by the economy (catalogs, contracts) and NPCs/structures (who stands where). */
public final class Companies {
    private Companies() {}
    /** TRADER = in-person regional/black-market trader (not in the online market). FACTION = a nation's quartermaster/government. */
    public enum Kind { SUPPLIER, ISSUER, RIVAL, SERVICE, TRADER, FACTION }
    /** @param skin NPC skin (textures/entity/npc/SKIN.png) @param sells short note of what they trade */
    public record Company(String id, String name, Kind kind, String skin, String sells) {}
    public static final Map<String, Company> ALL = new LinkedHashMap<>();
    private static void add(String id, String name, Kind k, String skin, String sells) { ALL.put(id, new Company(id, name, k, skin, sells)); }
    /** Modules (regions, factions, casino...) add their own companies here during mod construction. */
    public static void register(String id, String name, Kind k, String skin, String sells) { add(id, name, k, skin, sells); }
    static {
        // metal and material suppliers (compete on quotes)
        add("skyline_metals", "Skyline Metals Distribution", Kind.SUPPLIER, "salesperson", "all metals, plates, small lots");
        add("keystone_steel", "Keystone Steel Works", Kind.SUPPLIER, "steelworker", "steel ingots, plates, blocks");
        add("great_lakes_steel", "Great Lakes Steel", Kind.SUPPLIER, "steelworker", "steel ingots, plates, blocks (bulk)");
        add("bauxite_bay", "Bauxite Bay Aluminum", Kind.SUPPLIER, "smelter_worker", "aluminum, bauxite");
        add("northfield_titanium", "Northfield Titanium", Kind.SUPPLIER, "titanium_tech", "titanium");
        add("apex_superalloys", "Apex Superalloys", Kind.SUPPLIER, "foundry_worker", "nickel, inconel");
        add("sparrow_tooling", "Sparrow Tooling Co.", Kind.SUPPLIER, "tooling_rep", "inserts, machine upgrades");
        add("volt_wire", "Volt & Wire Electronics", Kind.SUPPLIER, "electronics_rep", "circuit boards, wiring, batteries, solar cells");
        add("redline_chemical", "Redline Chemical", Kind.SUPPLIER, "chemist", "propellant, explosive charges");
        add("hartmann_machine_tools", "Hartmann Machine Tools", Kind.SUPPLIER, "machine_dealer", "machines (new)");
        add("rustys_salvage", "Rusty's Salvage", Kind.SUPPLIER, "salvage_dealer", "used machines, scrap metal, buys anything cheap");
        add("bedrock_builders", "Bedrock Builders Supply", Kind.SUPPLIER, "salesperson", "building blocks, stone, wood, glass, concrete, raw materials");
        add("aerolite_composites", "Aerolite Composites", Kind.SUPPLIER, "salesperson", "carbon fiber spools, epoxy resin, composite materials (late game, pricey)");
        add("bayside_shipyard", "Bayside Shipyard", Kind.SUPPLIER, "shipwright", "boats, marine engines, hull plates");
        // contract issuers (buy your parts and products)
        add("fdpa", "Federal Defense Procurement Agency", Kind.ISSUER, "gov_officer", "missiles, guns, ammo, defense parts");
        add("atlas_aerospace", "Atlas Aerospace", Kind.ISSUER, "exec", "rocket engine parts, avionics, satellites");
        add("northgate_arms", "Northgate Arms", Kind.ISSUER, "exec", "gun parts, guns, ammo");
        add("helix_propulsion", "Helix Propulsion", Kind.ISSUER, "exec", "nozzles, chambers, turbopumps");
        add("meridian_motors", "Meridian Motors", Kind.ISSUER, "exec", "shafts, gears, brackets, bushings");
        add("orbital_launch_services", "Orbital Launch Services", Kind.ISSUER, "launch_director", "orbital rockets, satellite launches");
        add("port_authority", "Saltwater Port Authority", Kind.ISSUER, "shipwright", "bulk freight delivered by ship");
        // rival machine shops (bid against you)
        add("hartwell_machining", "Hartwell Machining", Kind.RIVAL, "machinist", "");
        add("precision_dynamics", "Precision Dynamics LLC", Kind.RIVAL, "machinist", "");
        add("blackrock_fab", "Blackrock Fabrication", Kind.RIVAL, "machinist", "");
        add("kessler_sons", "Kessler & Sons", Kind.RIVAL, "machinist", "");
        add("ironside_aero", "Ironside Aero", Kind.RIVAL, "machinist", "");
        // services
        add("industrial_bank", "First Industrial Bank", Kind.SERVICE, "banker", "accounts, banknotes, loans");
        add("machinist_union", "Machinists Hall", Kind.SERVICE, "machinist", "hire workers: machinists, loaders, haulers, salespeople");
        add("cornerstone_realty", "Cornerstone Commercial Realty", Kind.SERVICE, "exec", "properties: garage, shop, workshop, factory, industrial park");
        add("ironclad_security", "Ironclad Security", Kind.SERVICE, "soldier", "guards for the bank, ports, cash trucks; hire guards");
        add("skyfield_robotics", "Skyfield Robotics", Kind.SUPPLIER, "electronics_rep", "robot arms, conveyors, AGVs, cargo drones, automation");
        add("bluewater_shipping", "Bluewater Shipping Lines", Kind.ISSUER, "shipwright", "bulk export contracts picked up by cargo ship at ports");
        add("ironvale_defense", "Ironvale Defense Systems", Kind.ISSUER, "exec", "armored vehicles, jets, test range certifications");
    }
    public static Company get(String id) { return ALL.get(id); }
}
