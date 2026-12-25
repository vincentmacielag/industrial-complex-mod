/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.civil;

/**
 * The finished launch sites the construction firms sell. Front = south (+z), y 0 = the ground block.
 * Sizes are those the pieces need when drawn: the mount is 9 x 9, the pad 11 across, the pad at least 24 from the mount.
 * Blocks are written as "name[property=value]" and no Minecraft class is used, so a script can draw the sites without the game.
 */
public final class SpacePlans {
    private SpacePlans() {}
    public interface Sink { void set(int x, int y, int z, String block); }

    /** Positions used by the self-check: mount and pad of the two flying sites. */
    public static final int MOUNT_X = 5, PAD_X = 29, ROW_Z = 6, DECK_Y = 1;

    /** True when the id names one of these sites. */
    public static boolean knows(String id) {
        return id.equals("hop_site") || id.equals("orbit_site") || id.equals("test_site") || id.equals("mission_control")
                || id.equals("catch_tower");
    }
    /** {width, depth, height} in blocks. */
    public static int[] size(String id) {
        return switch (id) {
            case "hop_site" -> new int[]{35, 13, 6};
            case "orbit_site" -> new int[]{35, 23, 9};
            case "test_site" -> new int[]{23, 15, 5};
            case "catch_tower" -> new int[]{17, 17, 9};
            default -> new int[]{21, 17, 14};
        };
    }

    public static void build(String id, Sink s) {
        switch (id) {
            case "hop_site" -> hop(s);
            case "orbit_site" -> orbit(s);
            case "test_site" -> test(s);
            case "mission_control" -> control(s);
            case "catch_tower" -> tower(s);
            default -> { }
        }
    }

