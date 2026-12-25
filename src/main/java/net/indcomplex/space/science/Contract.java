/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The kinds of contract a country can give. ids are saved: add, never rename. */
final class Contract {
    private Contract() {}

    enum Type { BRING, SURVEY, STATION, DELIVER, PHOTO, DATA, RESCUE, RELAY, ROCKET, LAND, BASE, INSTALL }
    /** where the points of a survey, station or rescue lie */
    enum Area { ANY, HIGHLANDS, MARIA, POLAR, FAR }

    /**
     * goods = "id", count pairs (what to bring, or what to supply). n = points to visit, or minutes a station has to run.
     * after = the first mission that has to be done before, "" = none. days 0 = no deadline (first missions, once per person).
     */
    record T(String id, Type type, int tier, long pay, int days, int rep, int n, Area area, List<Places.Kind> at, boolean once, String after, String title, String text, Object... goods) {
        int count(int i) { return (Integer) goods[i * 2 + 1]; }
        String good(int i) { return (String) goods[i * 2]; }
        int kinds() { return goods.length / 2; }
        /** all its goods are in this version of the mod (Moon data comes from the science equipment) */
        boolean there() {
            for (int i = 0; i < kinds(); i++) if (Science.item(good(i)) == net.minecraft.world.item.Items.AIR) return false;
            return true;
        }
    }
    static final Map<String, T> ALL = new LinkedHashMap<>();
    /** contracts done before each step opens */
    static final int[] STEP = {0, 3, 8, 15};
    static final String[] STEP_NAME = {"Step 1: easy", "Step 2: skilled", "Step 3: hard", "Step 4: expert"};

    static final Map<String, List<T>> STAGES = new LinkedHashMap<>();
    static final Map<String, String> LONG = new LinkedHashMap<>();
    /** the one that two countries give together */
    static final String JOINT = "joint_outpost";
    private static T part(Type type, long pay, int rep, int n, Area area, List<Places.Kind> at, String title, String text, Object... goods) { return new T("", type, 1, pay, 0, rep, n, area, at, true, "", title, text, goods); }
    private static void chain(String id, int tier, String after, String name, T... parts) {
        List<T> l = new java.util.ArrayList<>();
        for (T p : parts) l.add(new T(id, p.type, tier, p.pay, 0, p.rep, p.n, p.area, p.at, true, after, p.title, p.text, p.goods));
        STAGES.put(id, l);
        LONG.put(id, name);
        ALL.put(id, l.get(0));
    }
    static boolean isLong(T t) { return STAGES.containsKey(t.id()); }

