/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class BuildMenu {
    private BuildMenu() {}

    /** Not a building: this choice opens the Launch Site app. */
    public static final String LAUNCH_APP = "app:launch_site";

    /** name = "" when the kind has one building. equipped = the machines are part of the building's price.
     *  included / buy / needs = plain words; buy = what is not sold as its package. */
    public record Choice(String piece, String name, boolean equipped, String included, String buy, String needs) {}
    /** tell = how it differs from the buildings one could mix it up with. words = more words the search finds. */
    public record Kind(String id, String name, String group, String use, String tell, String words, List<Choice> choices) {}

    public static final List<String> GROUPS = List.of("Offices and parking", "Workshops and factories", "Storage and yards", "Chips and computers",
            "Aircraft and engines", "Space", "Military", "Medical");

    private static Choice c(String piece, String name, String included, String buy, String needs) { return new Choice(piece, name, false, included, buy, needs); }
    private static Choice ready(String piece, String name, String included, String buy, String needs) { return new Choice(piece, name, true, included, buy, needs); }
    private static Kind k(String id, String name, int group, String use, String tell, String words, Choice... choices) {
        return new Kind(id, name, GROUPS.get(group), use, tell, words, List.of(choices));
    }

    public static final String POWER = "Power for the machines: the grid or your own generators.";
    private static final String SHELL = "The finished building.",
            MACHINES = "Order machines from the tablet Machines tab once built.", FUEL = "A rocket and its propellant.", SHELVES = "The finished hall with shelves, tables and an office.";

    private static final List<Kind> KINDS = List.of(
            // ---------------------------------------------------------------- offices
            k("hq", "Headquarters", 0, "Offices for your company.", "", "office hq",
                    c("hq_small", "Small", SHELL, "", ""), c("hq_medium", "Medium", SHELL, "", ""), c("hq_large", "Large", SHELL, "", "")),
            k("gatehouse", "Gatehouse", 0, "Guard house for the way into your site.", "The Gate Post under Military is the gate itself, this is the small house beside it.", "guard entrance",
                    c("gatehouse", "", SHELL, "", "")),
            k("parking", "Car Park", 0, "Marked parking for a site.", "", "cars", c("parking", "", "The paved, marked ground.", "", "")),
            // ---------------------------------------------------------------- workshops
            k("works", "Workshop or Factory", 1, "Room for your own machines, from a garage to a whole plant.",
                    "Bigger buildings hold more and bigger machines. Chips, aircraft, rockets and medicine have their own buildings in the other groups.", "industrial machine shop plant",
                    c("garage", "Garage", SHELL, MACHINES, POWER), c("shop", "Small Shop", SHELL, MACHINES, POWER), c("workshop", "Workshop", SHELL, MACHINES, POWER),
                    c("factory", "Factory", SHELL, "", POWER), c("complex", "Industrial Complex", "The finished building. Counts as an Industrial Complex lot for machines that ask for one.", "", POWER)),
            k("powerplant", "Power Station Hall", 1, "Big halls in the style of a power station, for your own generators.", "The Power Yard under Storage and yards is a small open yard for two turbines.", "coal nuclear energy plant turbine generator electricity",
                    c("plant_coal_hall", "Coal turbine hall", SHELL, "", ""), c("plant_coal_boiler", "Coal boiler house", SHELL, "", ""),
                    c("plant_nuclear_hall", "Nuclear turbine hall", "The finished building. Reactors can be ordered from the Machines tab.", "", "")),
            // ---------------------------------------------------------------- storage
            k("warehouse", "Warehouse", 2, "Storage and sorting for a site.", "", "store sorting big hall",
                    c("warehouse", "Small", SHELL, "", ""), c("estate_warehouse_a", "Big", "The finished hall with racks, loading bays and an office.", "", "")),
            k("truckyard", "Shipping Company Yard", 2, "Yard with garages for a shipping company.", "The Vehicle Hall under Military has the same size, for trucks and tanks of your own.", "truck freight cargo lorry",
                    c("estate_yard", "", "The garages, the paved yard and an office.", "The trucks.", "")),
            k("dock", "Dock Building", 2, "Buildings for a harbor.", "They are buildings only. The crane is a landmark, it does not load ships.", "harbor port ship crane pier shipyard",
                    c("dock_office", "Office", SHELL, "", ""), c("dock_hall_small", "Small hall", SHELL, "", ""), c("dock_hall_medium", "Medium hall", SHELL, "", ""),
                    c("dock_hall_large", "Large hall", SHELL, "", ""), c("dock_crane", "Crane", "The crane.", "", "")),
            k("poweryard", "Power Yard", 2, "Open yard for your generators.", "A Launch Site has its own power yard with room for three: see Launch Site under Space.", "generator turbine electricity energy",
                    c("power_yard", "", "The paved, fenced yard.", "", "Fuel for the generators.")),
            // ---------------------------------------------------------------- chips
            k("chipfab", "Chip Fab", 3, "Makes chips: room for the whole line from crystal to finished chip.", "The Computer Factory builds computers from finished chips.", "chip factory wafer semiconductor",
                    c("chip_fab_shell", "", SHELL, "", POWER)),
            k("computers", "Computer Factory", 3, "Builds electronics and computers.", "It does not make the chips: that is the Chip Fab.", "electronics assembly",
                    c("computer_factory", "", "The finished building with tables and shelves.", "", POWER)),
            k("datahall", "Data Hall", 3, "Hall for server racks: a data center.", "", "data center server rack",
                    c("data_hall", "", SHELL, "", "Power for the racks: the grid or your own generators.")),
            // ---------------------------------------------------------------- aircraft
            k("aircraft", "Aircraft Building", 4, "Halls to build aircraft in.", "Engines alone are made in the Jet Engine Plant.", "plane airplane jet hangar aerospace assembly",
                    c("hangar", "Hangar", "The finished hall.", "", POWER), c("estate_aircraft_a", "Aircraft Plant", SHELVES, "", POWER),
                    c("aerospace_works", "Aerospace Plant", "The finished plant, with room for aircraft and engines.", "", POWER)),
            k("jetplant", "Jet Engine Plant", 4, "Hall to build jet engines in.", "Engines are tested on the Engine Test Site.", "engine turbine",
                    c("estate_jet_a", "", SHELVES, "", POWER)),
            k("enginetest", "Engine Test Site", 4, "Ground to test jet engines and rocket engines.", "For rocket engines only, the Rocket Engine Test Pad under Space is much cheaper.", "jet static fire",
                    c("test_site", "", "The finished site.", "", POWER)),
            // ---------------------------------------------------------------- space
            k("launchsite", "Launch Site", 5, "A whole space port. Order it complete, or add single parts to one you have.", "Single pads, test pads and control rooms have their own rows here.", "space port spaceport rocket complete",
                    c(LAUNCH_APP, "Whole site", "Control building, test area, Heron Pad, Anvil ground and power yard.", "", "The Launch Site app shows the price."),
                    c("launch_power", "Power Yard", "The paved yard.", "", "Fuel for the generators."),
                    c("launch_ground", "Ground for an Anvil", "Flat, empty ground. The Launch Site app can build the Anvil Pad on it later.", "The Anvil Pad.", "")),
            k("heron", "Heron Pad", 5, "Pad to launch and land the Heron rocket.", "Both sizes launch the same rockets. Compact is a small working pad, full size is the big one of the Launch Site.", "launch mount landing rocket spaceport",
                    ready("space_orbit_site", "Compact", "Launch Mount, Landing Pad, Propellant Tank, Flight Console and Tracking Dish.", "", FUEL),
                    c("launch_heron", "Full size", "The big pad with its towers and lights.", "", FUEL)),
            k("anvil", "Anvil Pad", 5, "For the big Anvil rocket, which is caught by a tower.", "Full size is a complete new pad. The tower alone turns a mount you already have into one for the Anvil.", "catch tower add-on arms launch rocket spaceport",
                    c("launch_anvil", "Full size", "The big pad with its lights and frame.", "", FUEL),
                    ready("space_catch_tower", "Tower only", "8 Tower Sections, 2 Catch Arms, 3 Propellant Tanks, Flight Console and Tracking Dish.", "", "A Compact Heron Pad, or another Launch Mount of yours, 7 to 16 blocks away. A rocket and its propellant.")),
            k("hop", "Hop Test Site", 5, "Small pad for test hops.", "To reach orbit you need a Heron Pad: it adds the tank, console and dish.", "cricket launch rocket",
                    ready("space_hop_site", "", "Launch Mount and Landing Pad.", "", FUEL)),
            k("rockettest", "Rocket Engine Test Pad", 5, "Ground to test rocket engines on.", "The Engine Test Site under Aircraft and engines is for jet engines too.", "static fire stand rocket test area",
                    ready("space_test_site", "Compact", "2 Flame Deflectors, a Propellant Tank, a water basin and a bunker.", "A Static Fire Test Stand for the marked spot.", "Rocket engines to test."),
                    c("launch_test", "Full size", "The big test ground with its frame and lights.", "A Static Fire Test Stand.", "Rocket engines to test.")),
            k("control", "Mission Control", 5, "Where launches are run from.", "The big one has offices, an assembly hall, and ordered spots for consoles and satellites.", "control room launch desk",
                    ready("space_mission_control", "Control room", "Working launch desk and wall screens.", "", "A launch pad."),
                    c("launch_control", "Launch Site control", "Offices and a tall assembly hall. Order Flight Console and satellite bay from Machines.", "", "")),
            k("rocketfactory", "Rocket Factory", 5, "Tall hall to build rocket engines in.", "", "engine",
                    c("estate_rocket_factory", "", SHELVES, "", POWER)),
            // ---------------------------------------------------------------- military
            k("tower", "Watchtower", 6, "Look-out with spots for guards and guns.", "", "fort guard weapon gun",
                    c("watchtower", "", "The finished tower.", "", "")),
            k("bunker", "Bunker", 6, "Cover with spots for guards and guns.", "", "fort weapon gun", c("bunker", "", "The finished bunker.", "", "")),
            k("pit", "Gun Pit", 6, "Ring of cover around one gun.", "", "emplacement sandbag concrete fort turret weapon",
                    c("pit_sandbag", "Sandbag", "The ring.", "", ""), c("pit_concrete", "Concrete", "The ring.", "", "")),
            k("gate", "Gate Post", 6, "Gate for the way into a base.", "The Gatehouse under Offices and parking is a small house, not a gate.", "fort entrance",
                    c("gate", "", "The finished gate.", "", "")),
            k("ammo", "Ammo Dump", 6, "Stores rounds for your guns. Attackers go for it.", "", "ammunition magazine fort weapon gun",
                    c("ammo_dump", "", "The working store.", "The ammunition.", "")),
            k("barracks", "Barracks", 6, "More guards on this site, and replacements come sooner.", "", "guards soldiers fort",
                    c("barracks", "", "The working barracks.", "The guards.", "")),
            k("post", "Security Office", 6, "Guards and weapons for one site. Not needed if you have a Command Center.", "Attackers go for it first. It has no radar room.", "command post fort headquarters guard",
                    c("command_post", "", "The working office.", "The guards.", "")),
            k("center", "Command Center Hall", 6, "Runs radars and air defense, and does everything a Security Office does.", "It opens numbered spots for radars and missile launchers.", "radar missile sam operations",
                    c("command_center_hall", "", SHELL, "Radars and launchers.", "Power for the control stations.")),
            k("vehicles", "Vehicle Hall", 6, "Hall with big doors and a yard for trucks and tanks.", "The Shipping Company Yard under Storage and yards has the same size, for a freight company.", "tank garage motor pool",
                    c("vehicle_hall", "", "The garages, the paved yard and an office.", "The vehicles.", "")),
            k("armorplant", "Armor Plant", 6, "Heavy defense plant for main battle tanks, IFVs, and SHORAD armor.", "Builds armored vehicles and heavy defense lines.", "tank ifv apc mrap armor factory defense",
                    c("estate_armor_plant", "", SHELVES, "", POWER)),
            k("weaponsplant", "Weapons & Munitions Plant", 6, "Specialized defense plant for cannons, missiles, radars, and munitions.", "Makes defense weapons, turrets, and missiles.", "munitions missiles guns artillery defense factory",
                    c("estate_weapons_plant", "", SHELVES, "", POWER)),
            k("radarstation", "Early Warning Radar Station", 6, "Long-range strategic phased-array radar building linking to air defense networks.", "Tracks high-altitude aircraft and ballistic threats across huge sectors.", "radar phased array air defense early warning",
                    c("radar_pyramid", "360-deg Pyramid", SHELL, "", POWER), c("radar_oneface", "Single-Face Array", SHELL, "", POWER)),
            // ---------------------------------------------------------------- medical
            k("hospital", "Hospital", 7, "Hospital building for your own land.", "", "doctor clinic", c("hospital", "", SHELL, "", "")),
            k("pharma", "Medicine Factory", 7, "Makes medicine.", "All medicine factories support ordered machine packages from the Machines tab once built.", "pharma drugs plant",
                    c("med_works", "Medicine Works", "The finished building with marked machine bays.", "", POWER), c("pharma_calloway_works", "Calloway Works", SHELL, "", POWER),
                    c("pharma_kestrel_works", "Kestrel Works", SHELL, "", POWER), c("pharma_meridian_works", "Meridian Works", SHELL, "", POWER),
                    c("pharma_halvorsen_works", "Halvorsen Works", SHELL, "", POWER)),
            k("lab", "Medicine Lab", 7, "Small lab building. They differ in look and size only.", "For a whole production line take the Medicine Factory.", "pharma drugs laboratory medicine",
                    c("pharma_lab_garage", "Garage", SHELL, "", POWER), c("pharma_lab_desert", "Desert", SHELL, "", POWER), c("pharma_lab_townhouse", "Townhouse", SHELL, "", POWER),
                    c("pharma_lab_harbor", "Harbor", SHELL, "", POWER), c("pharma_lab_jungle", "Jungle", SHELL, "", POWER), c("pharma_lab_distillery", "Distillery", SHELL, "", POWER)));

    static String[] tierLines(String id) {
        return switch (id) {
            case "watchtower" -> new String[]{"Timber tower 8 high with a roof and sandbags at its foot. Room for one gun, one guard and a sentry gun on the roof.", "Steel tower with an armored platform, 10 high, and a mast. Room for one gun, one guard and a sentry gun on the roof.", "Closed concrete tower with a steel door, ladder inside and a gun room with slots on all sides. Room for one gun, one guard and a sentry gun on the roof."};
            case "bunker" -> new String[]{"Sandbagged position with six firing slots in front and slots on both sides. Room for one gun, one guard and a sentry gun on the roof.", "Brick bunker with hooded slots, a steel door, a bunk and a radio. Room for one gun, one guard and a sentry gun on the roof.", "Concrete bunker between earth banks: fighting room, rest room with bunk, radio and ammunition, blast entrance and armored look-out. Room for one gun, one guard and a sentry gun on the roof."};
            case "pit_sandbag" -> new String[]{"Sandbag ring on bare earth for one gun.", "Sandbag ring for one gun, with a crate and a solid floor.", "Sandbag ring for one gun, with a crate, lamps and a paved floor."};
            case "pit_concrete" -> new String[]{"Stone ring for one gun.", "Concrete ring for one gun, with a crate.", "Smooth concrete ring for one gun, with a crate and lamps."};
            case "gate" -> new String[]{"Fence gate that opens for you and your guards, with two posts for sentry guns.", "Gate in concrete barriers that opens for you and your guards, with two posts for sentry guns.", "Gate in earth-filled walls with a walk above it, two posts for sentry guns."};
            case "ammo_dump" -> new String[]{"Working ammo store in timber behind an earth bank.", "Working ammo store in brick behind an earth bank.", "Working ammo store in concrete behind an earth bank."};
            case "barracks" -> new String[]{"Steel hut with 8 beds, washroom, arms racks, stores and a mess table. The working barracks.", "Brick building with 12 beds, washroom, armory and mess. The working barracks.", "Hardened building with two bunk rooms (18 beds), washroom, armory, mess hall and a blast entrance. The working barracks."};
            case "command_post" -> new String[]{"Steel cabin behind sandbags with a map table, desk, arms rack and radio mast. It has its own small barracks.", "Brick office with watch room, radio room, chief's office and a radio tower. It has its own small barracks and two roof spots for sentry guns.", "Hardened office: watch room with screens, guard room, arms lock-up, radio room, plant room and watch tower. It has its own small barracks and two roof spots for sentry guns."};
            default -> null;
        };
    }
    /** The "Included" line of a choice in this tier. */
    public static String included(Choice c, int tier) {
        String[] l = tierLines(c.piece());
        return l == null ? c.included() : l[Math.max(0, Math.min(tier, l.length - 1))];
    }

    /** The four wall looks of a site building are four ids: they share one choice. */
    public static boolean isLook(String id) { return id.matches("estate_(warehouse|jet|aircraft)_[a-d]"); }
    public static String first(String id) { return isLook(id) ? id.substring(0, id.length() - 1) + 'a' : id; }

    /** The rows for these buildings of the price list. A building this class has no words for gets a row of its own, so none is ever lost. */
    public static List<Kind> kinds(Collection<String> listed) {
        Set<String> left = new LinkedHashSet<>();
        for (String id : listed) left.add(first(id));
        boolean app = left.contains("launch_control");
        List<Kind> out = new ArrayList<>();
        for (Kind k : KINDS) {
            List<Choice> have = new ArrayList<>();
            for (Choice c : k.choices()) if (left.remove(c.piece()) || app && c.piece().equals(LAUNCH_APP)) have.add(c);
            if (!have.isEmpty()) out.add(new Kind(k.id(), k.name(), k.group(), k.use(), k.tell(), k.words(), have));
        }
        for (String id : left) out.add(k(id, Catalogue.nice(id), 1, "A building for your site.", "", "", c(id, "", SHELL, "", "")));
        out.sort(java.util.Comparator.comparingInt(k -> GROUPS.indexOf(k.group())));
        return out;
    }

    /** Every word typed, or its singular, must be in the row's name, group, choices, words or texts. Rows found without the texts come first. */
    public static List<Kind> search(List<Kind> kinds, String typed) {
        String[] want = typed.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Kind> out = new ArrayList<>(), more = new ArrayList<>();
        for (Kind k : kinds) {
            StringBuilder b = new StringBuilder(k.name() + " " + k.group() + " " + k.words());
            for (Choice c : k.choices()) b.append(' ').append(c.name());
            if (has(b, want)) { out.add(k); continue; }
            b.append(' ').append(k.use());
            for (Choice c : k.choices()) b.append(' ').append(c.included()).append(' ').append(c.buy());
            if (has(b, want)) more.add(k);
        }
        out.addAll(more);
        return out;
    }
    private static boolean has(StringBuilder text, String[] want) {
        String all = text.toString().toLowerCase(Locale.ROOT);
        for (String w : want) if (!all.contains(w) && !all.contains(one(w))) return false;
        return true;
    }
    /** "factories" -> "factory", "trucks" -> "truck"; a word that is no plural stays */
    private static String one(String w) {
        if (w.length() < 4 || !w.endsWith("s") || w.endsWith("ss")) return w;
        if (w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        return w.substring(0, w.length() - (w.matches(".*(s|x|z|ch|sh)es") ? 2 : 1));
    }

    /** "Heron Pad: Compact"; null for a building without words here. */
    public static String title(String id) {
        return TITLES.get(first(id));
    }
    private static final java.util.Map<String, String> TITLES = new java.util.HashMap<>();
    static { for (Kind k : KINDS) for (Choice c : k.choices()) TITLES.putIfAbsent(c.piece(), title(k, c)); }
    public static String title(Kind k, Choice c) { return c.name().isEmpty() ? k.name() : k.name() + ": " + c.name(); }

    /** ids named here twice, or that the price list does not know; "" = none */
    static String faults() {
        StringBuilder out = new StringBuilder();
        Set<String> seen = new HashSet<>();
        for (Kind k : KINDS) {
            if (!seen.add("kind " + k.id()) || k.use().isEmpty()) out.append(k.id()).append(' ');
            for (Choice c : k.choices()) if (!seen.add(c.piece()) || c.included().isEmpty() || !c.piece().equals(LAUNCH_APP) && Catalogue.piece(c.piece()) == null) out.append(c.piece()).append(' ');
        }
        return out.toString();
    }
}
