/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/** 040 moonmis: samples, places to find on the Moon, and contracts from the countries. */
public final class Science {
    private Science() {}

    public static final String LANE = "moonmis", OFF = "Moon contracts are switched off on this server right now.";
    public static boolean on() { return Lanes.on(LANE); }

    public static DeferredBlock<Block> BASALT, CRYSTAL, METEORITE;
    private static final Map<RelicBlock.Kind, DeferredBlock<RelicBlock>> RELICS = new EnumMap<>(RelicBlock.Kind.class);
    static DeferredItem<FieldTools.CoreDrill> CORE_DRILL;
    static DeferredItem<FieldTools.Scanner> SCANNER;
    static DeferredItem<FieldTools.Camera> CAMERA;

    /** made on an assembly line, bought by Atlas at 80% */
    public static final List<String> MADE = List.of("core_drill", "moon_scanner", "survey_camera", "survey_station", "sample_rocket");
    static final long CRYSTAL_PRICE = 250;

    static DeferredBlock<RelicBlock> relic(RelicBlock.Kind k) { return RELICS.get(k); }
    // 041 moon2: scenery of the places
    static DeferredBlock<SceneBlock> SCENE;
    static net.minecraft.world.level.block.state.BlockState scene(SceneBlock.Kind k, net.minecraft.core.Direction to) {
        return SCENE.get().defaultBlockState().setValue(SceneBlock.KIND, k).setValue(SceneBlock.FACING, to);
    }

    private static final VoxelShape FULL = Shapes.block();
    private static void relic(RelicBlock.Kind k, String id, VoxelShape shape, VoxelShape solid, int light, boolean item) {
        RELICS.put(k, Reg.BLOCKS.register(id, () -> {
            BlockBehaviour.Properties p = BlockBehaviour.Properties.of().sound(SoundType.METAL).noOcclusion().lightLevel(s -> light).pushReaction(PushReaction.BLOCK);
            // what stands at a place stays there: it is read, searched or repaired, never mined
            return new RelicBlock(item ? p.strength(2f, 6f) : p.strength(-1f, 3_600_000f).noLootTable(), k, shape, solid);
        }));
        if (item) Reg.item(id, q -> new BlockItem(relic(k).get(), q), Reg.Tab.MACHINES);
    }

