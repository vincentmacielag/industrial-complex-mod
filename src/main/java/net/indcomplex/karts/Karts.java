/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PartItem;
import net.indcomplex.machine.Parts;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;

public final class Karts {
    private Karts() {}

    /** the online dealer that also sells ready-made karts, their parts and the timing gear */
    public static final String DEALER = "roadline_motors";
    public static final double DEALER_MARKUP = 1.25;
    public static final String MAKER = "meridian_motors";
    public static final double MAKER_PAYS = 0.88;

    public static final DeferredHolder<EntityType<?>, EntityType<KartEntity>> GAS = entity("go_kart");
    public static final DeferredHolder<EntityType<?>, EntityType<KartEntity>> ELECTRIC = entity("electric_kart");
    public static final DeferredItem<KartItem> GAS_ITEM = Reg.item("go_kart", p -> new KartItem(GAS, false, p), Reg.Tab.MACHINES);
    public static final DeferredItem<KartItem> ELECTRIC_ITEM = Reg.item("electric_kart", p -> new KartItem(ELECTRIC, true, p), Reg.Tab.MACHINES);
    public static final DeferredHolder<SoundEvent, SoundEvent> GAS_SOUND = Reg.sound("kart_engine_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> ELECTRIC_SOUND = Reg.sound("kart_motor_loop");

    public static final DeferredBlock<TimingStripBlock> STRIP = Reg.BLOCKS.register("timing_gate",
            () -> new TimingStripBlock(BlockBehaviour.Properties.of().strength(0.6f).noOcclusion().noCollission().sound(SoundType.METAL)));
    public static final DeferredBlock<TimingBoardBlock> BOARD = Reg.BLOCKS.register("timing_board",
            () -> new TimingBoardBlock(BlockBehaviour.Properties.of().strength(2.0f).noOcclusion().sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TimingBoardBlockEntity>> BOARD_BE = Reg.BLOCK_ENTITIES.register("timing_board",
            () -> BlockEntityType.Builder.of(TimingBoardBlockEntity::new, BOARD.get()).build(null));
    public static final DeferredItem<BlockItem> STRIP_ITEM = Reg.item("timing_gate", p -> new BlockItem(STRIP.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<BlockItem> BOARD_ITEM = Reg.item("timing_board", p -> new BlockItem(BOARD.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<TimingWrenchItem> WRENCH = Reg.item("timing_wrench", p -> new TimingWrenchItem(p), Reg.Tab.MACHINES);

    /** parts only karts use */
    public static final List<String> PART_IDS = List.of("kart_tire", "light_wheel", "chain_drive", "steering_set", "racing_seat", "small_engine");
    public static final List<String> ITEM_IDS = new ArrayList<>(PART_IDS);
    static { ITEM_IDS.addAll(List.of("go_kart", "electric_kart", "timing_gate", "timing_board", "timing_wrench")); }

    private static DeferredHolder<EntityType<?>, EntityType<KartEntity>> entity(String id) {
        return Reg.ENTITIES.register(id, () -> EntityType.Builder.<KartEntity>of(KartEntity::new, MobCategory.MISC)
                .sized(1.3f, 0.75f).clientTrackingRange(16).updateInterval(2).fireImmune().build(id));
    }

    public static void init(IEventBus modBus) {
        for (String id : PART_IDS) {
            DeferredItem<Item> item = Reg.item(id, p -> new PartItem(material(id), p), new Item.Properties(), Reg.Tab.PARTS);
            Parts.ALL.put(id, item);
        }
        jobs();
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Karts::market));
        NeoForge.EVENT_BUS.addListener(LapTimer::tick);
        Checks.add("karts", KartCheck::run);
    }

    private static String material(String id) {
        return switch (id) {
            case "kart_tire" -> "Rubber";
            case "light_wheel" -> "Aluminum";
            case "racing_seat" -> "Leather";
            default -> "Steel";
        };
    }

    private static void jobs() {
        job("kart_tire", 2, MachineType.Kind.MOLD, 8, PartSize.S, in(() -> Items.COAL, 3), in(() -> Items.STRING, 2));
        job("light_wheel", 2, MachineType.Kind.TURNING, 10, PartSize.S, mod("aluminum_ingot", 3));
        job("chain_drive", 1, MachineType.Kind.ASSEMBLY, 8, PartSize.S, mod("spur_gear_set", 1), mod("steel_ingot", 2));
        job("steering_set", 1, MachineType.Kind.ASSEMBLY, 10, PartSize.S, mod("shaft", 1), mod("bracket", 2), mod("bushing", 1));
        job("racing_seat", 1, MachineType.Kind.ASSEMBLY, 10, PartSize.M, in(() -> Items.LEATHER, 3), mod("aluminum_plate", 1));
        job("small_engine", 1, MachineType.Kind.ASSEMBLY, 20, PartSize.M, mod("engine_block", 1), mod("shaft", 1), mod("gear", 2),
                mod("piston_rod", 1), mod("exhaust_pipe", 1));
        job("go_kart", 1, MachineType.Kind.ASSEMBLY, 40, PartSize.M, mod("welded_frame", 1), mod("small_engine", 1), mod("kart_tire", 4),
                mod("light_wheel", 4), mod("chain_drive", 1), mod("steering_set", 1), mod("racing_seat", 1), mod("brake_rotor", 1));
        job("electric_kart", 1, MachineType.Kind.ASSEMBLY, 40, PartSize.M, mod("welded_frame", 1), mod("brushless_motor_set", 1),
                mod("battery_pack", 3), mod("kart_tire", 4), mod("light_wheel", 4), mod("steering_set", 1), mod("racing_seat", 1),
                mod("brake_rotor", 1), mod("wiring_harness", 1));
        job("timing_gate", 8, MachineType.Kind.ASSEMBLY, 10, PartSize.S, mod("circuit_board", 1), mod("aluminum_plate", 1));
        job("timing_board", 1, MachineType.Kind.ASSEMBLY, 15, PartSize.M, mod("circuit_board", 2), mod("aluminum_plate", 3));
        job("timing_wrench", 1, MachineType.Kind.ASSEMBLY, 8, PartSize.S, mod("circuit_board", 1), mod("steel_ingot", 2));
    }

    private static void job(String id, int count, MachineType.Kind kind, int seconds, PartSize size, Job.Input... ins) {
        Jobs.register(new Job(id, () -> item(id), count, kind, 1, List.of(ins), seconds * 20, null, false));
        Sizing.job(id, size);
    }
    private static Job.Input in(java.util.function.Supplier<Item> item, int count) { return Job.in(item, count); }
    private static Job.Input mod(String id, int count) { return new Job.Input(() -> Ingredient.of(item(id)), count); }

    public static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    /** the dealer sells at 1.25 times list price, Meridian buys finished karts at 0.88 */
    private static void market() {
        Shops.Factor sell = (id, day) -> on() && id.startsWith("indcomplex:") && ITEM_IDS.contains(id.substring(11)) ? DEALER_MARKUP : 0;
        Shops.SELLERS.merge(DEALER, sell, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
        Shops.Factor buy = (id, day) -> on() && (id.equals("indcomplex:go_kart") || id.equals("indcomplex:electric_kart")) ? MAKER_PAYS : 0;
        Shops.BUYERS.merge(MAKER, buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }

    static boolean on() { return Lanes.on("karts"); }
    static final String OFF = "This is switched off on this server right now.";

    /** the kart a player is driving, or null */
    static VehicleBase driven(net.minecraft.server.level.ServerPlayer p) {
        if (p.getVehicle() instanceof net.indcomplex.vehicles.LandVehicle l && !(l instanceof KartEntity) && net.indcomplex.rides.Rides.on()
                && l.getControllingPassenger() == p) return l;
        return p.getVehicle() instanceof KartEntity k && k.getControllingPassenger() == p ? k : null;
    }

    public static void publicTrack(net.minecraft.server.level.ServerLevel l, TrackData data, net.minecraft.core.BlockPos board, List<net.minecraft.core.BlockPos> starts) {
        TrackData.Track t = data.make(l, board);
        t.owner = new java.util.UUID(0, 0);
        if (!t.gates.isEmpty()) return;
        for (net.minecraft.core.BlockPos p : starts) {
            String no = TimingWrenchItem.addGate(l, data, t, p);
            if (no != null) net.indcomplex.IndComplex.LOG.warn("public track: no gate at {}: {}", p.toShortString(), no);
        }
    }

    static boolean isKartItem(ItemStack s) { return s.getItem() instanceof KartItem; }
}
