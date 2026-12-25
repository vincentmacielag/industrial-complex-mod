/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.area;

import java.util.ArrayList;
import java.util.List;

public final class AreaLayout {
    private AreaLayout() {}

    /** Takes one block of a column: height above the paved level, block name, and for a few blocks a detail (facing, axis, sides, sign text). */
    public interface Out { void set(int h, String block, String detail); }

    /** Depth of the quay apron inland from the water's edge, and how far the crane booms reach over the water. */
    public static final int APRON = 24, BOOM = 10;

    /** Ground rectangles this class draws in, {x0, z0, x1, z1} with x1, z1 not included. */
    public static List<int[]> boxes(AreaData.Zone a) {
        List<int[]> out = new ArrayList<>();
        if (a.park() != null) out.add(a.park());
        if (a.q0() != null) out.add(quayBox(a));
        out.addAll(a.launch());
        if (a.oil() != null) out.add(a.oil());
        return out;
    }

    /** The quay with its apron and the water the booms reach over. */
    public static int[] quayBox(AreaData.Zone a) {
        int[] p = a.q0(), q = a.q1();
        int lo = a.dir() % 2 == 0 ? Math.min(p[0], q[0]) : Math.min(p[1], q[1]);
        int hi = a.dir() % 2 == 0 ? Math.max(p[0], q[0]) : Math.max(p[1], q[1]);
        return switch (a.dir()) {
            case 0 -> new int[]{lo, p[1] - BOOM, hi, p[1] + APRON};
            case 2 -> new int[]{lo, p[1] - APRON, hi, p[1] + BOOM};
            case 1 -> new int[]{p[0] - APRON, lo, p[0] + BOOM, hi};
            default -> new int[]{p[0] - BOOM, lo, p[0] + APRON, hi};
        };
    }

    private static boolean in(int[] r, int x, int z) { return x >= r[0] && z >= r[1] && x < r[2] && z < r[3]; }