    private static void add(String id, Type type, int tier, long pay, int days, int rep, int n, Area area, List<Places.Kind> at, String title, String text, Object... goods) {
        ALL.put(id, new T(id, type, tier, pay, days, rep, n, area, at, false, "", title, text, goods));
    }
    private static void first(String id, Type type, long pay, int rep, int n, Area area, String after, String title, String text, Object... goods) {
        ALL.put(id, new T(id, type, 1, pay, 0, rep, n, area, List.of(), true, after, title, text, goods));
    }
    static {
        List<Places.Kind> none = List.of();
        // the first missions: each once, one opens the next
        first("first_landing", Type.LAND, 30_000, 5, 0, Area.ANY, "", "First landing", "Stand on the Moon. Any crewed flight counts.");
        first("first_base", Type.BASE, 120_000, 6, 0, Area.ANY, "first_landing", "First base", "Have a Moon base with a finished solar array (Moon Base Console).");
        first("first_ice", Type.BRING, 110_000, 6, 0, Area.POLAR, "first_landing", "Polar ice", "Drill 4 ice cores in the polar shade, over 700 m north of the landing site, and bring them to Earth.", Samples.ICE_ID, 4);
        first("first_far", Type.SURVEY, 150_000, 8, 3, Area.FAR, "first_ice", "The far side", "Visit 3 marked points on the far side, over 850 m east of the landing site.");
        first("first_listen", Type.STATION, 200_000, 10, 15, Area.FAR, "first_far", "Listening post", "Set up a Survey Station on the far side and let it run.");
        // step 1
        add("soil", Type.BRING, 1, 14_000, 3, 2, 0, Area.HIGHLANDS, none, "Moon soil for a school", "Bring 8 soil samples to Earth. Dig moon dust or use a Core Drill in the highlands.", Samples.SOIL_ID, 8);
        add("rocks", Type.BRING, 1, 14_000, 3, 2, 0, Area.ANY, none, "Rocks for the museum", "Bring 6 pieces of moon rock to Earth. The rock lies four blocks down.", Samples.ROCK_ID, 6);
        add("near_survey", Type.SURVEY, 1, 22_000, 3, 2, 3, Area.HIGHLANDS, none, "Walk the highlands", "Visit 3 marked points in the highlands.");
        add("photo", Type.PHOTO, 1, 26_000, 3, 2, 0, Area.ANY, List.of(Places.Kind.LANDING, Places.Kind.BOULDERS, Places.Kind.OUTPOST), "Picture for the front page", "Photograph this place with a Survey Camera.");
        // step 2
        add("basalt", Type.BRING, 2, 42_000, 3, 3, 0, Area.MARIA, none, "Basalt cores", "Drill 4 basalt cores on the dark plains and bring them to Earth.", Samples.BASALT_ID, 4);
        add("quake", Type.STATION, 2, 48_000, 4, 3, 8, Area.HIGHLANDS, none, "Moonquake watch", "Set up a Survey Station in the highlands and let it run.");
        add("supply", Type.DELIVER, 2, 50_000, 4, 3, 0, Area.ANY, List.of(Places.Kind.OUTPOST), "Restock an outpost", "Take these goods to the terminal of the outpost. A new crew moves in.", "minecraft:bread", 16, "liquid_oxygen", 6);
        add("probe_data", Type.DATA, 2, 45_000, 3, 3, 0, Area.ANY, List.of(Places.Kind.PROBE), "What went wrong", "Read the memory card of the crashed probe.");
        add("plains_survey", Type.SURVEY, 2, 46_000, 3, 3, 4, Area.MARIA, none, "Map the dark plains", "Visit 4 marked points on the dark plains.");
        add("results", Type.BRING, 2, 52_000, 4, 3, 0, Area.ANY, none, "Moon science, first hand", "Bring 3 sets of Moon data to Earth. Moon science equipment makes them.", "moon_data", 3);
        // step 3
        add("polar_cores", Type.BRING, 3, 88_000, 4, 4, 0, Area.POLAR, none, "Ice for the laboratory", "Drill 5 ice cores in the polar shade, in the north, and bring them to Earth.", Samples.ICE_ID, 5);
        add("meteor", Type.BRING, 3, 90_000, 5, 4, 0, Area.ANY, none, "Metal from the sky", "Bring 3 meteorite fragments to Earth. Look in meteorite craters; new ones fall now and then.", Samples.METEOR_ID, 3);
        add("rescue", Type.RESCUE, 3, 100_000, 3, 6, 0, Area.ANY, none, "Crew in trouble", "A crew is stuck in its pod. Bring these goods and it can fly home.", "liquid_oxygen", 4, "battery_pack", 1);
        add("relay", Type.RELAY, 3, 240_000, 5, 5, 0, Area.ANY, none, "Relay satellite", "Launch a Comms Satellite of your own on a Heron (console, Jobs: your own satellite).");
        add("robot_return", Type.ROCKET, 3, 95_000, 4, 4, 0, Area.ANY, none, "Samples without a crew", "Set a Sample Rocket on open ground on Earth and launch it. It flies there and back alone.");
        add("plains_station", Type.STATION, 3, 75_000, 4, 4, 10, Area.MARIA, none, "Heat of the plains", "Set up a Survey Station on the dark plains and let it run.");
        add("deep_photo", Type.PHOTO, 3, 80_000, 3, 4, 0, Area.ANY, List.of(Places.Kind.TUBE, Places.Kind.DRILL, Places.Kind.ICE), "Underground cover story", "Photograph this place with a Survey Camera.");
        // step 4
        add("far_station", Type.STATION, 4, 150_000, 5, 5, 12, Area.FAR, none, "Radio silence", "Set up a Survey Station on the far side and let it run.");
        add("polar_survey", Type.SURVEY, 4, 135_000, 4, 5, 5, Area.POLAR, none, "Ice map of the north", "Visit 5 marked points in the polar shade.");
        add("polar_station", Type.STATION, 4, 145_000, 5, 5, 12, Area.POLAR, none, "The coldest thermometer", "Set up a Survey Station in the polar shade and let it run.");
        add("big_supply", Type.DELIVER, 4, 130_000, 5, 6, 0, Area.ANY, List.of(Places.Kind.OUTPOST), "A year of supplies", "Take these goods to the terminal of the outpost.", "minecraft:bread", 32, "liquid_oxygen", 12, "circuit_board", 4);
        // long missions
        List<Places.Kind> post = List.of(Places.Kind.OUTPOST), probe = List.of(Places.Kind.PROBE);
        chain("polar_water", 3, "first_ice", "Polar water station",
                part(Type.SURVEY, 40_000, 2, 3, Area.POLAR, none, "Find the ice", "Visit 3 marked points in the polar shade. The station goes where the ground is best."),
                part(Type.BRING, 45_000, 2, 0, Area.POLAR, none, "Prove it", "Bring 4 fresh ice cores from the polar shade to Earth. The laboratory wants to taste it.", Samples.ICE_ID, 4),
                part(Type.INSTALL, 90_000, 3, 0, Area.POLAR, none, "Turn on the tap", "Have an Ice Electrolyser of yours at work in the polar shade.", "ice_electrolyser", 1),
                part(Type.DELIVER, 60_000, 3, 0, Area.ANY, post, "First delivery", "Take the first water and oxygen of the new station to the terminal of an outpost.", "water_canister", 8, "liquid_oxygen", 4),
                part(Type.STATION, 160_000, 8, 10, Area.POLAR, none, "Watch the shade", "Set up a Survey Station that guards the ice field and let it run."));
        chain("far_scope", 3, "first_far", "Telescope on the far side",
                part(Type.SURVEY, 45_000, 2, 2, Area.FAR, none, "Somewhere quiet", "Visit 2 marked points on the far side, where no radio from Earth is heard."),
                part(Type.ROCKET, 70_000, 2, 0, Area.ANY, none, "The mirror's test flight", "Set a Sample Rocket on open ground on Earth and launch it: it tests how the mirror takes the shaking."),
                part(Type.INSTALL, 100_000, 3, 0, Area.FAR, none, "First light", "Have a Survey Telescope of yours at work on the far side.", "survey_telescope", 1),
                part(Type.STATION, 70_000, 2, 10, Area.FAR, none, "Is it really quiet?", "Set up a Survey Station at another spot on the far side and let it run: it listens for radio noise."),
                part(Type.BRING, 180_000, 8, 0, Area.ANY, none, "The first pictures", "Bring 6 sets of Moon Data to Earth.", "moon_data", 6));
        chain(JOINT, 2, "", "One outpost, two countries",
                part(Type.PHOTO, 30_000, 2, 0, Area.ANY, post, "See what is left", "Photograph the old outpost with a Survey Camera. Two countries want to open it again, together."),
                part(Type.DELIVER, 50_000, 2, 0, Area.ANY, post, "Air and bread", "Take these goods to its terminal.", "liquid_oxygen", 8, "minecraft:bread", 16),
                part(Type.DELIVER, 60_000, 2, 0, Area.ANY, post, "Repairs", "Take these goods to its terminal. The bricks come out of a Regolith Printer.", "moon_brick", 64, "circuit_board", 4),
                part(Type.INSTALL, 80_000, 3, 0, Area.ANY, post, "Air of its own", "Have an Oxygen Extractor of yours at work beside the outpost.", "oxygen_extractor", 1),
                part(Type.DELIVER, 150_000, 6, 0, Area.ANY, post, "Two flags, one table", "Both crews have moved in. Take the dinner to the terminal.", "minecraft:cooked_beef", 8, "minecraft:cake", 1));
        chain("quake_net", 2, "", "Moonquake network",
                part(Type.INSTALL, 40_000, 2, 0, Area.HIGHLANDS, none, "First ear", "Have a Seismometer Station of yours at work in the highlands.", "seismometer_station", 1),
                part(Type.INSTALL, 55_000, 2, 0, Area.MARIA, none, "Second ear", "Have a Seismometer Station of yours at work on the dark plains.", "seismometer_station", 1),
                part(Type.INSTALL, 80_000, 3, 0, Area.FAR, none, "Third ear", "Have a Seismometer Station of yours at work on the far side. With three, every quake can be found.", "seismometer_station", 1),
                part(Type.BRING, 150_000, 8, 0, Area.ANY, none, "What the Moon is made of", "Bring 6 sets of Moon Data to Earth.", "moon_data", 6));
        chain("lost_crew", 2, "", "The crew that left no log",
                part(Type.DATA, 40_000, 2, 0, Area.ANY, probe, "The last thing it saw", "Read the memory card of the crashed probe. It flew over the plains the day a crew went silent."),
                part(Type.PHOTO, 45_000, 2, 0, Area.ANY, post, "Lights left on", "Photograph the outpost they started from with a Survey Camera. Read the logs while you are there."),
                part(Type.SURVEY, 60_000, 3, 3, Area.MARIA, none, "Follow the tracks", "Visit 3 marked points on the dark plains, along the way their rover took."),
                part(Type.RESCUE, 170_000, 10, 0, Area.MARIA, none, "Bring them home", "They are alive, in their pod. Bring these goods and it can fly home.", "liquid_oxygen", 6, "battery_pack", 2, "minecraft:bread", 8));
        chain("origin", 3, "", "Where the Moon came from",
                part(Type.BRING, 30_000, 2, 0, Area.ANY, none, "The skin", "Bring rock and soil to Earth.", Samples.ROCK_ID, 6, Samples.SOIL_ID, 6),
                part(Type.BRING, 45_000, 2, 0, Area.MARIA, none, "The blood", "Bring 3 basalt cores from the dark plains to Earth.", Samples.BASALT_ID, 3),
                part(Type.BRING, 60_000, 2, 0, Area.POLAR, none, "The tears", "Bring 3 ice cores from the polar shade to Earth.", Samples.ICE_ID, 3),
                part(Type.BRING, 90_000, 3, 0, Area.ANY, none, "The scars", "Bring 2 meteorite fragments to Earth.", Samples.METEOR_ID, 2),
                part(Type.BRING, 170_000, 8, 0, Area.ANY, none, "The answer", "Bring 8 sets of Moon Data to Earth. Then the paper can be written, with your name on it.", "moon_data", 8));
    }
}
