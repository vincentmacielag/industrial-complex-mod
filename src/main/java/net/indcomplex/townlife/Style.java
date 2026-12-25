/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Architectural palettes. A Variant is one finished look (walls, trim, roof...) a building picks by hash. */
public final class Style {
    private Style() {}

    /** @param flat flat roof with parapet (desert/mesa/coast). @param lift stilts: floor raised this many blocks. */
    public record Variant(Block wall, Block wall2, Block frame, Block base, Block floor, Block roofStair, Block roofSlab, Block roofFull,
                          Block door, Block planks, Block stairs, Block slab, Block fence, Block trap, boolean flat, int lift, Block pane) {}

    public record Set(String id, Variant[] variants, Block road, Block walk, Block yard, Block lampPost, boolean stilts) {
        public Variant pick(int h) { return variants[Math.floorMod(h, variants.length)]; }
    }

    private static Variant v(Block wall, Block wall2, Block frame, Block base, Block floor, Block roofStair, Block roofSlab, Block roofFull,
                             Block door, Block planks, Block stairs, Block slab, Block fence, Block trap, boolean flat, int lift) {
        return new Variant(wall, wall2, frame, base, floor, roofStair, roofSlab, roofFull, door, planks, stairs, slab, fence, trap, flat, lift, Blocks.GLASS_PANE);
    }

    public static Set TEMPERATE, DESERT, SNOW, COAST, SWAMP, MESA, INDUSTRIAL, JUNGLE, BRINE;