    /** Draws the column (x, z). Returns false when the column is to be left as the world made it. */
    public static boolean column(AreaData.Zone a, int x, int z, Out out) {
        if (a.park() != null && in(a.park(), x, z)) { park(a, x, z, out); return true; }
        if (a.q0() != null && in(quayBox(a), x, z)) return quay(a, x, z, out);
        for (int[] r : a.launch()) if (in(r, x, z)) return launch(r, x, z, out);
        if (a.oil() != null && in(a.oil(), x, z)) {   // left empty for the oil field; only its four corners are marked
            int[] r = a.oil();
            if ((x == r[0] || x == r[2] - 1) && (z == r[1] || z == r[3] - 1)) { out.set(0, "indcomplex:hazard_stripe", ""); out.set(1, "indcomplex:bollard", ""); return true; }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ industrial park

    /** {1 when the middle road runs along z (else along x), first road column, gate end: 0 low, 1 high}. */
    public static int[] road(AreaData.Zone a) {
        int[] k = a.park();
        int[] xs = a.plots().stream().mapToInt(p -> p.r()[0]).distinct().sorted().toArray();
        boolean alongZ = xs.length == 2;
        int axis = alongZ ? 0 : 1;
        int first = a.plots().stream().mapToInt(p -> p.r()[axis]).min().orElse(k[axis]);
        int edge = Integer.MAX_VALUE;
        for (AreaData.Plot p : a.plots()) if (p.r()[axis] == first) edge = Math.min(edge, p.r()[axis + 2]);
        int along = alongZ ? 1 : 0;
        int mid = (a.pad()[along] + a.pad()[along + 2]) / 2;
        return new int[]{alongZ ? 1 : 0, edge, Math.abs(k[along] - mid) <= Math.abs(k[along + 2] - mid) ? 0 : 1};
    }

    private static void park(AreaData.Zone a, int x, int z, Out out) {
        int[] k = a.park(), rd = road(a);
        boolean alongZ = rd[0] == 1;
        int across = (alongZ ? x : z) - rd[1];                       // 0..15 across the road
        int along = alongZ ? z - k[1] : x - k[0];                    // from the low end of the road
        int len = alongZ ? k[3] - k[1] : k[2] - k[0];
        int fromGate = rd[2] == 0 ? along : len - 1 - along;
        boolean road = across >= 0 && across < 16;
        boolean edge = x == k[0] || z == k[1] || x == k[2] - 1 || z == k[3] - 1;
        if (road) {
            boolean walk = across < 2 || across > 13;
            out.set(0, walk ? "indcomplex:sidewalk" : "indcomplex:asphalt_road", "");
            if (!walk && across == 7 && fromGate > 3 && along % 8 < 5) out.set(1, "indcomplex:asphalt_line_yellow", alongZ ? "axis=z" : "axis=x");
            if (walk && (across == 0 || across == 15) && along % 16 == 8) out.set(1, "lamp", face(alongZ, across == 0));
            if (fromGate == 0 && (across == 1 || across == 14)) for (int h = 1; h <= 6; h++) out.set(h, "indcomplex:steel_beam", "axis=y");
            if (fromGate == 0 && across > 1 && across < 14) out.set(6, "indcomplex:steel_beam", alongZ ? "axis=x" : "axis=z");
            if (fromGate == 0 && (across == 2 || across == 13)) out.set(1, "indcomplex:bollard", "");
            if (fromGate == 2 && across == 1) out.set(1, "sign", a.title() + "|Industrial Park||Plots 1 to " + a.plots().size());
            if (edge && fromGate != 0 && (walk || rd[2] == (along == 0 ? 1 : 0))) fence(k, x, z, out);
            return;
        }
        for (int i = 0; i < a.plots().size(); i++) {
            int[] r = a.plots().get(i).r();
            if (!in(r, x, z)) continue;
            boolean border = x == r[0] || z == r[1] || x == r[2] - 1 || z == r[3] - 1;
            boolean corner = (x == r[0] || x == r[2] - 1) && (z == r[1] || z == r[3] - 1);
            out.set(0, border ? "minecraft:polished_andesite" : "minecraft:grass_block", "");
            if (corner) out.set(1, "indcomplex:bollard", "");
            // the number board stands at the middle of the side on the road
            int lo = alongZ ? r[0] : r[1], hi = alongZ ? r[2] : r[3];
            int side = lo >= rd[1] + 16 ? lo : hi - 1;
            int mid = alongZ ? (r[1] + r[3]) / 2 : (r[0] + r[2]) / 2;
            if ((alongZ ? x : z) == side && (alongZ ? z : x) == mid) out.set(1, "sign", "Plot " + (i + 1) + "|" + a.title() + "|Buy it in the|Buy land app");
            return;
        }
        // the margin: gravel, fence, lamps, the substation in one corner
        out.set(0, "minecraft:gravel", "");
        if (edge) { fence(k, x, z, out); return; }
        int ux = x - k[0], uz = z - k[1];
        if (ux >= 3 && ux <= 12 && uz >= 3 && uz <= 9) { substation(ux - 3, uz - 3, out); return; }
        boolean nearX = x == k[0] + 4 || x == k[2] - 5, nearZ = z == k[1] + 4 || z == k[3] - 5;
        if (nearX && (z - k[1]) % 24 == 20) out.set(1, "lamp", x == k[0] + 4 ? "east" : "west");
        else if (nearZ && (x - k[0]) % 24 == 20) out.set(1, "lamp", z == k[1] + 4 ? "south" : "north");
    }

    private static String face(boolean alongZ, boolean low) { return alongZ ? (low ? "east" : "west") : (low ? "south" : "north"); }

    private static void fence(int[] k, int x, int z, Out out) {
        boolean we = z == k[1] || z == k[3] - 1, ns = x == k[0] || x == k[2] - 1;
        String sides = (we && x > k[0] ? "w" : "") + (we && x < k[2] - 1 ? "e" : "") + (ns && z > k[1] ? "n" : "") + (ns && z < k[3] - 1 ? "s" : "");
        out.set(1, "indcomplex:chain_link_fence", sides);
        out.set(2, "indcomplex:chain_link_fence", sides);
    }

    /** 10 x 7: fence around, three transformers, a bus bar on two posts. */
    private static void substation(int u, int v, Out out) {
        out.set(0, "indcomplex:concrete_panel", "");
        if (u == 0 || u == 9 || v == 0 || v == 6) {
            if (v == 6 && (u == 4 || u == 5)) return;   // the way in
            String s = (v == 0 || v == 6) ? (u > 0 ? "w" : "") + (u < 9 ? "e" : "") : "";
            if (u == 0 || u == 9) s += (v > 0 ? "n" : "") + (v < 6 ? "s" : "");
            out.set(1, "indcomplex:chain_link_fence", s);
            out.set(2, "indcomplex:chain_link_fence", s);
            return;
        }
        if (v == 3 && (u == 2 || u == 4 || u == 6)) { out.set(1, "indcomplex:substation_panel", ""); out.set(2, "indcomplex:substation_panel", ""); }
        if (v == 2 && (u == 1 || u == 8)) for (int h = 1; h <= 4; h++) out.set(h, "indcomplex:steel_beam", "axis=y");
        if (v == 2 && u > 1 && u < 8) out.set(4, "indcomplex:steel_beam", "axis=x");
    }

    // ------------------------------------------------------------------------------------------------ port

    private static boolean quay(AreaData.Zone a, int x, int z, Out out) {
        int[] box = quayBox(a);
        int d = switch (a.dir()) { case 0 -> z - a.q0()[1]; case 2 -> a.q0()[1] - 1 - z; case 1 -> a.q0()[0] - 1 - x; default -> x - a.q0()[0]; };
        int u = a.dir() % 2 == 0 ? x - box[0] : z - box[1];
        int len = a.dir() % 2 == 0 ? box[2] - box[0] : box[3] - box[1];
        boolean any = false;
        if (d >= 0) {
            any = true;
            out.set(0, d < 2 ? "indcomplex:hazard_stripe" : "indcomplex:concrete_panel", "");
            if (d == 0) for (int h = -1; h >= -10; h--) out.set(h, "indcomplex:concrete_panel", "");
            if (d == 1 && u % 8 == 4) out.set(1, "indcomplex:bollard", "");
            if (d == APRON - 2 && u % 32 == 16 && Math.abs(u - len / 2) > 10) out.set(1, "lamp", switch (a.dir()) { case 0 -> "north"; case 2 -> "south"; case 1 -> "east"; default -> "west"; });
        }
        // two gantry cranes, legs on the apron, the boom out over the water
        for (int c : new int[]{len / 4, len * 3 / 4}) {
            int cu = u - c;
            if (cu < -5 || cu > 5) continue;
            if ((cu == -5 || cu == 5) && (d == 3 || d == 11)) for (int h = 1; h <= 13; h++) out.set(h, "minecraft:yellow_concrete", "");
            if ((cu == -5 || cu == 5) && d >= 3 && d <= 11) { out.set(14, "minecraft:yellow_concrete", ""); any = true; }
            if ((d == 3 || d == 11) && cu > -5 && cu < 5) out.set(14, "indcomplex:steel_beam", a.dir() % 2 == 0 ? "axis=x" : "axis=z");
            if (cu >= -1 && cu <= 1 && d >= -BOOM && d <= 14) {
                if (cu == 0) out.set(15, "minecraft:yellow_concrete", "");
                else out.set(15, "indcomplex:safety_rail", a.dir() % 2 == 0 ? "ns" : "we");
                any = true;
            }
            if (cu == 0 && d == -4) { for (int h = 9; h <= 14; h++) out.set(h, "minecraft:chain", ""); any = true; }
            if (cu >= -1 && cu <= 1 && d >= -6 && d <= -2) { out.set(7, "indcomplex:corrugated_metal_red", ""); out.set(8, "indcomplex:corrugated_metal_red", ""); any = true; }
            if (cu >= -1 && cu <= 1 && d >= 11 && d <= 14) { out.set(16, "indcomplex:corrugated_metal_galvanized", ""); out.set(17, "indcomplex:roof_corrugated_slab", ""); }
        }
        // containers in stacks, and a transit shed in the middle
        if (d >= 14 && d <= 19 && u % 8 >= 1 && u % 8 <= 6 && Math.abs(u - len / 2) > 16 && u > 8 && u < len - 8) {
            int stack = u / 8, row = (d - 14) / 3;
            int high = (stack * 7 + row * 3) % 3;
            String[] paint = {"indcomplex:corrugated_metal_red", "indcomplex:corrugated_metal_galvanized", "indcomplex:corrugated_metal_green", "indcomplex:corrugated_metal_rusted"};
            if (d != 17) for (int n = 0; n < high; n++) for (int h = 1; h <= 3; h++) out.set(n * 3 + h, paint[(stack + row * 2 + n) % paint.length], "");
        }
        int su = u - (len / 2 - 9);
        if (su >= 0 && su < 18 && d >= 12 && d <= 22) shed(a, su, d - 13, out);
        return any;
    }

    /** The four transit sheds; each quay gets one, so neighbouring ports do not look alike. */
    public static final String[] SHEDS = {"steel", "brick", "panel", "timber"};
    private static final List<String> SHED_ORDER = List.of("valemont", "ostrand", "red_mesa", "ironhaven", "tarnfell", "verdant",
            "sunreach", "brinehold", "saltmarsh", "kaldera", "freeport", "spacecoast", "quarryland");
    public static int shedLook(AreaData.Zone a) { return Math.floorMod(SHED_ORDER.indexOf(a.id()), SHEDS.length); }

    private static final String[] SIDES = {"north", "east", "south", "west"};

    /**
     * 18 (u, along the quay) x 10 (v, from the water side inland) transit shed. v = -1 is the strip in front of it (canopy, lamps).
     * A rolled-up loading door toward the water, a personnel door with buttons, pallet racks, stacked goods and hall lamps inside.
     */
    private static void shed(AreaData.Zone a, int u, int v, Out out) {
        int look = shedLook(a);
        String front = SIDES[a.dir()], back = SIDES[(a.dir() + 2) % 4];
        boolean flat = look == 2;
        boolean bay = u >= 7 && u <= 12;                 // the vehicle doorway
        boolean door = u == 3;                           // the personnel door
        if (v < 0) {
            if (u >= 6 && u <= 13) out.set(5, flat ? "minecraft:smooth_stone_slab" : look == 3 ? "minecraft:spruce_slab" : "indcomplex:roof_corrugated_slab", "type=bottom");
            if (u == 4 || u == 14) out.set(4, "indcomplex:light_wall", "facing=" + front + ",lit=true");
            return;
        }
        boolean fr = v == 0, bk = v == 9, end = u == 0 || u == 17, wall = fr || bk || end;
        out.set(0, "indcomplex:concrete_panel", "");
        String skin = switch (look) { case 0 -> "indcomplex:metal_siding"; case 1 -> "indcomplex:brick_red"; case 2 -> "indcomplex:precast_panel"; default -> "indcomplex:wall_white"; };
        String foot = switch (look) { case 0, 1 -> "indcomplex:industrial_brick"; case 2 -> "indcomplex:concrete_panel"; default -> "minecraft:stone_bricks"; };
        String pier = switch (look) { case 0 -> "indcomplex:steel_beam"; case 1 -> "indcomplex:industrial_brick"; case 2 -> "minecraft:gray_concrete"; default -> "minecraft:stripped_dark_oak_log"; };
        String along = a.dir() % 2 == 0 ? "we" : "ns", across = a.dir() % 2 == 0 ? "ns" : "we";
        if (wall) for (int h = 1; h <= 6; h++) {
            if (fr && bay) {
                if (h == 4) out.set(h, "indcomplex:loading_bay_shutter", "facing=" + front);      // rolled up
                else if (h > 4) out.set(h, look == 3 ? "minecraft:stripped_dark_oak_log" : "indcomplex:steel_beam", look == 3 ? "axis=" + (a.dir() % 2 == 0 ? "x" : "z") : "axis=" + (a.dir() % 2 == 0 ? "x" : "z"));
                continue;
            }
            if (fr && door && h <= 2) {
                out.set(h, look == 3 ? "minecraft:spruce_door" : "minecraft:iron_door", "facing=" + back + ",half=" + (h == 1 ? "lower" : "upper"));
                continue;
            }
            boolean post = end ? (fr || bk) : (u == 6 || u == 13 || (bk && u % 4 == 2));
            boolean window = !post && switch (look) {
                case 0 -> h == 5 && (end ? v >= 2 && v <= 7 : u >= 1 && u <= 16);                     // ribbon under the eaves
                case 1 -> h >= 2 && h <= 4 && (end ? v % 3 == 2 : u == 1 || u == 4 || u == 10 || u == 15);   // tall works windows
                case 2 -> (u <= 5 || end && u == 0) && h >= 2 && h <= 5 && (end ? v <= 4 : true);      // glazed office corner
                default -> h >= 2 && h <= 3 && (end ? v == 3 || v == 6 : u == 1 || u == 15 || u == 9);
            };
            if (post) out.set(h, pier, pier.endsWith("beam") || pier.endsWith("log") ? "axis=y" : "");
            else if (window) out.set(h, "indcomplex:steel_window", end ? across : along);
            else if (h == 1) out.set(h, foot, "");
            else if (look == 2 && h == 6) out.set(h, "minecraft:blue_concrete", "");                 // colour band
            else if (look == 3 && h == 4) out.set(h, "minecraft:stripped_dark_oak_log", "axis=" + (end == (a.dir() % 2 == 0) ? "z" : "x"));
            else out.set(h, skin, "");
        }
        // inside: racks along the back wall, stacked goods at the ends, lamps on the roof beams
        if (v == 8 && u >= 1 && u <= 16 && u % 4 != 0) {
            int col = (u - 1) % 4;                               // u 1..3, 5..7, 9..11, 13..15
            if (a.dir() < 2) col = 2 - col;
            for (int l = 0; l < 4; l++) out.set(l + 1, "indcomplex:pallet_rack", "facing=" + front + ",part=" + (l * 3 + col));
        }
        if ((u == 1 || u == 16) && v >= 2 && v <= 5) {
            String goods = (v + u) % 2 == 0 ? "boxes" : "parts";
            out.set(1, "indcomplex:goods_stack", "facing=" + SIDES[(a.dir() % 2 == 0 ? (u == 1 ? 1 : 3) : (u == 1 ? 2 : 0))] + ",goods=" + goods);
        }
        boolean beam = (u == 4 || u == 13) && v >= 1 && v <= 8;
        if (beam) {
            out.set(7, flat ? "indcomplex:roof_gravel" : "indcomplex:steel_beam", flat ? "" : "axis=" + (a.dir() % 2 == 0 ? "z" : "x"));
            if (v == 3 || v == 6) out.set(6, "indcomplex:light_highbay", "facing=down,lit=true");
        }
        roof(look, u, v, front, back, skin, out, beam);
    }

    private static void roof(int look, int u, int v, String front, String back, String skin, Out out, boolean beam) {
        boolean end = u == 0 || u == 17, wall = end || v == 0 || v == 9;
        if (look == 2) {                                  // flat gravel roof, parapet, two roof units
            if (!beam) out.set(7, "indcomplex:roof_gravel", "");
            if (wall) out.set(8, "indcomplex:precast_panel_slab", "type=bottom");
            else if ((u == 4 || u == 5 || u == 12 || u == 13) && (v == 4 || v == 5)) out.set(8, "indcomplex:metal_grate", "");
            return;
        }
        if (look == 1) {                                  // sawtooth: three teeth, the steep face glazed
            int t = u % 6, top = 7 + t / 2;
            out.set(top, "indcomplex:roof_slate_slab", "type=" + (t % 2 == 0 ? "bottom" : "top"));
            if (t == 5 || u == 17) for (int h = 7; h < top; h++) out.set(h, "indcomplex:steel_window", front.equals("north") || front.equals("south") ? "ns" : "we");
            if ((v == 0 || v == 9) && t < 5) for (int h = 7; h < top; h++) out.set(h, skin, "");
            return;
        }
        // gable roof along the quay
        String cover = look == 0 ? "indcomplex:roof_corrugated" : "indcomplex:roof_shingle_wood";
        int step = Math.min(v, 9 - v), h = 7 + step;
        if (step == 4) out.set(h, cover + "_slab", "type=bottom");
        else out.set(h, cover + "_stairs", "facing=" + (v < 5 ? back : front) + ",half=bottom");
        if (end) for (int g = 7; g < h; g++) out.set(g, skin, "");
    }

    // ------------------------------------------------------------------------------------------------ launch ground

    private static boolean launch(int[] r, int x, int z, Out out) {
        int in = Math.min(Math.min(x - r[0], r[2] - 1 - x), Math.min(z - r[1], r[3] - 1 - z));
        int cx = (r[0] + r[2]) / 2, cz = (r[1] + r[3]) / 2, m = Math.max(Math.abs(x - cx), Math.abs(z - cz));
        boolean drive = Math.abs(z - cz) <= 3 || Math.abs(x - cx) <= 3;
        if (in < 2) { out.set(0, "indcomplex:hazard_stripe", ""); return true; }
        if (in >= 4 && in < 12) { out.set(0, "indcomplex:asphalt_road", ""); return true; }
        if (m <= 32) {
            out.set(0, m == 32 || m == 16 ? "indcomplex:hazard_stripe" : "indcomplex:concrete_panel", "");
            if (Math.abs(x - cx) == 30 && Math.abs(z - cz) == 30) {
                for (int h = 1; h <= 12; h++) out.set(h, "indcomplex:steel_beam", "axis=y");
                out.set(13, "indcomplex:floodlight", z < cz ? "facing=south" : "facing=north");
            }
            return true;
        }
        if (drive && in >= 12) { out.set(0, "indcomplex:asphalt_road", ""); return true; }
        return false;
    }
}
