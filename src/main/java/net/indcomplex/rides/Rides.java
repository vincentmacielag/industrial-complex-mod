/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.karts.Karts;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PartItem;
import net.indcomplex.machine.Parts;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.minecraft.world.item.Item;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;

public final class Rides {
    private Rides() {}

    /** parts only these rides use */
    public static final List<String> PART_IDS = new ArrayList<>(List.of("damper_set", "fairing_kit", "jet_pump"));
    /** finished things; Meridian buys these and the parts */
    public static final List<String> SOLD_IDS = new ArrayList<>(List.of("motorcycle", "dirt_bike", "race_car", "jet_ski", "coaster_track", "coaster_lift", "coaster_station", "coaster_brake", "coaster_support", "coaster_car", "coaster_loop"));
    public static final List<String> ITEM_IDS = new ArrayList<>();
    static { ITEM_IDS.addAll(PART_IDS); ITEM_IDS.addAll(SOLD_IDS); }

    public static final DeferredHolder<EntityType<?>, EntityType<RideBike>> MOTORCYCLE = vehicle("motorcycle", RideBike::new, 0.8f, 1.2f);
    public static final DeferredHolder<EntityType<?>, EntityType<RideBike>> DIRT_BIKE = vehicle("dirt_bike", RideBike::new, 0.8f, 1.2f);
    public static final DeferredItem<RideItem> MOTORCYCLE_ITEM = Reg.item("motorcycle", p -> new RideItem(MOTORCYCLE, 15, p), Reg.Tab.MACHINES);
    public static final DeferredItem<RideItem> DIRT_BIKE_ITEM = Reg.item("dirt_bike", p -> new RideItem(DIRT_BIKE, 8, p), Reg.Tab.MACHINES);

    public static final DeferredHolder<EntityType<?>, EntityType<RaceCar>> RACE_CAR = vehicle("race_car", RaceCar::new, 1.7f, 0.9f);
    public static final DeferredItem<RideItem> RACE_CAR_ITEM = Reg.item("race_car", p -> new RideItem(RACE_CAR, 40, p), Reg.Tab.MACHINES);

    public static final DeferredHolder<EntityType<?>, EntityType<JetSki>> JET_SKI = vehicle("jet_ski", JetSki::new, 1.1f, 0.8f);
    public static final DeferredItem<RideItem> JET_SKI_ITEM = Reg.item("jet_ski", p -> new RideItem(JET_SKI, 30, true, p), Reg.Tab.MACHINES);