    /** Lazy init (blocks must be registered). */
    public static void init() {
        if (TEMPERATE != null) return;
        TEMPERATE = new Set("temperate", new Variant[]{
                v(Blocks.BRICKS, Blocks.WHITE_TERRACOTTA, Blocks.DARK_OAK_LOG, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_DOOR, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_FENCE, Blocks.SPRUCE_TRAPDOOR, false, 0),
                v(Blocks.WHITE_TERRACOTTA, Blocks.OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_TRAPDOOR, false, 0),
                v(Blocks.OAK_PLANKS, Blocks.STRIPPED_OAK_LOG, Blocks.OAK_LOG, Blocks.COBBLESTONE, Blocks.OAK_PLANKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.OAK_DOOR, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_FENCE, Blocks.OAK_TRAPDOOR, false, 0),
                v(Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.STRIPPED_SPRUCE_LOG, Blocks.STONE_BRICKS, Blocks.BIRCH_PLANKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.BRICKS, Blocks.BIRCH_DOOR, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_FENCE, Blocks.BIRCH_TRAPDOOR, false, 0),
                v(Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_TRAPDOOR, false, 0)},
                Blocks.GRAVEL, Blocks.POLISHED_ANDESITE, Blocks.GRASS_BLOCK, Blocks.OAK_FENCE, false);
        DESERT = new Set("desert", new Variant[]{
                v(Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE_STAIRS, Blocks.SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_TRAPDOOR, true, 0),
                v(Blocks.ORANGE_TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_FENCE, Blocks.JUNGLE_TRAPDOOR, true, 0),
                v(Blocks.CUT_SANDSTONE, Blocks.TERRACOTTA, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE_STAIRS, Blocks.SANDSTONE_SLAB, Blocks.CUT_SANDSTONE, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_TRAPDOOR, true, 0),
                v(Blocks.WHITE_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_FENCE, Blocks.JUNGLE_TRAPDOOR, true, 0)},
                Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SAND, Blocks.ACACIA_FENCE, false);
        SNOW = new Set("snow", new Variant[]{
                v(Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_SPRUCE_LOG, Blocks.SPRUCE_LOG, Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_TRAPDOOR, false, 0),
                v(Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_LOG, Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_TRAPDOOR, false, 0),
                v(Blocks.DARK_OAK_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.DARK_OAK_LOG, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_TRAPDOOR, false, 0)},
                Blocks.GRAVEL, Blocks.SMOOTH_STONE, Blocks.GRASS_BLOCK, Blocks.SPRUCE_FENCE, false);
        COAST = new Set("coast", new Variant[]{
                v(Blocks.WHITE_CONCRETE, Blocks.QUARTZ_BLOCK, Blocks.QUARTZ_PILLAR, Blocks.STONE_BRICKS, Blocks.SMOOTH_QUARTZ, Blocks.DARK_PRISMARINE_STAIRS, Blocks.DARK_PRISMARINE_SLAB, Blocks.DARK_PRISMARINE, Blocks.SPRUCE_DOOR, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_FENCE, Blocks.BIRCH_TRAPDOOR, false, 0),
                v(Blocks.WHITE_TERRACOTTA, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.QUARTZ_PILLAR, Blocks.STONE_BRICKS, Blocks.BIRCH_PLANKS, Blocks.DARK_PRISMARINE_STAIRS, Blocks.DARK_PRISMARINE_SLAB, Blocks.DARK_PRISMARINE, Blocks.BIRCH_DOOR, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_FENCE, Blocks.BIRCH_TRAPDOOR, false, 0),
                v(Blocks.SMOOTH_QUARTZ, Blocks.LIGHT_BLUE_CONCRETE, Blocks.QUARTZ_PILLAR, Blocks.STONE_BRICKS, Blocks.SMOOTH_QUARTZ, Blocks.WARPED_STAIRS, Blocks.WARPED_SLAB, Blocks.WARPED_PLANKS, Blocks.WARPED_DOOR, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_FENCE, Blocks.WARPED_TRAPDOOR, true, 0)},
                Blocks.SMOOTH_STONE, Blocks.QUARTZ_BLOCK, Blocks.SAND, Blocks.BIRCH_FENCE, false);
        SWAMP = new Set("swamp", new Variant[]{
                v(Blocks.MANGROVE_PLANKS, Blocks.STRIPPED_MANGROVE_LOG, Blocks.MANGROVE_LOG, Blocks.MUD_BRICKS, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_DOOR, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_FENCE, Blocks.MANGROVE_TRAPDOOR, false, 2),
                v(Blocks.MUD_BRICKS, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_LOG, Blocks.MUD_BRICKS, Blocks.MANGROVE_PLANKS, Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, Blocks.MUD_BRICKS, Blocks.MANGROVE_DOOR, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_FENCE, Blocks.MANGROVE_TRAPDOOR, false, 2)},
                Blocks.MUD_BRICKS, Blocks.MANGROVE_PLANKS, Blocks.GRASS_BLOCK, Blocks.MANGROVE_FENCE, true);
        BRINE = new Set("brine", new Variant[]{
                v(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.COBBLESTONE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_TRAPDOOR, false, 0),
                v(Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.COBBLESTONE, Blocks.SPRUCE_PLANKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.SPRUCE_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_FENCE, Blocks.SPRUCE_TRAPDOOR, false, 0)},
                Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.GRASS_BLOCK, Blocks.DARK_OAK_FENCE, false);
        MESA = new Set("mesa", new Variant[]{
                v(Blocks.ORANGE_TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.RED_SANDSTONE_STAIRS, Blocks.RED_SANDSTONE_SLAB, Blocks.SMOOTH_RED_SANDSTONE, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_TRAPDOOR, true, 0),
                v(Blocks.TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.RED_SANDSTONE_STAIRS, Blocks.RED_SANDSTONE_SLAB, Blocks.SMOOTH_RED_SANDSTONE, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_FENCE, Blocks.JUNGLE_TRAPDOOR, true, 0),
                v(Blocks.WHITE_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE_STAIRS, Blocks.SMOOTH_RED_SANDSTONE_SLAB, Blocks.SMOOTH_RED_SANDSTONE, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_TRAPDOOR, true, 0),
                v(Blocks.BROWN_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, Blocks.MUD_BRICKS, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.ACACIA_TRAPDOOR, true, 0)},
                Blocks.SMOOTH_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.RED_SAND, Blocks.ACACIA_FENCE, false);
        INDUSTRIAL = new Set("industrial", new Variant[]{
                v(Blocks.BRICKS, Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.IRON_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.IRON_TRAPDOOR, false, 0),
                v(Blocks.GRAY_CONCRETE, Blocks.BRICKS, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.IRON_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_FENCE, Blocks.IRON_TRAPDOOR, true, 0),
                v(Blocks.LIGHT_GRAY_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.IRON_DOOR, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.IRON_TRAPDOOR, true, 0),
                v(Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.GRAY_CONCRETE, Blocks.DEEPSLATE_BRICKS, Blocks.DARK_OAK_PLANKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.BRICKS, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_TRAPDOOR, false, 0)},
                Blocks.GRAY_CONCRETE, Blocks.POLISHED_ANDESITE, Blocks.GRASS_BLOCK, Blocks.IRON_BARS, false);
        JUNGLE = new Set("jungle", new Variant[]{
                v(Blocks.JUNGLE_PLANKS, Blocks.STRIPPED_JUNGLE_LOG, Blocks.JUNGLE_LOG, Blocks.MOSSY_COBBLESTONE, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_FENCE, Blocks.JUNGLE_TRAPDOOR, false, 2),
                v(Blocks.BAMBOO_PLANKS, Blocks.STRIPPED_BAMBOO_BLOCK, Blocks.JUNGLE_LOG, Blocks.MOSSY_STONE_BRICKS, Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_STAIRS, Blocks.BAMBOO_SLAB, Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_DOOR, Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_STAIRS, Blocks.BAMBOO_SLAB, Blocks.BAMBOO_FENCE, Blocks.BAMBOO_TRAPDOOR, false, 2)},
                Blocks.MOSSY_COBBLESTONE, Blocks.JUNGLE_PLANKS, Blocks.GRASS_BLOCK, Blocks.JUNGLE_FENCE, true);
    }

    public static Set forNation(String nation, String biomeStyle) {
        init();
        if (nation != null) switch (nation) {
            case "ostrand", "ironhaven" -> { return INDUSTRIAL; }
            case "valemont" -> { return COAST; }
            case "red_mesa" -> { return MESA; }
            case "verdant" -> { return JUNGLE; }
            case "brinehold" -> { return BRINE; }
            case "saltmarsh" -> { return SWAMP; }
            case "tarnfell" -> { return SNOW; }
            case "kaldera" -> { return INDUSTRIAL; }
            case "sunreach" -> { return DESERT; }
            default -> {}
        }
        return byBiome(biomeStyle);
    }
    public static Set byBiome(String s) {
        init();
        return switch (s == null ? "" : s) { case "desert" -> DESERT; case "snow" -> SNOW; case "coast" -> COAST; case "swamp" -> SWAMP; case "mesa" -> MESA; case "jungle" -> JUNGLE; default -> TEMPERATE; };
    }
}
