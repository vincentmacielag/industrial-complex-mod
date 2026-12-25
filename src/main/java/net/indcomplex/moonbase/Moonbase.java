/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.vehicles.VehicleItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class Moonbase {
    private Moonbase() {}

    public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, Reg.id("moon"));
    public static final String BUYER = "atlas_aerospace";
    public static final double BUYER_PAYS = 0.88;

    public static boolean on() { return Lanes.on("moonbase"); }
    public static final String OFF = "This is switched off on this server right now.";

    // ------------------------------------------------------------------ suit
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> SUIT_MATERIAL = Reg.ARMOR_MATERIALS.register("space_suit", () -> {
        Map<ArmorItem.Type, Integer> def = new EnumMap<>(ArmorItem.Type.class);
        for (ArmorItem.Type t : ArmorItem.Type.values()) def.put(t, t == ArmorItem.Type.CHESTPLATE ? 4 : t == ArmorItem.Type.LEGGINGS ? 3 : 2);
        return new ArmorMaterial(def, 8, SoundEvents.ARMOR_EQUIP_IRON, () -> Ingredient.of(net.minecraft.world.item.Items.WHITE_WOOL),
                List.of(new ArmorMaterial.Layer(Reg.id("space_suit"))), 0f, 0f);
    });
    public static final DeferredItem<ArmorItem> HELMET = armor("space_helmet", ArmorItem.Type.HELMET);
    public static final DeferredItem<ArmorItem> TORSO = armor("space_suit_torso", ArmorItem.Type.CHESTPLATE);
    public static final DeferredItem<ArmorItem> LEGS = armor("space_suit_legs", ArmorItem.Type.LEGGINGS);
    public static final DeferredItem<ArmorItem> BOOTS = armor("space_suit_boots", ArmorItem.Type.BOOTS);

    private static DeferredItem<ArmorItem> armor(String id, ArmorItem.Type type) {
        return Reg.item(id, p -> new ArmorItem(SUIT_MATERIAL, type, p), new Item.Properties().durability(type.getDurability(25)), Reg.Tab.GEAR);
    }

    // ------------------------------------------------------------------ blocks
    /** shell blocks of a base: no item and no drop, they only come from a module */
    private static DeferredBlock<Block> shell(String id, boolean see, int light) {
        return Reg.BLOCKS.register(id, () -> {
            BlockBehaviour.Properties p = BlockBehaviour.Properties.of().strength(4f, 1200f).sound(SoundType.METAL).noLootTable().lightLevel(s -> light)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
            if (see) p.noOcclusion();
            return new Block(p);
        });
    }
    public static final DeferredBlock<Block> HULL = shell("moon_hull", false, 0);
    public static final DeferredBlock<Block> WINDOW = shell("moon_hull_window", true, 0);
    public static final DeferredBlock<Block> LAMP = shell("moon_lamp", false, 14);
    public static final DeferredBlock<Block> SOLAR = shell("moon_solar", false, 0);
    public static final DeferredBlock<Block> PAD = shell("moon_pad", false, 0);
    public static final DeferredBlock<Block> ROBOT = shell("moon_robot", true, 6);
    // 040 moonsci: the parts a module is really made of (which part and which way it faces); HULL, WINDOW, LAMP, SOLAR and PAD stay for old worlds
    public static final DeferredBlock<PartBlock.Shell> SHELL = Reg.BLOCKS.register("moon_shell", () -> new PartBlock.Shell(BlockBehaviour.Properties.of().strength(4f, 1200f)
            .sound(SoundType.METAL).noLootTable().lightLevel(PartBlock.Shell::light).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredBlock<PartBlock.Frame> FRAME = Reg.BLOCKS.register("moon_frame", () -> new PartBlock.Frame(BlockBehaviour.Properties.of().strength(4f, 1200f)
            .sound(SoundType.METAL).noLootTable().noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredBlock<PartBlock.Outfit> OUTFIT = Reg.BLOCKS.register("moon_outfit", () -> new PartBlock.Outfit(BlockBehaviour.Properties.of().strength(2f, 1200f)
            .sound(SoundType.METAL).noLootTable().noOcclusion().lightLevel(PartBlock.Outfit::light).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    // n_visual: room furniture
    public static final DeferredBlock<FittingBlock> FITTING = Reg.BLOCKS.register("moon_fitting", () -> new FittingBlock(
            BlockBehaviour.Properties.of().strength(2f, 1200f).sound(SoundType.METAL).noLootTable().noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** the doorway: you walk through it, the module stays pressurised */
    public static final DeferredBlock<PartBlock.Airlock> AIRLOCK = Reg.BLOCKS.register("moon_airlock", () -> new PartBlock.Airlock(
            BlockBehaviour.Properties.of().strength(4f, 1200f).sound(SoundType.WOOL).noLootTable().noCollission().noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredBlock<ConsoleBlock> CONSOLE = Reg.BLOCKS.register("moon_console", () -> new ConsoleBlock(
            BlockBehaviour.Properties.of().strength(2.5f, 1200f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 7)));
    public static final DeferredItem<BlockItem> CONSOLE_ITEM = Reg.item("moon_console", p -> new BlockItem(CONSOLE.get(), p), Reg.Tab.MACHINES);

    // ------------------------------------------------------------------ products: station module, rover, telescope
    public static final DeferredBlock<StationCoreBlock> STATION_CORE = Reg.BLOCKS.register("moon_station_core", () -> new StationCoreBlock(
            BlockBehaviour.Properties.of().strength(-1f, 3_600_000f).sound(SoundType.METAL).noLootTable().noOcclusion().lightLevel(s -> 9)   // packed up, never broken: breaking it lost the module
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredItem<StationItem> STATION = Reg.item("space_station_module", StationItem::new, new Item.Properties().stacksTo(1), Reg.Tab.MACHINES);
    public static final DeferredBlock<TelescopeBlock> TELESCOPE = Reg.BLOCKS.register("space_telescope", () -> new TelescopeBlock(
            BlockBehaviour.Properties.of().strength(2f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> TELESCOPE_ITEM = Reg.item("space_telescope", p -> new BlockItem(TELESCOPE.get(), p), Reg.Tab.MACHINES);
    public static final DeferredHolder<EntityType<?>, EntityType<Rover>> ROVER = Reg.ENTITIES.register("planetary_rover",
            () -> EntityType.Builder.<Rover>of(Rover::new, MobCategory.MISC).sized(2.0f, 1.6f).clientTrackingRange(16).updateInterval(2).fireImmune().build("planetary_rover"));
    public static final DeferredItem<VehicleItem> ROVER_ITEM = Reg.item("planetary_rover", p -> new VehicleItem(ROVER, p), Reg.Tab.MACHINES);

    // ------------------------------------------------------------------ cargo items
    /** module types in the order "Starter base" and the screen use */
    public static final List<String> KITS = List.of("hab_kit", "power_kit", "pad_kit", "greenhouse_kit", "garage_kit", "lab_kit", "quarters_kit");
    static { for (String id : KITS) Reg.item(id, Reg.Tab.PARTS); }
    public static final DeferredItem<Item> BUILDER = Reg.item("lunar_builder_robot", Reg.Tab.MACHINES);

    public static final List<String> SOLD = List.of("space_helmet", "space_suit_torso", "space_suit_legs", "space_suit_boots", "moon_console",
            "hab_kit", "power_kit", "pad_kit", "greenhouse_kit", "garage_kit", "lab_kit", "quarters_kit", "lunar_builder_robot",
            "space_station_module", "planetary_rover", "space_telescope");

    public static void init(IEventBus modBus) {
        jobs();
        products();
        BaseNet.init(modBus);
        Life.init();
        Base.init();
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Moonbase::market));
        Checks.add("moonbase", MoonbaseCheck::run);
    }

    private static void jobs() {
        job("space_helmet", 30, mod("aluminum_plate", 1), mc("glass", 4), mod("circuit_board", 1));
        job("space_suit_torso", 40, mc("white_wool", 8), mod("titanium_plate", 2), mod("battery_pack", 1), mod("circuit_board", 1));
        job("space_suit_legs", 30, mc("white_wool", 7), mod("titanium_plate", 1), mod("connector_set", 2));
        job("space_suit_boots", 20, mc("white_wool", 4), mod("titanium_plate", 1));
        job("moon_console", 30, mod("display_panel", 2), mod("control_deck", 1), mod("circuit_board", 2), mod("aluminum_plate", 4));
        job("hab_kit", 60, mod("aluminum_plate", 8), mod("steel_plate", 4), mod("connector_set", 4), mc("glass", 8), mod("circuit_board", 2), mod("wiring_harness", 2));
        job("power_kit", 60, mod("solar_cell", 12), mod("battery_pack", 4), mod("aluminum_plate", 4), mod("circuit_board", 1), mod("wiring_harness", 2));
        job("pad_kit", 60, mod("steel_plate", 8), mod("titanium_plate", 4), mod("circuit_board", 2), mod("wiring_harness", 2));
        job("greenhouse_kit", 60, mod("aluminum_plate", 6), mc("glass", 8), mod("connector_set", 4), mod("motor_casing", 2), mod("wiring_harness", 2));
        job("garage_kit", 60, mod("steel_plate", 6), mod("aluminum_plate", 6), mod("circuit_board", 1), mod("wiring_harness", 2));
        job("lab_kit", 60, mod("aluminum_plate", 8), mod("steel_plate", 4), mod("connector_set", 4), mc("glass", 8), mod("display_panel", 2), mod("circuit_board", 4), mod("wiring_harness", 2));
        job("quarters_kit", 60, mod("aluminum_plate", 8), mod("steel_plate", 4), mod("connector_set", 4), mc("glass", 6), mc("white_wool", 12), mod("circuit_board", 1), mod("wiring_harness", 2));
        job("lunar_builder_robot", 90, mod("welded_frame", 1), mod("brushless_motor_set", 2), mod("circuit_board", 4), mod("servo_pack", 2),
                mod("battery_pack", 2), mod("wiring_harness", 2));
    }

    private static void products() {
        job("space_station_module", 180, mod("welded_hull_section", 6), mod("titanium_plate", 8), mod("heat_shield_panel", 4), mod("avionics_bay", 1),
                mod("connector_set", 8), mc("glass", 4));
        job("planetary_rover", 120, mod("formed_chassis", 3), mod("motor_casing", 4), mod("battery_pack", 4), mod("circuit_board", 3),
                mod("wiring_harness", 3), mod("aluminum_plate", 6));
        job("space_telescope", 150, mod("titanium_plate", 6), mc("gold_ingot", 4), mc("glass", 8), mod("solar_cell", 4), mod("servo_pack", 2), mod("avionics_bay", 1));
    }

    public static void job(String id, int seconds, Job.Input... ins) {
        Jobs.register(new Job(id, () -> item(id), 1, MachineType.Kind.ASSEMBLY, 1, List.of(ins), seconds * 20, null, false));
        Sizing.job(id, PartSize.M);
    }
    public static Job.Input mc(String id, int n) { return new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(id))), n); }
    public static Job.Input mod(String id, int n) { return new Job.Input(() -> Ingredient.of(item(id)), n); }

    public static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    /** nothing here is for sale in a shop, so there is no buy and resell loop; Atlas buys what you make */
    private static void market() {
        Shops.Factor buy = (id, day) -> on() && id.startsWith("indcomplex:") && SOLD.contains(id.substring(11)) ? BUYER_PAYS : 0;
        Shops.BUYERS.merge(BUYER, buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }
}
