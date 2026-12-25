/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

public final class Machines {
    private Machines() {}

    // ---- components ----
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> GRADE =
            Reg.COMPONENTS.registerComponentType("grade", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> INSPECTED =
            Reg.COMPONENTS.registerComponentType("inspected", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    // ---- shared block properties for machines ----
    public static BlockBehaviour.Properties machineProps() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4f, 12f).sound(SoundType.METAL)
                .noOcclusion().pushReaction(PushReaction.BLOCK).isViewBlocking((s, l, p) -> false)
                .isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false);
    }

    public static final DeferredBlock<MachinePartBlock> PART_BLOCK = Reg.BLOCKS.register("machine_part", () -> new MachinePartBlock(machineProps().noLootTable()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MachinePartBlockEntity>> PART_BE =
            Reg.BLOCK_ENTITIES.register("machine_part", () -> BlockEntityType.Builder.of(MachinePartBlockEntity::new, PART_BLOCK.get()).build(null));

    /** Production machines (lathes, mills, laser, assembly bay, quality lab). */
    public static final Map<MachineType, DeferredBlock<ProductionMachineBlock>> PRODUCTION = new EnumMap<>(MachineType.class);
    public static final Map<MachineType, DeferredItem<MultiblockItem>> MACHINE_ITEMS = new EnumMap<>(MachineType.class);
    static {
        for (MachineType t : net.indcomplex.machine.brand.Brands.withNew(new MachineType[]{MachineType.MANUAL_LATHE, MachineType.CNC_LATHE, MachineType.MANUAL_MILL,
                MachineType.CNC_MILL, MachineType.FIVE_AXIS_MILL, MachineType.LASER_CUTTER, MachineType.ASSEMBLY_BAY, MachineType.QUALITY_LAB,
                MachineType.BAR_FED_LATHE, MachineType.HMC, MachineType.LASER_CELL, MachineType.ROBOTIC_LINE,
                MachineType.LAYUP_CELL, MachineType.AUTOCLAVE,
                MachineType.DESKTOP_PRINTER, MachineType.PRINT_FARM, MachineType.LARGE_PRINTER, MachineType.METAL_PRINTER})) {
            DeferredBlock<ProductionMachineBlock> b = Reg.BLOCKS.register(t.id, () -> new ProductionMachineBlock(t, machineProps()));
            PRODUCTION.put(t, b);
            MACHINE_ITEMS.put(t, Reg.item(t.id, p -> new MultiblockItem(b.get(), p), Reg.Tab.MACHINES));
        }
    }

    /** Register a multi-block controller from another module (launcher, launch pad...). */
    public static <B extends MultiblockControllerBlock> DeferredBlock<B> registerMultiblock(MachineType t, Function<BlockBehaviour.Properties, B> f, Reg.Tab tab) {
        DeferredBlock<B> b = Reg.BLOCKS.register(t.id, () -> f.apply(machineProps()));
        Reg.item(t.id, p -> new MultiblockItem(b.get(), p), tab);
        return b;
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ProductionMachineBlockEntity>> PRODUCTION_BE =
            Reg.BLOCK_ENTITIES.register("production_machine", () -> BlockEntityType.Builder.of(ProductionMachineBlockEntity::new,
                    PRODUCTION.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    public static final DeferredHolder<MenuType<?>, MenuType<MachineMenu>> MACHINE_MENU =
            Reg.MENUS.register("machine", () -> IMenuTypeExtension.create(MachineMenu::new));

    // ---- tooling ----
    public static final DeferredItem<MachineItems.InsertItem> CARBIDE_INSERT = Reg.item("carbide_insert", p -> new MachineItems.InsertItem(1, p.durability(40)), Reg.Tab.MACHINES);
    public static final DeferredItem<MachineItems.InsertItem> CERAMIC_INSERT = Reg.item("ceramic_insert", p -> new MachineItems.InsertItem(2, p.durability(60)), Reg.Tab.MACHINES);
    public static final DeferredItem<MachineItems.InsertItem> CBN_INSERT = Reg.item("cbn_insert", p -> new MachineItems.InsertItem(3, p.durability(90)), Reg.Tab.MACHINES);
    public static final Map<MachineItems.Upgrade, DeferredItem<MachineItems.UpgradeItem>> UPGRADES = new EnumMap<>(MachineItems.Upgrade.class);
    static {
        String[] ids = {"spindle_upgrade_1", "spindle_upgrade_2", "spindle_upgrade_3", "coolant_system", "automation_module", "precision_kit",
                "precision_vise", "lathe_chuck", "collet_set", "end_mill_set"};
        for (MachineItems.Upgrade u : MachineItems.Upgrade.values())
            UPGRADES.put(u, Reg.item(ids[u.ordinal()], p -> new MachineItems.UpgradeItem(u, u == MachineItems.Upgrade.END_MILL ? p.durability(200) : p), Reg.Tab.MACHINES));
    }

    /** Price multiplier the market applies for a part's quality. Un-inspected parts sell at 90%. */
    public static float qualityMultiplier(ItemStack stack) {
        Integer g = stack.get(GRADE.get());
        if (g == null || stack.getItem() instanceof net.indcomplex.pharma.MedItem) return 1f;   // medicine: the grade only says a clean room made it, never the price
        if (!Boolean.TRUE.equals(stack.get(INSPECTED.get()))) return 0.9f;
        return g == 0 ? 1.3f : g == 1 ? 1.0f : 0.75f;
    }

    public static void init(IEventBus modBus) {
        Parts.init();
        net.indcomplex.machine.brand.Brands.init();
        ListPaid.init();
        modBus.addListener(Machines::caps);
    }

    private static void caps(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, PRODUCTION_BE.get(), (be, side) -> be.automationHandler());
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, PART_BE.get(), (be, side) -> {
            var c = be.controller();
            if (c == null || be.getLevel() == null) return null;
            return be.getLevel().getBlockEntity(c) instanceof ProductionMachineBlockEntity m ? m.automationHandler() : null;
        });
    }
}
