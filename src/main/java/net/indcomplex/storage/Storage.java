/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import net.indcomplex.core.Reg;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class Storage {
    private Storage() {}

    public static final List<DeferredBlock<? extends StorageBlock>> ALL = new ArrayList<>();
    public static final DeferredBlock<StorageBlock> WALL_SHELF = block("wall_shelf", p -> new StorageBlock.One(p, 18, 8), 60);
    public static final DeferredBlock<StorageBlock> TOOL_CABINET = block("tool_cabinet", p -> new StorageBlock.Cabinet(p, 72, 1), 450);
    public static final DeferredBlock<StorageBlock> STEEL_SHELVING = block("steel_shelving", p -> new StorageBlock.Shelving(p, 108, 3), 500);
    public static final DeferredBlock<StorageBlock> BAR_STOCK_RACK = block("bar_stock_rack", p -> new StorageBlock.BarRack(p, 108, 2), 600);
    public static final DeferredBlock<StorageBlock> WORKBENCH = block("storage_workbench", p -> new StorageBlock.Workbench(p, 54, 0), 550);
    public static final DeferredBlock<StorageBlock> PALLET_RACK = block("pallet_rack", p -> new StorageBlock.PalletRack(p, 216, 1), 1500);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StorageBE>> BE = Reg.BLOCK_ENTITIES.register("storage",
            () -> BlockEntityType.Builder.of(StorageBE::new, ALL.stream().map(DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<StorageMenu>> MENU =
            Reg.MENUS.register("storage", () -> IMenuTypeExtension.create(StorageMenu::new));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ExportDockBE>> DOCK_BE = Reg.BLOCK_ENTITIES.register("export_dock",
            () -> BlockEntityType.Builder.of(ExportDockBE::new, net.indcomplex.economy.Economy.EXPORT_DOCK.get()).build(null));

    private static DeferredBlock<StorageBlock> block(String name, Function<BlockBehaviour.Properties, StorageBlock> f, long price) {
        DeferredBlock<StorageBlock> b = Reg.BLOCKS.register(name, () -> f.apply(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                .strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)));
        Reg.item(name, p -> new StorageItem(b.get(), p), Reg.Tab.MACHINES);
        ALL.add(b);
        net.indcomplex.core.Shops.price("indcomplex:" + name, price, "BOUGHT");
        return b;
    }

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterCapabilitiesEvent e) -> {
            for (var b : ALL) e.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, be, side) -> StorageBlock.handlerAt(level, pos, state), b.get());
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, DOCK_BE.get(), (be, side) -> be.handler());
        });
        NeoForge.EVENT_BUS.addListener(StorageTest::commands);
    }
}
