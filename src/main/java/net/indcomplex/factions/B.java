/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Block palette for the builders (lazy: only touched after registries exist). */
public final class B {
    private B() {}
    static BlockState s(Block b) { return b.defaultBlockState(); }
    public static final BlockState AIR = s(Blocks.AIR), STONE = s(Blocks.STONE), DIRT = s(Blocks.DIRT), GRAVEL = s(Blocks.GRAVEL);
    // concrete
    public static final BlockState CW = s(Blocks.WHITE_CONCRETE), CLG = s(Blocks.LIGHT_GRAY_CONCRETE), CG = s(Blocks.GRAY_CONCRETE),
            CBK = s(Blocks.BLACK_CONCRETE), CY = s(Blocks.YELLOW_CONCRETE), CO = s(Blocks.ORANGE_CONCRETE), CR = s(Blocks.RED_CONCRETE),
            CBL = s(Blocks.BLUE_CONCRETE), CGN = s(Blocks.GREEN_CONCRETE), CBR = s(Blocks.BROWN_CONCRETE), CLB = s(Blocks.LIGHT_BLUE_CONCRETE),
            CCY = s(Blocks.CYAN_CONCRETE), CLM = s(Blocks.LIME_CONCRETE);
    public static final BlockState SMOOTH = s(Blocks.SMOOTH_STONE), STONE_BR = s(Blocks.STONE_BRICKS), STONE_BR_C = s(Blocks.CRACKED_STONE_BRICKS),
            STONE_BR_M = s(Blocks.MOSSY_STONE_BRICKS), AND_P = s(Blocks.POLISHED_ANDESITE), ANDESITE = s(Blocks.ANDESITE),
            DIO_P = s(Blocks.POLISHED_DIORITE), DEEP_P = s(Blocks.POLISHED_DEEPSLATE), DEEP_T = s(Blocks.DEEPSLATE_TILES), DEEP_BR = s(Blocks.DEEPSLATE_BRICKS),
            DEEP_C = s(Blocks.CHISELED_DEEPSLATE), BS_P = s(Blocks.POLISHED_BLACKSTONE), BS_BR = s(Blocks.POLISHED_BLACKSTONE_BRICKS),
            BS = s(Blocks.BLACKSTONE), BRICKS = s(Blocks.BRICKS), QUARTZ = s(Blocks.QUARTZ_BLOCK), QUARTZ_PIL = s(Blocks.QUARTZ_PILLAR),
            QUARTZ_BR = s(Blocks.QUARTZ_BRICKS), SMOOTH_QUARTZ = s(Blocks.SMOOTH_QUARTZ), BASALT = s(Blocks.SMOOTH_BASALT), PBASALT = s(Blocks.POLISHED_BASALT),
            TUFF_BR = s(Blocks.TUFF_BRICKS), COBBLE = s(Blocks.COBBLESTONE), SANDSTONE = s(Blocks.SMOOTH_SANDSTONE), CUT_SAND = s(Blocks.CUT_SANDSTONE);
    public static final BlockState IRON = s(Blocks.IRON_BLOCK), IRON_BARS = s(Blocks.IRON_BARS), CHAIN = s(Blocks.CHAIN), COAL = s(Blocks.COAL_BLOCK),
            RAW_IRON = s(Blocks.RAW_IRON_BLOCK), RAW_COPPER = s(Blocks.RAW_COPPER_BLOCK), COPPER = s(Blocks.COPPER_BLOCK), CUT_COPPER = s(Blocks.CUT_COPPER),
            EXP_CUT = s(Blocks.EXPOSED_CUT_COPPER), WEA_CUT = s(Blocks.WEATHERED_CUT_COPPER), OXI_CUT = s(Blocks.OXIDIZED_CUT_COPPER),
            WEA_COPPER = s(Blocks.WEATHERED_COPPER), OXI_COPPER = s(Blocks.OXIDIZED_COPPER), EXP_COPPER = s(Blocks.EXPOSED_COPPER),
            GOLD = s(Blocks.GOLD_BLOCK), REDSTONE = s(Blocks.REDSTONE_BLOCK), LAPIS = s(Blocks.LAPIS_BLOCK);
    public static final BlockState GLASS = s(Blocks.GLASS), GLASS_PANE = s(Blocks.GLASS_PANE), TINTED = s(Blocks.TINTED_GLASS),
            GRAY_GLASS = s(Blocks.GRAY_STAINED_GLASS), GRAY_PANE = s(Blocks.GRAY_STAINED_GLASS_PANE), LB_PANE = s(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE),
            LB_GLASS = s(Blocks.LIGHT_BLUE_STAINED_GLASS), ORANGE_GLASS = s(Blocks.ORANGE_STAINED_GLASS), BLACK_PANE = s(Blocks.BLACK_STAINED_GLASS_PANE),
            RED_GLASS = s(Blocks.RED_STAINED_GLASS), ORANGE_PANE = s(Blocks.ORANGE_STAINED_GLASS_PANE);
    public static final BlockState LAVA = s(Blocks.LAVA), WATER = s(Blocks.WATER), MAGMA = s(Blocks.MAGMA_BLOCK), SEA_LANTERN = s(Blocks.SEA_LANTERN),
            SHROOM = s(Blocks.SHROOMLIGHT), GLOWSTONE = s(Blocks.GLOWSTONE), LANTERN = s(Blocks.LANTERN), SOUL_LANTERN = s(Blocks.SOUL_LANTERN),
            REDSTONE_LAMP = s(Blocks.REDSTONE_LAMP).setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true),
            OCHRE = s(Blocks.OCHRE_FROGLIGHT), VERDANT = s(Blocks.VERDANT_FROGLIGHT), PEARL = s(Blocks.PEARLESCENT_FROGLIGHT),
            CAMPFIRE = s(Blocks.CAMPFIRE).setValue(net.minecraft.world.level.block.CampfireBlock.SIGNAL_FIRE, true),
            CAULDRON = s(Blocks.CAULDRON), LAVA_CAULDRON = s(Blocks.LAVA_CAULDRON), BARREL = s(Blocks.BARREL);
    public static final BlockState OAK_PLANKS = s(Blocks.OAK_PLANKS), SPRUCE_PLANKS = s(Blocks.SPRUCE_PLANKS), DARK_PLANKS = s(Blocks.DARK_OAK_PLANKS),
            OAK_LOG = s(Blocks.OAK_LOG), SPRUCE_LOG = s(Blocks.SPRUCE_LOG), DARK_LOG = s(Blocks.DARK_OAK_LOG), STRIPPED_DARK = s(Blocks.STRIPPED_DARK_OAK_LOG),
            OAK_FENCE = s(Blocks.OAK_FENCE), DARK_FENCE = s(Blocks.DARK_OAK_FENCE), SPRUCE_FENCE = s(Blocks.SPRUCE_FENCE), NETHER_FENCE = s(Blocks.NETHER_BRICK_FENCE),
            STONE_WALL = s(Blocks.STONE_BRICK_WALL), AND_WALL = s(Blocks.ANDESITE_WALL), DEEP_WALL = s(Blocks.DEEPSLATE_BRICK_WALL), COBBLE_WALL = s(Blocks.COBBLESTONE_WALL),
            BS_WALL = s(Blocks.POLISHED_BLACKSTONE_BRICK_WALL), BRICK_WALL = s(Blocks.BRICK_WALL),
            GRASS = s(Blocks.GRASS_BLOCK), PATH = s(Blocks.DIRT_PATH), PODZOL = s(Blocks.PODZOL), COARSE = s(Blocks.COARSE_DIRT), MUD_BR = s(Blocks.MUD_BRICKS),
            PACKED_MUD = s(Blocks.PACKED_MUD), HAY = s(Blocks.HAY_BLOCK), RAIL = s(Blocks.RAIL), SAND = s(Blocks.SAND), RED_SAND = s(Blocks.RED_SAND),
            TERRACOTTA = s(Blocks.TERRACOTTA), RED_TERRA = s(Blocks.RED_TERRACOTTA), ORANGE_TERRA = s(Blocks.ORANGE_TERRACOTTA), BROWN_TERRA = s(Blocks.BROWN_TERRACOTTA),
            GREEN_TERRA = s(Blocks.GREEN_TERRACOTTA), GRAY_TERRA = s(Blocks.GRAY_TERRACOTTA), BLACK_TERRA = s(Blocks.BLACK_TERRACOTTA), LGRAY_TERRA = s(Blocks.LIGHT_GRAY_TERRACOTTA),
            WHITE_TERRA = s(Blocks.WHITE_TERRACOTTA), YELLOW_TERRA = s(Blocks.YELLOW_TERRACOTTA), CYAN_TERRA = s(Blocks.CYAN_TERRACOTTA),
            GREEN_WOOL = s(Blocks.GREEN_WOOL), OLIVE_WOOL = s(Blocks.GREEN_WOOL), RED_WOOL = s(Blocks.RED_WOOL), WHITE_WOOL = s(Blocks.WHITE_WOOL),
            BLUE_WOOL = s(Blocks.BLUE_WOOL), YELLOW_WOOL = s(Blocks.YELLOW_WOOL), ORANGE_WOOL = s(Blocks.ORANGE_WOOL), BLACK_WOOL = s(Blocks.BLACK_WOOL),
            GRAY_WOOL = s(Blocks.GRAY_WOOL), BROWN_WOOL = s(Blocks.BROWN_WOOL), LIME_WOOL = s(Blocks.LIME_WOOL), CYAN_WOOL = s(Blocks.CYAN_WOOL);
    public static final BlockState PISTON = s(Blocks.PISTON), HOPPER = s(Blocks.HOPPER), GRINDSTONE = s(Blocks.GRINDSTONE), ANVIL = s(Blocks.ANVIL),
            BLAST_FURNACE = s(Blocks.BLAST_FURNACE), FURNACE = s(Blocks.FURNACE), SMITHING = s(Blocks.SMITHING_TABLE), OBSERVER = s(Blocks.OBSERVER),
            DISPENSER = s(Blocks.DISPENSER), LODESTONE = s(Blocks.LODESTONE), LIGHTNING_ROD = s(Blocks.LIGHTNING_ROD), BEACON = s(Blocks.BEACON),
            IRON_TRAP = s(Blocks.IRON_TRAPDOOR), END_ROD = s(Blocks.END_ROD), CRAFTING = s(Blocks.CRAFTING_TABLE), LECTERN = s(Blocks.LECTERN),
            TARGET = s(Blocks.TARGET), NOTE = s(Blocks.NOTE_BLOCK), JUKEBOX = s(Blocks.JUKEBOX), CHEST = s(Blocks.CHEST), BOOKSHELF = s(Blocks.BOOKSHELF),
            COMPARATOR = s(Blocks.COMPARATOR), REPEATER = s(Blocks.REPEATER), CAKE = s(Blocks.CAKE), VAULT = s(Blocks.IRON_DOOR);

    // mod blocks
    public static BlockState metal(Metal m) { return Materials.BLOCK.get(m).get().defaultBlockState(); }
    public static BlockState steel() { return metal(Metal.STEEL); }
    public static BlockState alu() { return metal(Metal.ALUMINUM); }
    public static BlockState ti() { return metal(Metal.TITANIUM); }
    public static BlockState inconel() { return metal(Metal.INCONEL); }
    public static BlockState nickel() { return metal(Metal.NICKEL); }
    public static BlockState rawMetal(Metal m) { var h = Materials.RAW_BLOCK.get(m); return h == null ? RAW_IRON : h.get().defaultBlockState(); }

    public static BlockState sign() { return s(Blocks.OAK_WALL_SIGN); }
}
