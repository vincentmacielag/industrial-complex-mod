/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metals;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineType;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.function.Supplier;

public final class Metals {
    private Metals() {}

    public static final DeferredBlock<Block> CHROMITE_ORE = ore("chromite_ore", MapColor.STONE, 4.0f, SoundType.STONE);
    public static final DeferredBlock<Block> DEEPSLATE_CHROMITE_ORE = ore("deepslate_chromite_ore", MapColor.DEEPSLATE, 5.5f, SoundType.DEEPSLATE);
    public static final DeferredBlock<Block> RED_BAUXITE = Reg.BLOCKS.register("red_bauxite", () -> new DropExperienceBlock(UniformInt.of(0, 1),
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_RED).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(2.0f, 2.0f)));
    public static final DeferredBlock<Block> RAW_CHROMITE_BLOCK = Reg.BLOCKS.registerSimpleBlock("raw_chromite_block",
            BlockBehaviour.Properties.of().mapColor(MapColor.RAW_IRON).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(5f, 6f));
    public static final DeferredItem<Item> RAW_CHROMITE = Reg.item("raw_chromite", Tab.MATERIALS);
    public static final DeferredItem<Item> CHROMIUM_INGOT = Reg.item("chromium_ingot", Tab.MATERIALS);

    private static DeferredBlock<Block> ore(String id, MapColor c, float hard, SoundType snd) {
        return Reg.BLOCKS.register(id, () -> new DropExperienceBlock(UniformInt.of(1, 3),
                BlockBehaviour.Properties.of().mapColor(c).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(hard, 3f).sound(snd)));
    }

    public static final DeferredBlock<SmelterBlock> CRUCIBLE = Machines.registerMultiblock(MachineType.CRUCIBLE, p -> new SmelterBlock(Smelters.Kind.CRUCIBLE, p), Tab.MACHINES);
    public static final DeferredBlock<SmelterBlock> ARC = Machines.registerMultiblock(MachineType.ARC_FURNACE, p -> new SmelterBlock(Smelters.Kind.ARC, p), Tab.MACHINES);
    public static final DeferredBlock<SmelterBlock> VACUUM = Machines.registerMultiblock(MachineType.VACUUM_FURNACE, p -> new SmelterBlock(Smelters.Kind.VACUUM, p), Tab.MACHINES);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmelterBlockEntity>> SMELTER_BE =
            Reg.BLOCK_ENTITIES.register("smelter", () -> BlockEntityType.Builder.of(SmelterBlockEntity::new, CRUCIBLE.get(), ARC.get(), VACUUM.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<SmelterMenu>> MENU =
            Reg.MENUS.register("smelter", () -> IMenuTypeExtension.create(SmelterMenu::new));

    // ---- lazy item suppliers for the recipe table ----
    static Supplier<Item> steel() { return () -> Materials.INGOT.get(Metal.STEEL).get(); }
    static Supplier<Item> steelBlock() { return () -> Materials.BLOCK.get(Metal.STEEL).get().asItem(); }
    static Supplier<Item> aluminum() { return () -> Materials.INGOT.get(Metal.ALUMINUM).get(); }
    static Supplier<Item> nickel() { return () -> Materials.INGOT.get(Metal.NICKEL).get(); }
    static Supplier<Item> titanium() { return () -> Materials.INGOT.get(Metal.TITANIUM).get(); }
    static Supplier<Item> inconel() { return () -> Materials.INGOT.get(Metal.INCONEL).get(); }
    static Supplier<Item> chromium() { return CHROMIUM_INGOT::get; }
    static Supplier<Item> rawAl() { return () -> Materials.RAW.get(Metal.ALUMINUM).get(); }
    static Supplier<Item> oreAl() { return () -> Materials.ORE.get(Metal.ALUMINUM).get().asItem(); }
    static Supplier<Item> deepAl() { return () -> Materials.DEEPSLATE_ORE.get(Metal.ALUMINUM).get().asItem(); }
    static Supplier<Item> redAl() { return () -> RED_BAUXITE.get().asItem(); }
    static Supplier<Item> rawNi() { return () -> Materials.RAW.get(Metal.NICKEL).get(); }
    static Supplier<Item> oreNi() { return () -> Materials.ORE.get(Metal.NICKEL).get().asItem(); }
    static Supplier<Item> deepNi() { return () -> Materials.DEEPSLATE_ORE.get(Metal.NICKEL).get().asItem(); }
    static Supplier<Item> rawTi() { return () -> Materials.RAW.get(Metal.TITANIUM).get(); }
    static Supplier<Item> oreTi() { return () -> Materials.ORE.get(Metal.TITANIUM).get().asItem(); }
    static Supplier<Item> deepTi() { return () -> Materials.DEEPSLATE_ORE.get(Metal.TITANIUM).get().asItem(); }
    static Supplier<Item> rawCr() { return RAW_CHROMITE::get; }
    static Supplier<Item> oreCr() { return () -> CHROMITE_ORE.get().asItem(); }
    static Supplier<Item> deepCr() { return () -> DEEPSLATE_CHROMITE_ORE.get().asItem(); }

    public static void init(IEventBus modBus) {
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(CHROMITE_ORE));
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(DEEPSLATE_CHROMITE_ORE));
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(RED_BAUXITE));
        Reg.addToTab(Tab.MATERIALS, Reg.ITEMS.registerSimpleBlockItem(RAW_CHROMITE_BLOCK));
        Smelters.init();
        modBus.addListener(Metals::caps);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MetalsDev::register);
        // market prices (dealer prices of the machines come from MachineType.price)
        for (Smelters.Kind k : Smelters.Kind.values()) Shops.price("indcomplex:" + k.id, k.price, "MACHINE");
        Shops.price("indcomplex:raw_chromite", 20, "METAL");
        Shops.price("indcomplex:chromite_ore", 24, "METAL");
        Shops.price("indcomplex:deepslate_chromite_ore", 24, "METAL");
        Shops.price("indcomplex:raw_chromite_block", 180, "METAL");
        Shops.price("indcomplex:chromium_ingot", 32, "METAL");
        Shops.price("indcomplex:red_bauxite", 5, "METAL");
    }

    private static void caps(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SMELTER_BE.get(), (be, side) -> be.handler());
        // the invisible filler cells hand their controller's smelter to hoppers and conveyors (the production machines' own provider returns null for these)
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, Machines.PART_BE.get(), (be, side) -> {
            BlockPos c = be.controller();
            if (c == null || be.getLevel() == null) return null;
            return be.getLevel().getBlockEntity(c) instanceof SmelterBlockEntity m ? m.handler() : null;
        });
    }
}
