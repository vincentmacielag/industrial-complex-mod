/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import java.util.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** One building style per nation (data only). Template = one family of fronts; seed picks template, colors, extras. */
public final class St {
    // roof kinds
    public static final int GSIDE = 0, GFRONT = 1, HIP = 2, FLAT = 3, STEP = 4, CROSS = 5, MONO = 6;
    // balcony kinds
    public static final int B_NONE = 0, B_JULIET = 1, B_WALK = 2, B_BOXES = 3, B_ESCAPE = 4;
    // wall patterns
    public static final int P_PLAIN = 0, P_TIMBER = 1, P_BAND = 2, P_PAINT = 3, P_WOOD = 4, P_QUOIN = 5, P_PANEL = 6, P_LATTICE = 7;
    // ground floors (-1 by use)
    public static final int G_USE = -1, G_PLAIN = 0, G_SHOP = 1, G_ARCADE = 2, G_GATE = 3;

    /** roof kind, pitch (1 = 45 deg, 2 = low), cap (max roof height in blocks), fv (ground front wall v: 1 or 2), jetty, balcony, pattern, ground, chimney(percent) */
    public record T(int roof, int pitch, int cap, int fv, boolean jetty, int bal, int pat, int ground, int chim) {}
    static T t(int roof, int pitch, int cap, int fv, boolean jetty, int bal, int pat, int ground, int chim) { return new T(roof, pitch, cap, fv, jetty, bal, pat, ground, chim); }

    public String id;
    public BlockState[] up, low;          // upper walls, ground walls
    public BlockState accent, post, beam; // accent band, corner/window post, horizontal beam row (log)
    public Mat[] roofs; public Mat trim;  // roof choices, rake/eave trim
    public Mat eave;                      // dark first row under snow (nullable)
    public boolean snow;                  // roofs are snow white
    public Block door, shutter, pane;
    public BlockState rail, paving, paving2, floorG, floorU, counter, base;
    public Block[] cloth;                 // awning wool colors
    public T[] town, rural;
    public boolean vines, flowers, stilts, gutterFire;
    public String[] potted = {"potted_red_tulip", "potted_poppy", "potted_azure_bluet", "potted_cornflower", "potted_pink_tulip", "potted_orange_tulip"};

    static BlockState[] bl(String... n) { BlockState[] r = new BlockState[n.length]; for (int i = 0; i < n.length; i++) r[i] = Buf.bs(n[i]); return r; }
    static Mat[] mats(String... n) { Mat[] r = new Mat[n.length]; for (int i = 0; i < n.length; i++) r[i] = n[i].contains(":") ? Mat.m(n[i].split(":")[0], n[i].split(":")[1], n[i].split(":")[2]) : Mat.m(n[i]); return r; }
    static Block[] blks(String... n) { Block[] r = new Block[n.length]; for (int i = 0; i < n.length; i++) r[i] = Buf.blk(n[i]); return r; }

    static final Map<String, St> ALL = new HashMap<>();
    public static St of(String nation) { if (ALL.isEmpty()) init(); St s = ALL.get(nation); return s != null ? s : ALL.get("spawn"); }

    static St mk(String id) { St s = new St(); s.id = id; ALL.put(id, s); s.door = Buf.blk("oak_door"); s.shutter = Buf.blk("spruce_trapdoor"); s.pane = Buf.blk("glass_pane");
        s.rail = Buf.bs("iron_bars"); s.paving = Buf.bs("stone_bricks"); s.paving2 = Buf.bs("cobblestone"); s.floorG = Buf.bs("polished_andesite"); s.floorU = Buf.bs("birch_planks");
        s.counter = Buf.bs("dark_oak_planks"); s.base = Buf.bs("stone_bricks"); s.accent = Buf.bs("polished_andesite"); s.post = Buf.bs("stripped_dark_oak_log"); s.beam = s.post;
        s.trim = Mat.m("stone_bricks"); s.cloth = blks("red_wool", "white_wool", "blue_wool", "orange_wool", "green_wool", "cyan_wool", "pink_wool", "purple_wool"); return s; }

