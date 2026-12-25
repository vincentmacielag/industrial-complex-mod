/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class HqBlocks {
    private HqBlocks() {}

    public static DeferredBlock<HqDeskBlock> DESK;
    public static DeferredBlock<HqScreenBlock> SCREEN;

    static void register() {
        DESK = Reg.BLOCKS.register("hq_desk", () -> new HqDeskBlock(BlockBehaviour.Properties.of().strength(2.0f).sound(SoundType.METAL).noOcclusion()));
        SCREEN = Reg.BLOCKS.register("hq_wall_screen", () -> new HqScreenBlock(BlockBehaviour.Properties.of().strength(1.5f).sound(SoundType.GLASS).lightLevel(s -> 9)));
        Reg.item("hq_desk", p -> new BlockItem(DESK.get(), p), Reg.Tab.ECONOMY);
        Reg.item("hq_wall_screen", p -> new BlockItem(SCREEN.get(), p), Reg.Tab.ECONOMY);
        Shops.price("indcomplex:hq_desk", 40, Shops.GEAR);
        Shops.price("indcomplex:hq_wall_screen", 8, Shops.GEAR);
    }
}