    public static final DeferredBlock<CoasterTrackBlock> TRACK = block("coaster_track", () -> new CoasterTrackBlock(railProps()));
    public static final DeferredBlock<CoasterPartBlock> LIFT = block("coaster_lift", () -> new CoasterPartBlock(CoasterPartBlock.Role.LIFT, railProps()));
    public static final DeferredBlock<CoasterPartBlock> STATION = block("coaster_station", () -> new CoasterPartBlock(CoasterPartBlock.Role.STATION, railProps()));
    public static final DeferredBlock<CoasterPartBlock> BRAKE = block("coaster_brake", () -> new CoasterPartBlock(CoasterPartBlock.Role.BRAKE, railProps()));
    public static final DeferredBlock<CoasterSupportBlock> SUPPORT = block("coaster_support", () -> new CoasterSupportBlock(
            BlockBehaviour.Properties.of().strength(1.5f).noOcclusion().sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredBlock<CoasterLoopBlock> LOOP = block("coaster_loop", () -> new CoasterLoopBlock(railProps().noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CoasterLoopBlockEntity>> LOOP_BE = Reg.BLOCK_ENTITIES.register("coaster_loop",
            () -> BlockEntityType.Builder.of(CoasterLoopBlockEntity::new, LOOP.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<CoasterCar>> CAR = Reg.ENTITIES.register("coaster_car",
            () -> EntityType.Builder.<CoasterCar>of(CoasterCar::new, MobCategory.MISC).sized(0.98f, 0.7f).passengerAttachments(0.1875f)
                    .clientTrackingRange(10).build("coaster_car"));
    public static final DeferredItem<CoasterCarItem> COASTER_CAR = Reg.item("coaster_car", CoasterCarItem::new, Reg.Tab.MACHINES);

    /** one engine loop each, made by tools/gen_ride_sounds.py */
    public static final DeferredHolder<SoundEvent, SoundEvent> MOTORCYCLE_SOUND = Reg.sound("motorcycle_engine"), DIRT_BIKE_SOUND = Reg.sound("dirt_bike_engine"),
            RACE_CAR_SOUND = Reg.sound("race_car_engine"), JET_SKI_SOUND = Reg.sound("jet_ski_engine");

    private static BlockBehaviour.Properties railProps() { return BlockBehaviour.Properties.of().noCollission().strength(0.7f).sound(SoundType.METAL); }

    private static <T extends Block> DeferredBlock<T> block(String id, java.util.function.Supplier<T> make) {
        DeferredBlock<T> b = Reg.BLOCKS.register(id, make);
        Reg.item(id, p -> new BlockItem(b.get(), p), Reg.Tab.MACHINES);
        return b;
    }

    private static <T extends VehicleBase> DeferredHolder<EntityType<?>, EntityType<T>> vehicle(String id, EntityType.EntityFactory<T> f, float w, float h) {
        return Reg.ENTITIES.register(id, () -> EntityType.Builder.of(f, MobCategory.MISC)
                .sized(w, h).clientTrackingRange(16).updateInterval(2).fireImmune().build(id));
    }

    public static void init(IEventBus modBus) {
        for (String id : PART_IDS) {
            DeferredItem<Item> item = Reg.item(id, p -> new PartItem("Steel", p), new Item.Properties(), Reg.Tab.PARTS);
            Parts.ALL.put(id, item);
        }
        jobs();
        net.indcomplex.economy.Contracts.addPool("motorcycle", 1, 3, "meridian_motors", 1, -1);
        net.indcomplex.economy.Contracts.addPool("dirt_bike", 1, 3, "greenfield_farms", 1, -1);
        net.indcomplex.economy.Contracts.addPool("jet_ski", 1, 2, "port_authority", 2, -1);
        net.indcomplex.economy.Contracts.addPool("race_car", 1, 1, "meridian_motors", 3, -1);
        net.indcomplex.economy.Contracts.addPool("coaster_car", 1, 4, "cornerstone_realty", 1, -1);
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Rides::market));
        Checks.add("rides", RidesCheck::run);
    }

    private static void jobs() {
        job("damper_set", 1, 10, PartSize.S, mod("spring_kit", 1), mod("piston_rod", 2), mod("bushing", 2));
        job("fairing_kit", 1, 10, PartSize.M, mod("body_panel", 4), mod("bracket", 2));
        job("motorcycle", 1, 50, PartSize.M, mod("welded_frame", 1), mod("small_engine", 2), mod("kart_tire", 2), mod("light_wheel", 2),
                mod("chain_drive", 1), mod("damper_set", 2), mod("fairing_kit", 1), mod("steering_set", 1), mod("brake_rotor", 2));
        job("dirt_bike", 1, 45, PartSize.M, mod("welded_frame", 1), mod("small_engine", 1), mod("kart_tire", 2), mod("light_wheel", 2),
                mod("chain_drive", 1), mod("damper_set", 3), mod("steering_set", 1), mod("brake_rotor", 1), mod("body_panel", 2));
        job("jet_pump", 1, 15, PartSize.M, mod("propeller", 1), mod("motor_casing", 1), mod("shaft", 1));
        job("jet_ski", 1, 50, PartSize.M, mod("welded_frame", 1), mod("small_engine", 2), mod("jet_pump", 1), mod("body_panel", 8),
                mod("steering_set", 1), mod("racing_seat", 1), mod("wiring_harness", 1));
        job("coaster_track", 8, 10, PartSize.S, mod("steel_ingot", 4));
        job("coaster_lift", 4, 15, PartSize.S, mod("coaster_track", 4), mod("brushless_motor_set", 1));
        job("coaster_station", 4, 15, PartSize.S, mod("coaster_track", 4), mod("circuit_board", 1));
        job("coaster_brake", 4, 15, PartSize.S, mod("coaster_track", 4), mod("brake_rotor", 1));
        job("coaster_loop", 1, 40, PartSize.M, mod("coaster_track", 20), mod("coaster_support", 4));
        job("coaster_support", 8, 8, PartSize.M, mod("steel_ingot", 2));
        job("coaster_car", 1, 30, PartSize.M, mod("welded_frame", 1), mod("light_wheel", 4), mod("racing_seat", 1), mod("body_panel", 4), mod("brake_rotor", 1));
        job("race_car", 1, 120, PartSize.L, mod("roll_cage_tubes", 4), mod("welded_frame", 2), mod("vehicle_engine", 4), mod("kart_tire", 4),
                mod("light_wheel", 4), mod("damper_set", 4), mod("fairing_kit", 3), mod("racing_seat", 1), mod("brake_rotor", 4), mod("circuit_board", 4));
    }

    private static void job(String id, int count, int seconds, PartSize size, Job.Input... ins) {
        Jobs.register(new Job(id, () -> item(id), count, MachineType.Kind.ASSEMBLY, 1, List.of(ins), seconds * 20, null, false));
        Sizing.job(id, size);
    }
    private static Job.Input mod(String id, int count) { return new Job.Input(() -> Ingredient.of(item(id)), count); }

    public static Item item(String id) { return Karts.item(id); }

    /** the go-kart dealer sells these too at 1.25 times list price; Meridian buys the finished ones at 0.88 */
    private static void market() {
        Shops.Factor sell = (id, day) -> on() && id.startsWith("indcomplex:") && ITEM_IDS.contains(id.substring(11)) ? Karts.DEALER_MARKUP : 0;
        Shops.SELLERS.merge(Karts.DEALER, sell, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
        Shops.Factor buy = (id, day) -> on() && id.startsWith("indcomplex:") && ITEM_IDS.contains(id.substring(11)) ? Karts.MAKER_PAYS : 0;
        Shops.BUYERS.merge(Karts.MAKER, buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }

    /** the speed a lap time is judged against: the fastest this vehicle can ever go */
    public static double topSpeed(VehicleBase v) { return v instanceof Ride r ? r.topSpeed() : v.maxSpeed(); }

    public static boolean on() { return Lanes.on("rides"); }
    static final String OFF = "This is switched off on this server right now.";
}