    static void init() {
        // ---- tarnfell: Swiss alpine, snow roofs, chalets and pale stone town houses
        St s = mk("tarnfell"); s.snow = true; s.flowers = true; s.vines = false;
        s.up = bl("smooth_sandstone", "white_terracotta", "white_concrete", "orange_terracotta"); s.low = bl("stone_bricks", "cobblestone", "white_terracotta", "andesite");
        s.post = Buf.bs("stripped_dark_oak_log"); s.beam = Buf.bs("dark_oak_log"); s.accent = Buf.bs("dark_oak_planks");
        s.roofs = mats("snow_block"); s.eave = Mat.m("dark_oak_planks"); s.trim = Mat.m("stone_bricks"); s.shutter = Buf.blk("jungle_trapdoor"); s.door = Buf.blk("spruce_door");
        s.rail = Buf.bs("spruce_fence"); s.floorU = Buf.bs("spruce_planks"); s.paving = Buf.bs("stone_bricks"); s.counter = Buf.bs("spruce_planks");
        s.cloth = blks("red_wool", "white_wool", "blue_wool", "green_wool", "orange_wool", "red_wool");
        s.town = new T[]{
            t(GSIDE, 2, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 60),     // chalet: low wide roof, 2 block overhang, carved balcony
            t(GFRONT, 1, 5, 1, true, B_BOXES, P_TIMBER, G_USE, 50),    // steep timber front gable with jetty
            t(HIP, 1, 4, 1, false, B_JULIET, P_BAND, G_ARCADE, 40),    // pale stone town house, big hip roof, arcade
            t(CROSS, 1, 4, 1, false, B_BOXES, P_QUOIN, G_USE, 60),     // cross gable, quoin stones
            t(STEP, 1, 4, 1, false, B_JULIET, P_PAINT, G_SHOP, 40),    // stepped gable, painted
            t(GSIDE, 2, 3, 2, false, B_WALK, P_TIMBER, G_USE, 50)};
        s.rural = new T[]{t(GSIDE, 2, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 80), t(GSIDE, 2, 3, 2, false, B_WALK, P_WOOD, G_PLAIN, 70), t(GFRONT, 2, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 70)};
        // ---- valemont: Riviera, white and pastel with orange roofs, terraces
        s = mk("valemont"); s.flowers = true; s.vines = true;
        s.up = bl("white_concrete", "smooth_sandstone", "white_terracotta", "pink_terracotta", "light_blue_terracotta"); s.low = bl("white_concrete", "smooth_sandstone", "stone_bricks");
        s.post = Buf.bs("stripped_spruce_log"); s.beam = Buf.bs("spruce_log"); s.accent = Buf.bs("smooth_sandstone");
        s.roofs = mats("red_sandstone", "waxed_cut_copper:waxed_cut_copper_stairs:waxed_cut_copper_slab", "bricks"); s.trim = Mat.m("smooth_sandstone", "smooth_sandstone_stairs", "smooth_sandstone_slab");
        s.shutter = Buf.blk("warped_trapdoor"); s.rail = Buf.bs("iron_bars"); s.floorU = Buf.bs("birch_planks"); s.cloth = blks("red_wool", "white_wool", "blue_wool", "orange_wool", "green_wool", "white_wool"); s.paving = Buf.bs("smooth_sandstone"); s.paving2 = Buf.bs("stone_bricks");
        s.town = new T[]{
            t(HIP, 2, 3, 1, false, B_JULIET, P_PLAIN, G_USE, 50), t(GSIDE, 2, 3, 1, false, B_BOXES, P_QUOIN, G_USE, 40), t(FLAT, 1, 2, 1, false, B_JULIET, P_BAND, G_ARCADE, 0),
            t(GFRONT, 2, 4, 1, false, B_BOXES, P_PLAIN, G_USE, 40), t(CROSS, 2, 3, 1, false, B_JULIET, P_PLAIN, G_USE, 50), t(STEP, 2, 3, 1, false, B_BOXES, P_BAND, G_SHOP, 40)};
        s.rural = s.town;
        // ---- ostrand: Eastern bloc, gray concrete panels, brick state buildings
        s = mk("ostrand");
        s.up = bl("light_gray_concrete", "bricks", "smooth_sandstone", "stone_bricks"); s.low = bl("stone_bricks", "polished_andesite", "bricks");
        s.post = Buf.bs("polished_andesite"); s.beam = Buf.bs("polished_andesite"); s.accent = Buf.bs("gray_concrete");
        s.roofs = mats("deepslate_tiles:deepslate_tile_stairs:deepslate_tile_slab", "stone_bricks"); s.trim = Mat.m("polished_andesite"); s.door = Buf.blk("iron_door"); s.shutter = Buf.blk("iron_trapdoor");
        s.rail = Buf.bs("iron_bars"); s.floorU = Buf.bs("spruce_planks"); s.paving = Buf.bs("polished_andesite"); s.paving2 = Buf.bs("andesite"); s.cloth = blks("red_wool", "white_wool", "gray_wool");
        s.town = new T[]{
            t(FLAT, 1, 2, 1, false, B_NONE, P_PANEL, G_PLAIN, 0), t(FLAT, 1, 2, 1, false, B_JULIET, P_BAND, G_ARCADE, 0), t(HIP, 1, 4, 1, false, B_JULIET, P_QUOIN, G_USE, 30),
            t(STEP, 1, 4, 1, false, B_JULIET, P_BAND, G_USE, 30), t(FLAT, 1, 2, 1, false, B_NONE, P_QUOIN, G_SHOP, 0), t(MONO, 1, 3, 1, false, B_NONE, P_PANEL, G_PLAIN, 0)};
        s.rural = new T[]{t(GSIDE, 1, 3, 1, false, B_NONE, P_PLAIN, G_PLAIN, 90), t(GSIDE, 1, 3, 1, false, B_BOXES, P_QUOIN, G_PLAIN, 90), t(HIP, 1, 3, 1, false, B_NONE, P_PLAIN, G_PLAIN, 90)};
        // ---- sunreach: US downtown brick, porches in suburbs
        s = mk("sunreach");
        s.up = bl("bricks", "terracotta", "red_terracotta", "brown_terracotta", "white_concrete"); s.low = bl("bricks", "stone_bricks", "polished_andesite", "gray_concrete");
        s.post = Buf.bs("stone_bricks"); s.beam = Buf.bs("polished_andesite"); s.accent = Buf.bs("light_gray_concrete");
        s.roofs = mats("deepslate_tiles:deepslate_tile_stairs:deepslate_tile_slab", "stone_bricks", "bricks"); s.trim = Mat.m("polished_andesite"); s.rail = Buf.bs("iron_bars"); s.floorU = Buf.bs("oak_planks"); s.shutter = Buf.blk("spruce_trapdoor");
        s.cloth = blks("red_wool", "white_wool", "blue_wool", "green_wool", "orange_wool"); s.paving = Buf.bs("polished_andesite"); s.paving2 = Buf.bs("stone");
        s.town = new T[]{
            t(FLAT, 1, 2, 1, false, B_ESCAPE, P_BAND, G_SHOP, 0), t(FLAT, 1, 2, 1, false, B_ESCAPE, P_QUOIN, G_USE, 0), t(STEP, 1, 4, 1, false, B_ESCAPE, P_BAND, G_SHOP, 0),
            t(FLAT, 1, 2, 1, false, B_JULIET, P_PANEL, G_USE, 0), t(MONO, 1, 3, 1, false, B_ESCAPE, P_BAND, G_USE, 0), t(FLAT, 1, 2, 1, false, B_ESCAPE, P_PLAIN, G_GATE, 0)};
        s.rural = new T[]{t(GSIDE, 1, 4, 2, false, B_NONE, P_WOOD, G_PLAIN, 90), t(CROSS, 1, 4, 2, false, B_NONE, P_WOOD, G_PLAIN, 90), t(GFRONT, 1, 4, 2, false, B_NONE, P_WOOD, G_PLAIN, 90)};
        // ---- kaldera: Japan/Korea dark tiles, lattice, canals
        s = mk("kaldera"); s.flowers = true;
        s.up = bl("white_concrete", "white_terracotta", "light_gray_concrete", "smooth_sandstone"); s.low = bl("stone_bricks", "polished_andesite", "white_concrete", "spruce_planks");
        s.post = Buf.bs("stripped_dark_oak_log"); s.beam = Buf.bs("dark_oak_log"); s.accent = Buf.bs("dark_oak_planks");
        s.roofs = mats("deepslate_tiles:deepslate_tile_stairs:deepslate_tile_slab", "blackstone", "polished_blackstone_bricks:polished_blackstone_brick_stairs:polished_blackstone_brick_slab"); s.trim = Mat.m("dark_oak_planks");
        s.door = Buf.blk("dark_oak_door"); s.shutter = Buf.blk("dark_oak_trapdoor"); s.rail = Buf.bs("dark_oak_fence"); s.floorU = Buf.bs("spruce_planks"); s.paving = Buf.bs("stone_bricks"); s.paving2 = Buf.bs("polished_andesite");
        s.cloth = blks("white_wool", "red_wool", "blue_wool", "pink_wool");
        s.town = new T[]{
            t(HIP, 2, 4, 1, false, B_WALK, P_LATTICE, G_USE, 20), t(GSIDE, 2, 4, 1, false, B_BOXES, P_LATTICE, G_SHOP, 20), t(FLAT, 1, 2, 1, false, B_WALK, P_PANEL, G_PLAIN, 0),
            t(HIP, 2, 3, 1, true, B_WALK, P_TIMBER, G_USE, 20), t(GFRONT, 2, 4, 1, false, B_BOXES, P_LATTICE, G_USE, 20), t(FLAT, 1, 2, 1, false, B_WALK, P_BAND, G_SHOP, 0)};
        s.rural = new T[]{t(HIP, 2, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 40), t(GSIDE, 2, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 40)};
        // ---- verdant: Colombia/Brazil colonial colors, balconies, tile roofs
        s = mk("verdant"); s.flowers = true; s.vines = true;
        s.up = bl("pink_terracotta", "light_blue_terracotta", "lime_terracotta", "orange_terracotta", "white_terracotta", "cyan_terracotta"); s.low = bl("white_terracotta", "stone_bricks", "smooth_sandstone");
        s.post = Buf.bs("stripped_jungle_log"); s.beam = Buf.bs("jungle_log"); s.accent = Buf.bs("white_concrete");
        s.roofs = mats("bricks", "red_sandstone"); s.trim = Mat.m("jungle_planks"); s.shutter = Buf.blk("jungle_trapdoor"); s.door = Buf.blk("jungle_door"); s.rail = Buf.bs("jungle_fence"); s.floorU = Buf.bs("jungle_planks");
        s.cloth = blks("red_wool", "orange_wool", "green_wool", "blue_wool", "pink_wool"); s.paving = Buf.bs("stone_bricks"); s.paving2 = Buf.bs("terracotta");
        s.town = new T[]{
            t(GSIDE, 2, 3, 1, false, B_WALK, P_PLAIN, G_USE, 30), t(HIP, 2, 3, 1, false, B_WALK, P_BAND, G_ARCADE, 20), t(GSIDE, 2, 3, 1, false, B_BOXES, P_PAINT, G_SHOP, 30),
            t(GFRONT, 2, 4, 1, false, B_JULIET, P_PLAIN, G_USE, 30), t(STEP, 2, 3, 1, false, B_WALK, P_BAND, G_USE, 20), t(CROSS, 2, 3, 1, false, B_BOXES, P_QUOIN, G_USE, 30)};
        s.rural = new T[]{t(HIP, 1, 4, 1, false, B_NONE, P_WOOD, G_PLAIN, 0), t(GFRONT, 1, 4, 1, false, B_NONE, P_WOOD, G_PLAIN, 0)};
        s.stilts = false;
        // ---- ironhaven: Norway/Scotland: granite, slate, painted wharf houses
        s = mk("ironhaven");
        s.up = bl("red_terracotta", "white_terracotta", "terracotta", "light_blue_terracotta", "white_concrete"); s.low = bl("stone_bricks", "cobblestone", "andesite", "mossy_stone_bricks");
        s.post = Buf.bs("stripped_spruce_log"); s.beam = Buf.bs("spruce_log"); s.accent = Buf.bs("spruce_planks");
        s.roofs = mats("deepslate_tiles:deepslate_tile_stairs:deepslate_tile_slab", "nether_bricks", "stone_bricks"); s.trim = Mat.m("spruce_planks"); s.shutter = Buf.blk("spruce_trapdoor"); s.rail = Buf.bs("spruce_fence"); s.floorU = Buf.bs("spruce_planks");
        s.cloth = blks("red_wool", "white_wool", "blue_wool", "gray_wool"); s.paving = Buf.bs("cobblestone"); s.paving2 = Buf.bs("stone_bricks");
        s.town = new T[]{
            t(GFRONT, 1, 6, 1, true, B_BOXES, P_WOOD, G_USE, 40), t(GFRONT, 1, 5, 1, false, B_BOXES, P_TIMBER, G_USE, 40), t(GSIDE, 1, 4, 1, false, B_JULIET, P_QUOIN, G_USE, 50),
            t(CROSS, 1, 5, 1, true, B_BOXES, P_WOOD, G_USE, 40), t(STEP, 1, 5, 1, false, B_BOXES, P_BAND, G_SHOP, 40), t(HIP, 1, 5, 1, false, B_JULIET, P_QUOIN, G_USE, 40)};
        s.rural = new T[]{t(GFRONT, 1, 4, 1, false, B_NONE, P_WOOD, G_PLAIN, 70), t(GSIDE, 1, 3, 1, false, B_NONE, P_WOOD, G_PLAIN, 70)};
        // ---- brinehold: Caribbean pastel wood houses with porches and tin roofs
        s = mk("brinehold"); s.flowers = true; s.stilts = true;
        s.up = bl("light_blue_terracotta", "pink_terracotta", "white_concrete", "lime_terracotta", "orange_terracotta", "cyan_terracotta"); s.low = bl("white_concrete", "oak_planks", "stone_bricks");
        s.post = Buf.bs("stripped_oak_log"); s.beam = Buf.bs("oak_log"); s.accent = Buf.bs("white_concrete");
        s.roofs = mats("waxed_oxidized_cut_copper:waxed_oxidized_cut_copper_stairs:waxed_oxidized_cut_copper_slab", "bricks", "stone_bricks"); s.trim = Mat.m("oak_planks"); s.shutter = Buf.blk("oak_trapdoor"); s.rail = Buf.bs("oak_fence"); s.floorU = Buf.bs("oak_planks");
        s.cloth = blks("red_wool", "orange_wool", "blue_wool", "pink_wool", "lime_wool", "cyan_wool"); s.paving = Buf.bs("oak_planks"); s.paving2 = Buf.bs("spruce_planks");
        s.town = new T[]{
            t(GSIDE, 2, 3, 2, false, B_WALK, P_PLAIN, G_PLAIN, 20), t(HIP, 2, 3, 2, false, B_WALK, P_BAND, G_PLAIN, 20), t(GFRONT, 2, 4, 2, false, B_BOXES, P_PLAIN, G_PLAIN, 20),
            t(GSIDE, 2, 3, 1, false, B_BOXES, P_WOOD, G_SHOP, 20), t(CROSS, 2, 3, 2, false, B_WALK, P_BAND, G_PLAIN, 20), t(MONO, 2, 3, 2, false, B_WALK, P_PLAIN, G_PLAIN, 10)};
        s.rural = s.town;
        // ---- saltmarsh: Mekong stilt houses, bamboo, steep layered roofs
        s = mk("saltmarsh"); s.stilts = true;
        s.up = bl("mangrove_planks", "bamboo_planks", "spruce_planks", "jungle_planks"); s.low = bl("mangrove_planks", "bamboo_planks", "spruce_planks");
        s.post = Buf.bs("stripped_mangrove_log"); s.beam = Buf.bs("mangrove_log"); s.accent = Buf.bs("stripped_bamboo_block");
        s.roofs = mats("bamboo_planks", "mangrove_planks", "acacia_planks"); s.trim = Mat.m("mangrove_planks"); s.shutter = Buf.blk("bamboo_trapdoor"); s.rail = Buf.bs("bamboo_fence"); s.floorU = Buf.bs("bamboo_planks"); s.door = Buf.blk("bamboo_door");
        s.cloth = blks("red_wool", "orange_wool", "green_wool", "pink_wool", "white_wool"); s.paving = Buf.bs("spruce_planks"); s.paving2 = Buf.bs("mangrove_planks");
        s.town = new T[]{
            t(GFRONT, 1, 5, 2, false, B_WALK, P_WOOD, G_PLAIN, 10), t(GSIDE, 1, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 10), t(HIP, 1, 5, 2, false, B_BOXES, P_TIMBER, G_PLAIN, 10),
            t(CROSS, 1, 4, 2, false, B_WALK, P_WOOD, G_PLAIN, 10), t(GFRONT, 2, 4, 1, false, B_BOXES, P_WOOD, G_SHOP, 10), t(MONO, 1, 3, 2, false, B_WALK, P_WOOD, G_PLAIN, 0)};
        s.rural = s.town;
        // ---- red_mesa: Sahel mud walls with beam ends, painted patterns, flat roofs
        s = mk("red_mesa"); s.flowers = false;
        s.up = bl("terracotta", "orange_terracotta", "red_terracotta", "white_terracotta", "brown_terracotta"); s.low = bl("terracotta", "orange_terracotta", "mud_bricks", "red_terracotta");
        s.post = Buf.bs("stripped_acacia_log"); s.beam = Buf.bs("stripped_dark_oak_log"); s.accent = Buf.bs("white_terracotta");
        s.roofs = mats("bamboo_planks", "acacia_planks", "terracotta:terracotta:smooth_red_sandstone_slab"); s.trim = Mat.m("mud_bricks"); s.shutter = Buf.blk("acacia_trapdoor"); s.rail = Buf.bs("acacia_fence"); s.floorU = Buf.bs("acacia_planks"); s.floorG = Buf.bs("terracotta"); s.door = Buf.blk("acacia_door");
        s.cloth = blks("red_wool", "orange_wool", "white_wool", "blue_wool", "green_wool"); s.paving = Buf.bs("terracotta"); s.paving2 = Buf.bs("orange_terracotta");
        s.town = new T[]{
            t(FLAT, 1, 2, 1, false, B_NONE, P_PAINT, G_PLAIN, 0), t(FLAT, 1, 2, 1, false, B_BOXES, P_BAND, G_USE, 0), t(FLAT, 1, 2, 1, true, B_JULIET, P_PAINT, G_ARCADE, 0),
            t(STEP, 1, 3, 1, false, B_NONE, P_PAINT, G_USE, 0), t(FLAT, 1, 2, 1, false, B_NONE, P_QUOIN, G_SHOP, 0), t(MONO, 1, 3, 1, false, B_NONE, P_PAINT, G_PLAIN, 0)};
        s.rural = new T[]{t(HIP, 1, 4, 1, false, B_NONE, P_PAINT, G_PLAIN, 0), t(HIP, 1, 3, 1, false, B_NONE, P_PLAIN, G_PLAIN, 0), t(FLAT, 1, 2, 1, false, B_NONE, P_PAINT, G_PLAIN, 0)};
        // ---- dust_reckoning: mud-brick compounds, worn pastel city
        s = mk("dust_reckoning");
        s.up = bl("smooth_sandstone", "sandstone", "white_terracotta", "light_blue_terracotta", "pink_terracotta"); s.low = bl("sandstone", "cut_sandstone", "mud_bricks");
        s.post = Buf.bs("stripped_acacia_log"); s.beam = Buf.bs("stripped_acacia_log"); s.accent = Buf.bs("cut_sandstone");
        s.roofs = mats("sandstone"); s.trim = Mat.m("cut_sandstone", "sandstone_stairs", "cut_sandstone_slab"); s.shutter = Buf.blk("acacia_trapdoor"); s.rail = Buf.bs("acacia_fence"); s.floorU = Buf.bs("acacia_planks"); s.door = Buf.blk("acacia_door");
        s.cloth = blks("red_wool", "orange_wool", "white_wool", "blue_wool"); s.paving = Buf.bs("cut_sandstone"); s.paving2 = Buf.bs("sandstone");
        s.town = new T[]{t(FLAT, 1, 2, 1, false, B_NONE, P_QUOIN, G_USE, 0), t(FLAT, 1, 2, 1, false, B_JULIET, P_BAND, G_USE, 0), t(STEP, 1, 3, 1, false, B_NONE, P_PLAIN, G_USE, 0), t(FLAT, 1, 2, 1, true, B_NONE, P_PAINT, G_SHOP, 0)};
        s.rural = s.town;
        // ---- spawn: neutral trade town, picture 3 and 9: brick, white, yellow, gray with different roofs
        s = mk("spawn"); s.flowers = true;
        s.up = bl("bricks", "white_terracotta", "smooth_sandstone", "light_gray_concrete", "orange_terracotta", "light_blue_terracotta", "terracotta"); s.low = bl("stone_bricks", "polished_andesite", "bricks", "gray_concrete");
        s.post = Buf.bs("polished_andesite"); s.beam = Buf.bs("dark_oak_log"); s.accent = Buf.bs("white_concrete");
        s.roofs = mats("bricks", "deepslate_tiles:deepslate_tile_stairs:deepslate_tile_slab", "red_sandstone", "stone_bricks"); s.trim = Mat.m("polished_andesite"); s.rail = Buf.bs("iron_bars"); s.floorU = Buf.bs("birch_planks");
        s.cloth = blks("red_wool", "white_wool", "blue_wool", "green_wool", "orange_wool", "cyan_wool", "pink_wool");
        s.town = new T[]{
            t(HIP, 1, 4, 1, false, B_JULIET, P_BAND, G_ARCADE, 40), t(GSIDE, 1, 4, 1, false, B_BOXES, P_QUOIN, G_USE, 40), t(STEP, 1, 4, 1, false, B_JULIET, P_BAND, G_SHOP, 30),
            t(FLAT, 1, 2, 1, false, B_JULIET, P_PANEL, G_SHOP, 0), t(CROSS, 1, 4, 1, false, B_BOXES, P_PLAIN, G_USE, 40), t(GFRONT, 1, 5, 1, true, B_BOXES, P_TIMBER, G_USE, 40), t(FLAT, 1, 2, 1, false, B_ESCAPE, P_BAND, G_USE, 0)};
        s.rural = s.town;
    }
}
