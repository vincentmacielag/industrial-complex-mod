/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

final class NewStyle {
    private NewStyle() {}
    private static BlockState b(Block x) { return x.defaultBlockState(); }
    static K.Style townStyle(String n) {
        return switch (n) {
            case "tarnfell" -> new K.Style(b(Blocks.STONE_BRICKS), b(Blocks.SPRUCE_PLANKS), b(Blocks.COBBLED_DEEPSLATE), b(Blocks.STRIPPED_SPRUCE_LOG), b(Blocks.SPRUCE_PLANKS), b(Blocks.GLASS_PANE),
                    Blocks.COBBLED_DEEPSLATE_STAIRS, b(Blocks.COBBLED_DEEPSLATE), b(Blocks.STONE_BRICKS), 0, b(Blocks.STONE_BRICKS), Blocks.SPRUCE_DOOR, b(Blocks.STONE_BRICKS));
            case "kaldera" -> new K.Style(b(Blocks.SMOOTH_BASALT), b(Blocks.POLISHED_BLACKSTONE_BRICKS), b(Blocks.POLISHED_BLACKSTONE_BRICKS), b(Blocks.BASALT), b(Blocks.POLISHED_BASALT),
                    b(Blocks.ORANGE_STAINED_GLASS_PANE), Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, b(Blocks.POLISHED_BASALT), b(Blocks.SMOOTH_BASALT), 1, b(Blocks.POLISHED_BASALT),
                    Blocks.DARK_OAK_DOOR, b(Blocks.GRAY_CONCRETE));
            default -> new K.Style(b(Blocks.WHITE_CONCRETE), b(Blocks.STONE_BRICKS), b(Blocks.SMOOTH_STONE), b(Blocks.STONE_BRICKS), b(Blocks.SMOOTH_STONE),
                    b(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE), Blocks.STONE_BRICK_STAIRS, b(Blocks.STONE_BRICKS), b(Blocks.WHITE_CONCRETE), 1, b(Blocks.STONE_BRICKS),
                    Blocks.ACACIA_DOOR, b(Blocks.WHITE_CONCRETE));
        };
    }
    static BlockState groundBlock(String n) {
        return switch (n) { case "tarnfell" -> b(Blocks.SNOW_BLOCK); case "kaldera" -> b(Blocks.DEEPSLATE); default -> b(Blocks.GRASS_BLOCK); };
    }
}
