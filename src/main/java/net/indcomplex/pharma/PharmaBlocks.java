/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.pharma;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class PharmaBlocks {
    private PharmaBlocks() {}
    private static Properties locked(SoundType s) { return Properties.of().strength(-1f, 3600000f).sound(s).noOcclusion().noLootTable(); }
    private static Properties desk() { return Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable(); }

    public static final DeferredBlock<ShopBlock> COUNTER = Reg.BLOCKS.register("pharmacy_counter", () -> new ShopBlock(desk(), 0));
    public static final DeferredBlock<ShopBlock> DESK = Reg.BLOCKS.register("pharma_desk", () -> new ShopBlock(desk(), 1));
    public static final DeferredBlock<ShopBlock> DEALER = Reg.BLOCKS.register("street_dealer", () -> new ShopBlock(desk(), 2));
    public static final DeferredBlock<CabinetBlock> CABINET = Reg.BLOCKS.register("drug_cabinet", () -> new CabinetBlock(locked(SoundType.METAL), CabinetBlock.Kind.DRUG));
    public static final DeferredBlock<CabinetBlock> FRIDGE = Reg.BLOCKS.register("lab_fridge", () -> new CabinetBlock(locked(SoundType.NETHERITE_BLOCK), CabinetBlock.Kind.FRIDGE));
    public static final DeferredBlock<CabinetBlock> SAFE = Reg.BLOCKS.register("data_safe", () -> new CabinetBlock(locked(SoundType.NETHERITE_BLOCK), CabinetBlock.Kind.SAFE));
    public static final DeferredBlock<CabinetBlock> TILL = Reg.BLOCKS.register("pharma_till", () -> new CabinetBlock(locked(SoundType.METAL), CabinetBlock.Kind.TILL));

    static void items() {
        Reg.item("pharmacy_counter", p -> new BlockItem(COUNTER.get(), p), Tab.ECONOMY);
        Reg.item("pharma_desk", p -> new BlockItem(DESK.get(), p), Tab.ECONOMY);
        Reg.item("street_dealer", p -> new BlockItem(DEALER.get(), p), Tab.ECONOMY);
        Reg.item("drug_cabinet", p -> new BlockItem(CABINET.get(), p), Tab.ECONOMY);
        Reg.item("lab_fridge", p -> new BlockItem(FRIDGE.get(), p), Tab.ECONOMY);
        Reg.item("data_safe", p -> new BlockItem(SAFE.get(), p), Tab.ECONOMY);
        Reg.item("pharma_till", p -> new BlockItem(TILL.get(), p), Tab.ECONOMY);
    }
}
