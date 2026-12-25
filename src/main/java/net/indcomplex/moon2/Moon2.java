/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.moonbase.Moonbase;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

public final class Moon2 {
    private Moon2() {}

    public static boolean on() { return Lanes.on("moon2"); }

    public static DeferredBlock<SiteBlock> PLANT, LAB, CHARGER, FLAG, FOOTPRINT;
    public static DeferredBlock<Block> ICE, SHELL;
    public static DeferredItem<Item> SAMPLE_KIT, SAMPLE, REPORT;

    /** made items and what Atlas pays of their price */
    public static final List<String> MADE = List.of("moon_oxygen_plant", "lunar_lab", "rover_charger", "company_flag", "sample_kit");
    public static final long ICE_PRICE = 5, SAMPLE_PRICE = 100, REPORT_PRICE = 1200;

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(2.5f, 6f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK);
    }
    private static DeferredBlock<SiteBlock> block(String id, SiteBlock.Kind kind, VoxelShape shape, BlockBehaviour.Properties p, boolean item) {
        DeferredBlock<SiteBlock> b = Reg.BLOCKS.register(id, () -> new SiteBlock(p, kind, shape));
        if (item) Reg.item(id, q -> new BlockItem(b.get(), q), Reg.Tab.MACHINES);
        return b;
    }

    public static void init(IEventBus modBus) {
        PLANT = block("moon_oxygen_plant", SiteBlock.Kind.PLANT, Block.box(0, 0, 0, 16, 16, 16), metal(), true);
        LAB = block("lunar_lab", SiteBlock.Kind.LAB, Block.box(0, 0, 1, 16, 15, 15), metal(), true);
        CHARGER = block("rover_charger", SiteBlock.Kind.CHARGER, Block.box(3, 0, 3, 13, 16, 13), metal(), true);
        FLAG = block("company_flag", SiteBlock.Kind.FLAG, Block.box(6, 0, 6, 10, 16, 10), metal().noCollission(), true);
        FOOTPRINT = block("first_footprint", SiteBlock.Kind.FOOTPRINT, Block.box(1, 0, 1, 15, 2, 15),
                BlockBehaviour.Properties.of().strength(-1f, 3_600_000f).noLootTable().noOcclusion().noCollission().pushReaction(PushReaction.BLOCK), false);
        ICE = Reg.BLOCKS.register("lunar_ice", () -> new Block(BlockBehaviour.Properties.of().strength(1.2f).sound(SoundType.GLASS)));
        Reg.item("lunar_ice", q -> new BlockItem(ICE.get(), q), Reg.Tab.PARTS);
        // the solid part of a landed ship: unseen, unbreakable, the ship itself is drawn over it
        SHELL = Reg.BLOCKS.register("moon_ship_shell", () -> new ShellBlock(BlockBehaviour.Properties.of().strength(-1f, 3_600_000f)
                .noLootTable().noOcclusion().pushReaction(PushReaction.BLOCK)));
        SAMPLE_KIT = Reg.item("sample_kit", Reg.Tab.GEAR);
        SAMPLE = Reg.item("lunar_sample", Reg.Tab.PARTS);
        REPORT = Reg.item("sample_report", Reg.Tab.PARTS);

        job("moon_oxygen_plant", 90, "welded_frame", 1, "brushless_motor_set", 1, "circuit_board", 3, "aluminum_plate", 8, "wiring_harness", 2);
        job("lunar_lab", 90, "display_panel", 2, "circuit_board", 4, "aluminum_plate", 6, "connector_set", 3);
        job("rover_charger", 40, "battery_pack", 2, "circuit_board", 1, "steel_plate", 4, "wiring_harness", 2);
        job("company_flag", 10, "aluminum_plate", 1, "minecraft:white_wool", 2);
        job("sample_kit", 30, "steel_plate", 2, "aluminum_plate", 2, "minecraft:glass", 4);

        Moon2Net.init(modBus);
        Visuals.init();
        Guards.init();
        Station.init();
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Moon2::market));
        Checks.add("moon2", Moon2Check::run);
    }

    private static void market() {
        Shops.price("indcomplex:lunar_ice", ICE_PRICE, "PRODUCT");   // a category no supplier stocks: bought ice or samples would feed the plant and lab for money
        Shops.price("indcomplex:lunar_sample", SAMPLE_PRICE, "PRODUCT");
        Shops.price("indcomplex:sample_report", REPORT_PRICE, "PRODUCT");
        Shops.Factor buy = (id, day) -> !on() || !id.startsWith("indcomplex:") ? 0
                : MADE.contains(id.substring(11)) || id.endsWith(":lunar_ice") || id.endsWith(":lunar_sample") ? 0.8
                : id.endsWith(":sample_report") ? 1.0 : 0;
        Shops.BUYERS.merge("atlas_aerospace", buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }

    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id)); }

    private static void job(String id, int seconds, Object... in) {
        java.util.List<Job.Input> ins = new java.util.ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> item(id), 1, MachineType.Kind.ASSEMBLY, 1, List.copyOf(ins), seconds * 20, null, false));
        Sizing.job(id, PartSize.M);
    }
}