    public static void init(IEventBus modBus) {
        Samples.init();
        BASALT = Reg.BLOCKS.register("moon_basalt", () -> new Block(BlockBehaviour.Properties.of().strength(1.6f, 6f).sound(SoundType.BASALT)));
        CRYSTAL = Reg.BLOCKS.register("moon_crystal", () -> new Block(BlockBehaviour.Properties.of().strength(1f).sound(SoundType.AMETHYST_CLUSTER).noOcclusion().noCollission().lightLevel(s -> 9)));
        Reg.item("moon_crystal", q -> new BlockItem(CRYSTAL.get(), q), Reg.Tab.PARTS);
        METEORITE = Reg.BLOCKS.register("meteorite_block", () -> new Block(BlockBehaviour.Properties.of().strength(4f, 1200f).sound(SoundType.NETHERITE_BLOCK).lightLevel(s -> 3)));

        relic(RelicBlock.Kind.LANDER, "relic_lander", FULL, Block.box(-8, 0, -8, 24, 24, 24), 0, false);
        relic(RelicBlock.Kind.PROBE, "relic_probe", FULL, Block.box(-2, 0, -2, 18, 16, 18), 0, false);
        relic(RelicBlock.Kind.FLAG, "relic_flag", Block.box(6, 0, 6, 10, 16, 10), Shapes.empty(), 0, false);
        relic(RelicBlock.Kind.CRATE, "relic_crate", Block.box(1, 0, 2, 15, 11, 14), Block.box(1, 0, 2, 15, 11, 14), 0, false);
        relic(RelicBlock.Kind.BEACON, "relic_beacon", Block.box(3, 0, 3, 13, 16, 13), Block.box(5, 0, 5, 11, 16, 11), 10, false);
        relic(RelicBlock.Kind.TERMINAL, "relic_terminal", FULL, FULL, 7, false);
        relic(RelicBlock.Kind.DRILL, "relic_drill", FULL, Block.box(-2, 0, -2, 18, 16, 18), 0, false);
        relic(RelicBlock.Kind.MAST, "relic_drill_mast", Block.box(4, 0, 4, 12, 16, 12), Block.box(4, 0, 4, 12, 16, 12), 4, false);
        relic(RelicBlock.Kind.DEBRIS, "relic_debris", Block.box(1, 0, 1, 15, 4, 15), Shapes.empty(), 0, false);
        relic(RelicBlock.Kind.POD, "rescue_pod", FULL, Block.box(-2, 0, -2, 18, 24, 18), 8, false);
        relic(RelicBlock.Kind.STATION, "survey_station", Block.box(2, 0, 2, 14, 16, 14), Block.box(4, 0, 4, 12, 14, 12), 3, true);
        relic(RelicBlock.Kind.ROCKET, "sample_rocket", Block.box(3, 0, 3, 13, 16, 13), Block.box(4, 0, 4, 12, 24, 12), 0, true);

        relic(RelicBlock.Kind.LOG, "relic_log", Block.box(1, 0, 2, 15, 12, 14), Block.box(4, 0, 4, 12, 10, 12), 6, false);
        SCENE = Reg.BLOCKS.register("moon_scene", () -> new SceneBlock(BlockBehaviour.Properties.of().sound(SoundType.METAL).noOcclusion().lightLevel(s -> s.getValue(SceneBlock.KIND).light())
                .pushReaction(PushReaction.BLOCK).strength(-1f, 3_600_000f).noLootTable()));

        CORE_DRILL = Reg.item("core_drill", FieldTools.CoreDrill::new, new Item.Properties().durability(160), Reg.Tab.GEAR);
        SCANNER = Reg.item("moon_scanner", FieldTools.Scanner::new, new Item.Properties().stacksTo(1), Reg.Tab.GEAR);
        CAMERA = Reg.item("survey_camera", FieldTools.Camera::new, new Item.Properties().stacksTo(1), Reg.Tab.GEAR);

        job("core_drill", 45, "brushless_motor_set", 1, "battery_pack", 1, "titanium_plate", 1, "steel_plate", 2);
        job("moon_scanner", 40, "display_panel", 1, "circuit_board", 2, "battery_pack", 1);
        job("survey_camera", 30, "camera_module", 1, "battery_pack", 1, "aluminum_plate", 1);
        job("survey_station", 45, "solar_cell", 2, "circuit_board", 2, "battery_pack", 1, "aluminum_plate", 3);
        job("sample_rocket", 90, "rocket_engine", 1, "avionics_bay", 1, "aluminum_plate", 8, "battery_pack", 1);

        ScienceNet.init(modBus);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Explore.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { Places.forget(); Explore.forget(); Suits.forget(); });
        NeoForge.EVENT_BUS.addListener(Explore::joined);
        net.indcomplex.space.ConsoleTabs.register("moonjobs", new Board.Tab());
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Science::market));
        Checks.add(LANE, ScienceCheck::run);
        Checks.add("moonshow", ScienceCheck::show);
    }

    private static void market() {
        // a category no supplier stocks, like the other Moon goods: nothing here can be bought and sold round in a circle
        for (int i = 0; i < Samples.IDS.size(); i++) Shops.price("indcomplex:" + Samples.IDS.get(i), Samples.PRICES[i], "PRODUCT");
        Shops.price("indcomplex:moon_crystal", CRYSTAL_PRICE, "PRODUCT");
        Shops.Factor buy = (id, day) -> !on() || !id.startsWith("indcomplex:") ? 0
                : MADE.contains(id.substring(11)) || Samples.IDS.contains(id.substring(11)) || id.endsWith(":moon_crystal") ? 0.8 : 0;
        Shops.BUYERS.merge("atlas_aerospace", buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }

    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id)); }

    private static void job(String id, int seconds, Object... in) {
        List<Job.Input> ins = new java.util.ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> item(id), 1, MachineType.Kind.ASSEMBLY, 1, List.copyOf(ins), seconds * 20, null, false));
        Sizing.job(id, PartSize.M);
    }
    static String words(String id) { return item(id).getDescription().getString(); }
    static String lower(Enum<?> e) { return e.name().toLowerCase(Locale.ROOT); }
}