    // ------------------------------------------------------------------ helpers
    private static void fill(Sink s, int x0, int y0, int z0, int x1, int y1, int z1, String b) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) s.set(x, y, z, b);
    }
    /** A facility piece (or the mission screen) facing the given way. */
    private static void piece(Sink s, int x, int y, int z, String id, String facing) {
        s.set(x, y, z, "indcomplex:" + id + "[facing=" + facing + "]");
    }
    private static void lamp(Sink s, int x, int z) {
        fill(s, x, 1, z, x, 3, z, "iron_bars");
        s.set(x, 4, z, "lantern");
    }

    // ------------------------------------------------------------------ flying sites
    /** The apron of a mount and a pad, rows z 0..12. */
    private static void launchStrip(Sink s) {
        for (int x = 0; x < 35; x++) for (int z = 0; z < 13; z++) {
            double pad = Math.hypot(x - PAD_X, z - ROW_Z);
            boolean mount = Math.abs(x - MOUNT_X) <= 5 && Math.abs(z - ROW_Z) <= 5;
            String b = mount ? "smooth_stone" : pad <= 5.8 ? "light_gray_concrete" : "gravel";
            if (!mount && pad > 5.8 && z >= 4 && z <= 8) b = z == 4 || z == 8 ? "yellow_concrete" : "gray_concrete";   // crawlerway
            if (mount && Math.abs(x - MOUNT_X) <= 1 && z >= ROW_Z) b = z - ROW_Z <= 3 ? "black_concrete" : "gray_concrete";   // flame trench
            s.set(x, 0, z, b);
        }
        piece(s, MOUNT_X, DECK_Y, ROW_Z, "launch_mount", "north");
        piece(s, PAD_X, DECK_Y, ROW_Z, "landing_pad", "north");
        lamp(s, 12, 1); lamp(s, 12, 11); lamp(s, 22, 1); lamp(s, 22, 11);
    }

    private static void hop(Sink s) { launchStrip(s); }

    private static void orbit(Sink s) {
        launchStrip(s);
        for (int x = 0; x < 35; x++) for (int z = 13; z < 23; z++) s.set(x, 0, z, "gravel");
        // propellant farm: tank on a slab, pipe run to the mount
        fill(s, 1, 0, 15, 5, 0, 19, "smooth_stone");
        piece(s, 3, 1, 17, "propellant_tank", "north");
        for (int z = 12; z <= 15; z++) s.set(1, 1, z, "lightning_rod[facing=south]");
        // console hut: the operator sits south of the console and looks north, through the window, at the rocket
        fill(s, 11, 0, 14, 19, 0, 21, "light_gray_concrete");
        fill(s, 11, 1, 15, 19, 3, 21, "white_concrete");
        fill(s, 12, 1, 16, 18, 3, 20, "air");
        fill(s, 13, 2, 15, 17, 2, 15, "glass");
        fill(s, 15, 1, 21, 15, 2, 21, "air");                      // door
        fill(s, 11, 4, 15, 19, 4, 21, "gray_concrete");
        s.set(13, 4, 18, "sea_lantern"); s.set(17, 4, 18, "sea_lantern");
        piece(s, 15, 1, 17, "flight_console", "south");
        for (int x : new int[]{11, 19}) { fill(s, x, 1, 15, x, 3, 15, "gray_concrete"); fill(s, x, 1, 21, x, 3, 21, "gray_concrete"); fill(s, x, 2, 17, x, 2, 19, "glass"); }
        fill(s, 12, 3, 21, 18, 3, 21, "blue_concrete");
        fill(s, 17, 5, 16, 17, 7, 16, "iron_bars");                   // hut antenna
        s.set(17, 8, 16, "end_rod[facing=up]");
        // tracking dish on its own slab
        fill(s, 23, 0, 15, 27, 0, 19, "smooth_stone");
        piece(s, 25, 1, 17, "tracking_dish", "north");
        lamp(s, 8, 21); lamp(s, 30, 21);
    }

    // ------------------------------------------------------------------ engine test area
    private static void test(Sink s) {
        for (int x = 0; x < 23; x++) for (int z = 0; z < 15; z++) s.set(x, 0, z, "gravel");
        fill(s, 7, 0, 3, 15, 0, 11, "smooth_stone");                 // clear 9 x 9 for a test stand
        fill(s, 2, 0, 6, 20, 0, 8, "gray_concrete");                 // exhaust trench line
        fill(s, 9, 0, 6, 13, 0, 8, "black_concrete");                // the marked spot
        s.set(11, 0, 7, "yellow_concrete");
        piece(s, 5, 1, 7, "flame_deflector", "east");
        piece(s, 17, 1, 7, "flame_deflector", "west");
        for (int z = 3; z <= 5; z++) s.set(5, 1, z, "lightning_rod[facing=south]");     // deluge pipe from the basin
        // water basin for the deluge
        fill(s, 0, 0, 0, 6, 0, 3, "smooth_stone");
        fill(s, 1, 0, 1, 5, 0, 2, "water");
        // propellant
        fill(s, 0, 0, 10, 4, 0, 14, "smooth_stone");
        piece(s, 2, 1, 12, "propellant_tank", "north");
        // bunker with a glass slit towards the spot, door at the back
        fill(s, 17, 0, 11, 22, 0, 14, "smooth_stone");
        fill(s, 18, 1, 11, 22, 3, 14, "light_gray_concrete");
        fill(s, 18, 3, 11, 22, 3, 14, "yellow_concrete");
        fill(s, 19, 1, 12, 21, 3, 13, "air");
        fill(s, 19, 2, 11, 21, 2, 11, "glass");
        fill(s, 22, 1, 12, 22, 2, 12, "air");
        s.set(20, 3, 12, "sea_lantern");
        fill(s, 18, 4, 11, 22, 4, 14, "smooth_stone_slab");
        lamp(s, 8, 0); lamp(s, 14, 0); lamp(s, 8, 14); lamp(s, 14, 14);
    }

    /**
     * No mount: the tower goes 7 to 16 blocks from the mount the owner already has. 8 sections in one column near the east
     * edge, 2 catch arms against the 8th, and the tanks, console and dish a stack needs on top of an orbital site's.
     */
    private static void tower(Sink s) {
        for (int x = 0; x < 17; x++) for (int z = 0; z < 17; z++) s.set(x, 0, z, "gravel");
        // plinth under the column
        fill(s, 11, 0, 6, 15, 0, 10, "smooth_stone");
        for (int x = 11; x <= 15; x++) { s.set(x, 0, 6, "yellow_concrete"); s.set(x, 0, 10, "yellow_concrete"); }
        for (int y = 1; y <= 8; y++) piece(s, 13, y, 8, "tower_section", "north");
        piece(s, 13, 8, 7, "catch_arm", "north");
        piece(s, 13, 8, 9, "catch_arm", "south");
        // tank farm along the west edge, one pipe trench to the tower
        fill(s, 0, 0, 0, 4, 0, 16, "smooth_stone");
        for (int z : new int[]{2, 8, 14}) piece(s, 2, 1, z, "propellant_tank", "north");
        fill(s, 5, 0, 8, 10, 0, 8, "gray_concrete");                        // covered pipe trench
        // dish at the back, console under a small shelter at the front
        fill(s, 6, 0, 0, 10, 0, 4, "smooth_stone");
        piece(s, 8, 1, 2, "tracking_dish", "north");
        fill(s, 6, 0, 12, 11, 0, 16, "light_gray_concrete");
        piece(s, 8, 1, 14, "flight_console", "south");
        for (int x : new int[]{6, 11}) { fill(s, x, 1, 13, x, 2, 13, "iron_bars"); fill(s, x, 1, 15, x, 2, 15, "iron_bars"); }
        fill(s, 6, 3, 13, 11, 3, 15, "smooth_stone_slab");
        lamp(s, 15, 1); lamp(s, 15, 15);
    }

    // ------------------------------------------------------------------ mission control
    private static void control(Sink s) {
        fill(s, 0, 0, 0, 20, 0, 16, "gray_concrete");
        fill(s, 0, 1, 0, 20, 6, 16, "light_gray_concrete");
        fill(s, 1, 1, 1, 19, 6, 15, "air");
        fill(s, 0, 7, 0, 20, 7, 16, "smooth_stone");
        for (int x = 4; x <= 16; x += 4) for (int z = 4; z <= 14; z += 5) s.set(x, 7, z, "sea_lantern");
        for (int z = 2; z <= 14; z++) if (z % 4 != 1) { fill(s, 0, 3, z, 0, 4, z, "glass"); fill(s, 20, 3, z, 20, 4, z, "glass"); }
        fill(s, 9, 1, 16, 11, 3, 16, "air");                          // entrance
        fill(s, 8, 4, 16, 12, 4, 16, "blue_concrete");
        for (int x : new int[]{3, 15}) fill(s, x, 3, 16, x + 2, 4, 16, "glass");
        // screen wall
        fill(s, 4, 1, 1, 16, 6, 1, "black_concrete");
        for (int x = 9; x <= 10; x++) for (int y = 3; y <= 4; y++) piece(s, x, y, 2, "mission_screen", "south");
        for (int x : new int[]{6, 14}) {                                   // side boards
            fill(s, x - 1, 3, 1, x + 1, 4, 1, "blue_stained_glass");
            s.set(x, 5, 1, "sea_lantern");
        }
        // three tiers of desks, the back ones higher
        for (int row = 0; row < 3; row++) {
            int z = 5 + row * 4;
            if (row > 0) fill(s, 2, 1, z - 1, 18, row, z + (row == 2 ? 3 : 2), "gray_concrete");
            fill(s, 9, 1, z - 1, 11, row, z + (row == 2 ? 3 : 2), "air");            // centre aisle
            for (int step = 1; step <= row; step++) fill(s, 9, step, z + 3 - step - row, 11, step, z + 3 - step - row, "gray_concrete");
            for (int x = 3; x <= 17; x++) {
                if (x >= 8 && x <= 12) continue;
                s.set(x, row + 1, z, "smooth_stone_slab[type=top]");
                if (x % 2 == 1) {
                    s.set(x, row + 2, z, "iron_trapdoor[facing=south,half=bottom,open=true]");
                    s.set(x, row + 1, z + 1, "dark_oak_stairs[facing=south]");
                }
            }
        }
        piece(s, 10, 1, 4, "flight_console", "south");
        outside(s);
    }

    /** Corner pilasters, a dark roof edge and the antenna mast, so it reads as a control centre from outside. */
    private static void outside(Sink s) {
        for (int x = 0; x <= 20; x++) { s.set(x, 7, 0, "gray_concrete"); s.set(x, 7, 16, "gray_concrete"); }
        for (int z = 0; z <= 16; z++) { s.set(0, 7, z, "gray_concrete"); s.set(20, 7, z, "gray_concrete"); }
        for (int x : new int[]{0, 7, 13, 20}) { fill(s, x, 1, 16, x, 6, 16, "gray_concrete"); fill(s, x, 1, 0, x, 6, 0, "gray_concrete"); }
        fill(s, 0, 5, 1, 0, 5, 15, "blue_concrete");
        fill(s, 20, 5, 1, 20, 5, 15, "blue_concrete");
        fill(s, 16, 8, 2, 18, 8, 4, "smooth_stone");                    // plant room on the roof
        fill(s, 3, 8, 3, 3, 12, 3, "iron_bars");
        s.set(3, 13, 3, "end_rod[facing=up]");
        fill(s, 5, 8, 3, 5, 10, 3, "iron_bars");
        s.set(5, 11, 3, "end_rod[facing=up]");
    }
}
