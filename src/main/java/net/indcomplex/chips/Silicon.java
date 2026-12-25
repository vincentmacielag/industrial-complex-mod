/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.chips;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

public final class Silicon {
    private Silicon() {}

    public static DeferredItem<Item> RAW;
    public static DeferredBlock<Block> ORE, DEEPSLATE_ORE;

    static void init() {
        ORE = ore("silicon_ore", MapColor.STONE, 3f, SoundType.STONE);
        DEEPSLATE_ORE = ore("deepslate_silicon_ore", MapColor.DEEPSLATE, 4.5f, SoundType.DEEPSLATE);
        RAW = Reg.item("raw_silicon", Reg.Tab.MATERIALS);
        Shops.price("indcomplex:raw_silicon", 10, "PART");
        Shops.BUYERS.merge("meridian_motors", (id, d) -> id.equals("indcomplex:raw_silicon") ? 0.8 : 0, (a, b) -> (i, d) -> Math.max(a.of(i, d), b.of(i, d)));
        for (String ore : new String[]{"indcomplex:silicon_ore", "indcomplex:deepslate_silicon_ore"}) Shops.price(ore, 8, "PART");
        Shops.BUYERS.merge("meridian_motors", (id, d) -> id.equals("indcomplex:silicon_ore") || id.equals("indcomplex:deepslate_silicon_ore") ? 0.75 : 0,
                (a, b) -> (i, d) -> Math.max(a.of(i, d), b.of(i, d)));
        Smelters.ALL.add(new SmeltRecipe("raw_silicon_arc", Smelters.Kind.ARC,
                List.of(new SmeltRecipe.In(() -> List.of(RAW.get(), ORE.get().asItem(), DEEPSLATE_ORE.get().asItem()), 3), new SmeltRecipe.In(() -> List.of(Items.COAL), 2)),
                () -> ChipJobs.lookup("metallurgical_silicon"), 2, 400));
    }

    private static DeferredBlock<Block> ore(String id, MapColor color, float hard, SoundType sound) {
        DeferredBlock<Block> b = Reg.BLOCKS.register(id, () -> new DropExperienceBlock(UniformInt.of(0, 2),
                BlockBehaviour.Properties.of().mapColor(color).instrument(NoteBlockInstrument.BASEDRUM)
                        .requiresCorrectToolForDrops().strength(hard, 3f).sound(sound)));
        Reg.addToTab(Reg.Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(b));
        return b;
    }
}
