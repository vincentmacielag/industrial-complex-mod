/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.construct;

final class FortList {
    private FortList() {}
    static final String[] FULL = {"stone_bricks", "cobblestone", "stone", "bricks", "gray_concrete", "light_gray_concrete", "black_concrete", "white_concrete", "iron_block", "sandstone", "smooth_sandstone", "cut_sandstone", "smooth_stone", "spruce_planks", "oak_planks", "dark_oak_planks", "mud_bricks", "deepslate_bricks", "polished_andesite", "terracotta", "mossy_stone_bricks", "red_sandstone", "andesite"};
    static final String[] PILLAR = {"oak_log", "spruce_log", "dark_oak_log", "hay_block"};
    static final String[] SLAB = {"stone_brick_slab", "cobblestone_slab", "sandstone_slab", "smooth_stone_slab", "spruce_slab", "oak_slab", "brick_slab", "mud_brick_slab", "polished_andesite_slab", "smooth_sandstone_slab", "deepslate_brick_slab"};
    static final String[] STAIRS = {"stone_brick_stairs", "cobblestone_stairs", "sandstone_stairs", "spruce_stairs", "oak_stairs", "brick_stairs", "mud_brick_stairs", "smooth_sandstone_stairs", "deepslate_brick_stairs"};
    static final String[] WALL = {"stone_brick_wall", "cobblestone_wall", "sandstone_wall", "brick_wall", "mud_brick_wall", "deepslate_brick_wall", "andesite_wall", "mossy_stone_brick_wall", "red_sandstone_wall"};
    static final String[] FENCE = {"oak_fence", "spruce_fence", "dark_oak_fence", "nether_brick_fence"};
    static final String[] GATE = {"oak_fence_gate", "spruce_fence_gate", "dark_oak_fence_gate"};
    static final String[] BARS = {"iron_bars"};
    static final String[] CHAIN = {"chain"};
    static final java.util.Map<String, Integer> PRICE = java.util.Map.ofEntries(java.util.Map.entry("full", 10), java.util.Map.entry("pillar", 10), java.util.Map.entry("slab", 6), java.util.Map.entry("stairs", 12), java.util.Map.entry("wall", 14), java.util.Map.entry("fence", 10), java.util.Map.entry("gate", 40), java.util.Map.entry("bars", 12), java.util.Map.entry("chain", 8));
}
