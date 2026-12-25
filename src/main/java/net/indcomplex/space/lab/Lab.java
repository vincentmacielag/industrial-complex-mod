/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.moonbase.Moonbase;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 040 moonsci: the Moon lab. Samples, cartridges and power in; Moon Data, oxygen, water, methane, cores and building blocks out. */
public final class Lab {
    private Lab() {}
    public static final String OFF = "The Moon lab is switched off on this server right now.";
    public static boolean on() { return Lanes.on("moonsci") && Moonbase.on(); }

    public static final Map<LabKind, DeferredBlock<LabBlock>> BLOCKS = new EnumMap<>(LabKind.class);
    static {
        for (LabKind k : LabKind.values()) {
            DeferredBlock<LabBlock> b = Reg.BLOCKS.register(k.id, () -> new LabBlock(BlockBehaviour.Properties.of().strength(2.5f, 6f).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> s.getValue(LabBlock.LIT) ? 6 : 0).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK), k));
            BLOCKS.put(k, b);
            Reg.item(k.id, p -> new BlockItem(b.get(), p), Reg.Tab.MACHINES);
        }
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LabBE>> BE = Reg.BLOCK_ENTITIES.register("moon_lab_machine",
            () -> BlockEntityType.Builder.of(LabBE::new, BLOCKS.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    public static final DeferredItem<Item> DATA = Reg.item("moon_data", Reg.Tab.PARTS), CARTRIDGE = Reg.item("data_cartridge", Reg.Tab.PARTS),
            TUBE = Reg.item("core_tube", Reg.Tab.PARTS), WATER = Reg.item("water_canister", Reg.Tab.PARTS), RIG = Reg.item("rover_science_rig", Reg.Tab.MACHINES);

    private static BlockBehaviour.Properties stone() { return BlockBehaviour.Properties.of().strength(2f, 8f).sound(SoundType.STONE).requiresCorrectToolForDrops(); }
    private static <B extends Block> DeferredBlock<B> printed(String id, java.util.function.Supplier<B> make) {
        DeferredBlock<B> b = Reg.BLOCKS.register(id, make);
        Reg.item(id, p -> new BlockItem(b.get(), p), Reg.Tab.PARTS);
        return b;
    }
    public static final DeferredBlock<Block> BRICK = printed("moon_brick", () -> new Block(stone())), TILE = printed("moon_tile", () -> new Block(stone())),
            LAYERS = printed("printed_regolith", () -> new Block(stone()));
    public static final DeferredBlock<SlabBlock> SLAB = printed("moon_brick_slab", () -> new SlabBlock(stone()));
    public static final DeferredBlock<StairBlock> STAIRS = printed("moon_brick_stairs", () -> new StairBlock(BRICK.get().defaultBlockState(), stone()));
    /** what the printer can make, in the order of its button */
    static final List<String> PRINTS = List.of("moon_brick", "moon_tile", "moon_brick_slab", "moon_brick_stairs", "printed_regolith");

    public static final long DATA_PRICE = 250;
    static final double PAYS = 0.8, DATA_PAYS = 0.9;
    /** made on an assembly line */
    static final List<String> MADE = List.of("sample_analyser", "oxygen_extractor", "core_drill_rig", "seismometer_station", "survey_telescope", "regolith_printer", "ice_electrolyser",
            "cryo_freezer", "solar_mast", "rover_science_rig", "data_cartridge", "core_tube");

    public static void init(IEventBus modBus) {
        jobs();
        LabBE.init();
        modBus.addListener((RegisterCapabilitiesEvent e) -> e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BE.get(), (be, side) -> be.pipes));
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Lab::market));
        Checks.add("moonsci", LabCheck::run);
    }

    private static void jobs() {
        Moonbase.job("sample_analyser", 90, Moonbase.mod("display_panel", 1), Moonbase.mod("circuit_board", 3), Moonbase.mod("servo_pack", 1), Moonbase.mod("aluminum_plate", 4), Moonbase.mc("glass", 4));
        Moonbase.job("oxygen_extractor", 90, Moonbase.mod("steel_plate", 6), Moonbase.mod("titanium_plate", 2), Moonbase.mod("circuit_board", 2), Moonbase.mc("copper_ingot", 8));
        Moonbase.job("core_drill_rig", 90, Moonbase.mod("welded_frame", 1), Moonbase.mod("brushless_motor_set", 1), Moonbase.mod("steel_plate", 4), Moonbase.mod("circuit_board", 1));
        Moonbase.job("seismometer_station", 60, Moonbase.mod("solar_cell", 1), Moonbase.mod("circuit_board", 3), Moonbase.mod("battery_pack", 1), Moonbase.mc("gold_ingot", 2));
        Moonbase.job("survey_telescope", 90, Moonbase.mod("servo_pack", 1), Moonbase.mod("aluminum_plate", 4), Moonbase.mc("glass", 6), Moonbase.mc("gold_ingot", 2), Moonbase.mod("circuit_board", 2));
        Moonbase.job("regolith_printer", 90, Moonbase.mod("brushless_motor_set", 1), Moonbase.mod("aluminum_plate", 6), Moonbase.mod("circuit_board", 2), Moonbase.mc("copper_ingot", 4));
        Moonbase.job("ice_electrolyser", 90, Moonbase.mod("titanium_plate", 2), Moonbase.mc("copper_ingot", 6), Moonbase.mc("glass", 4), Moonbase.mod("circuit_board", 2), Moonbase.mod("steel_plate", 2));
        Moonbase.job("cryo_freezer", 60, Moonbase.mod("aluminum_plate", 6), Moonbase.mod("motor_casing", 1), Moonbase.mc("copper_ingot", 4), Moonbase.mod("circuit_board", 1));
        Moonbase.job("solar_mast", 40, Moonbase.mod("solar_cell", 6), Moonbase.mod("battery_pack", 1), Moonbase.mod("aluminum_plate", 2), Moonbase.mod("wiring_harness", 1));
        Moonbase.job("rover_science_rig", 60, Moonbase.mod("servo_pack", 1), Moonbase.mod("circuit_board", 3), Moonbase.mod("aluminum_plate", 2), Moonbase.mc("gold_ingot", 1));
        Moonbase.job("data_cartridge", 8, Moonbase.mod("circuit_board", 1), Moonbase.mod("aluminum_plate", 1));
        Moonbase.job("core_tube", 8, Moonbase.mod("steel_plate", 2));
    }

    private static void market() {
        // "PRODUCT": a category no supplier stocks, so none of it can be bought and sold back
        Shops.price("indcomplex:moon_data", DATA_PRICE, "PRODUCT");
        Shops.price("indcomplex:water_canister", 6, "PRODUCT");
        for (String id : PRINTS) Shops.price("indcomplex:" + id, id.endsWith("slab") ? 1 : 2, "PRODUCT");
        Shops.Factor buy = (id, day) -> !on() || !id.startsWith("indcomplex:") ? 0 : id.equals("indcomplex:moon_data") ? DATA_PAYS
                : MADE.contains(id.substring(11)) || PRINTS.contains(id.substring(11)) || id.equals("indcomplex:water_canister") ? PAYS : 0;
        Shops.BUYERS.merge(Moonbase.BUYER, buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }

    // ------------------------------------------------------------------ samples (registered by space/science, looked up by id)
    /** Moon Data in one sample; 0 = not a sample */
    public static int worth(ItemStack st) {
        if (st.isEmpty()) return 0;
        var id = BuiltInRegistries.ITEM.getKey(st.getItem());
        if (!id.getNamespace().equals(Reg.MODID)) return 0;
        return switch (id.getPath()) { case "meteorite_fragment" -> 4; case "polar_ice_core" -> 3; case "basalt_core", "lunar_sample" -> 2; case "moon_rock", "moon_regolith_sample" -> 1; default -> 0; };
    }
    /** loose rock and dust lie about everywhere, so it takes this many of them for one result */
    public static int needs(ItemStack st) {
        String id = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
        return id.equals("moon_rock") || id.equals("moon_regolith_sample") ? 4 : 1;
    }
    /** 041 moon2: for the long Moon missions */
    public static boolean working(net.minecraft.server.level.ServerLevel lv, String id, int x, int z, int reach, String owner) { return on() && LabBE.working(lv, id, x, z, reach, owner); }
    public static final List<String> SAMPLES = List.of("meteorite_fragment", "polar_ice_core", "basalt_core", "lunar_sample", "moon_rock", "moon_regolith_sample");
    /** the item, or null when this server does not have it */
    public static Item find(String id) { return BuiltInRegistries.ITEM.getOptional(Reg.id(id)).filter(i -> i != net.minecraft.world.item.Items.AIR).orElse(null); }
}
