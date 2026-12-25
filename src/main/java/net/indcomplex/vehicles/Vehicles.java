/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** Land + air vehicles: pickup truck, forklift, armored cash truck convoys, APC, fighter jet, helicopter. Built in the Assembly Bay. */
public final class Vehicles {
    private Vehicles() {}

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CONVOYS, BLOCK_DAMAGE;
    private static final ModConfigSpec.IntValue CONVOY_SECONDS;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("vehicles");
        CONVOYS = b.comment("Armored cash truck convoys drive between the town bank and ports.").define("convoysEnabled", true);
        CONVOY_SECONDS = b.comment("Seconds between convoys (only when a player is near the town).").defineInRange("convoyIntervalSeconds", 600, 30, 36000);
        BLOCK_DAMAGE = b.comment("Jet missiles break blocks (never inside the protected town).").define("missileBlockDamage", false);
        b.pop();
        SPEC = b.build();
    }
    public static boolean convoysEnabled() { return SPEC.isLoaded() ? CONVOYS.get() : true; }
    public static int convoySeconds() { return SPEC.isLoaded() ? CONVOY_SECONDS.get() : 600; }
    public static boolean blockDamage() { return SPEC.isLoaded() && BLOCK_DAMAGE.get(); }

    private static <T extends VehicleBase> DeferredHolder<EntityType<?>, EntityType<T>> entity(String id, EntityType.EntityFactory<T> f, float w, float h, int range) {
        return Reg.ENTITIES.register(id, () -> EntityType.Builder.<T>of(f, MobCategory.MISC).sized(w, h).clientTrackingRange(range).updateInterval(2).fireImmune().build(id));
    }
    public static final DeferredHolder<EntityType<?>, EntityType<Pickup>> PICKUP = entity("pickup_truck", Pickup::new, 2.1f, 2.0f, 16);
    public static final DeferredHolder<EntityType<?>, EntityType<Forklift>> FORKLIFT = entity("forklift", Forklift::new, 1.5f, 2.6f, 16);
    public static final DeferredHolder<EntityType<?>, EntityType<CashTruck>> CASH_TRUCK = entity("armored_truck", CashTruck::new, 2.5f, 2.8f, 16);
    public static final DeferredHolder<EntityType<?>, EntityType<Apc>> APC = entity("apc", Apc::new, 2.9f, 2.7f, 16);
    public static final DeferredHolder<EntityType<?>, EntityType<Fighter>> JET = entity("fighter_jet", Fighter::new, 2.4f, 2.0f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<Helicopter>> HELI = entity("helicopter", Helicopter::new, 2.4f, 3.0f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<Helicopter>> ATTACK_HELI = entity("attack_helicopter", AttackHeli::new, 1.9f, 3.0f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<Helicopter>> TRANSPORT_HELI = entity("transport_helicopter", TransportHeli::new, 2.8f, 3.6f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<Helicopter>> HEAVY_HELI = entity("heavy_lift_helicopter", HeavyLift::new, 3.8f, 4.2f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<StealthJet>> STEALTH = entity("stealth_jet", StealthJet::new, 2.6f, 1.8f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<JetMissile>> JET_MISSILE = Reg.ENTITIES.register("jet_missile",
            () -> EntityType.Builder.<JetMissile>of(JetMissile::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune().build("jet_missile"));

    public static final DeferredItem<VehicleItem> PICKUP_ITEM = Reg.item("pickup_truck", p -> new VehicleItem(PICKUP, p), Reg.Tab.MACHINES);
    public static final DeferredItem<VehicleItem> FORKLIFT_ITEM = Reg.item("forklift", p -> new VehicleItem(FORKLIFT, p), Reg.Tab.MACHINES);
    public static final DeferredItem<VehicleItem> APC_ITEM = Reg.item("apc", p -> new VehicleItem(APC, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> JET_ITEM = Reg.item("fighter_jet", p -> new VehicleItem(JET, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> HELI_ITEM = Reg.item("helicopter", p -> new VehicleItem(HELI, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> ATTACK_HELI_ITEM = Reg.item("attack_helicopter", p -> new VehicleItem(ATTACK_HELI, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> TRANSPORT_HELI_ITEM = Reg.item("transport_helicopter", p -> new VehicleItem(TRANSPORT_HELI, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> HEAVY_HELI_ITEM = Reg.item("heavy_lift_helicopter", p -> new VehicleItem(HEAVY_HELI, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<VehicleItem> STEALTH_ITEM = Reg.item("stealth_jet", p -> new VehicleItem(STEALTH, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> PAINT_KIT = Reg.item("paint_kit", Reg.Tab.MACHINES);
    public static boolean isPaintKit(net.minecraft.world.item.ItemStack s) { return !s.isEmpty() && s.is(PAINT_KIT.get()); }
    public static final DeferredItem<Item> VEHICLE_ENGINE = Reg.item("vehicle_engine", Reg.Tab.PARTS);
    public static final DeferredItem<Item> JET_ENGINE = Reg.item("jet_engine", Reg.Tab.PARTS);

    private static java.util.function.Supplier<Item> part(String id) { return () -> Parts.get(id).get(); }

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, SPEC, "indcomplex-vehicles.toml");
        modBus.addListener(VehicleNet::register);
        NeoForge.EVENT_BUS.addListener(VehicleCommands::register);
        NeoForge.EVENT_BUS.addListener(Convoys::tick);

        spawner("pickup_truck", PICKUP); spawner("apc", APC); spawner("armored_truck", CASH_TRUCK); spawner("forklift", FORKLIFT);
        spawner("fighter_jet", JET); spawner("stealth_jet", STEALTH); spawner("helicopter", HELI); spawner("attack_helicopter", ATTACK_HELI);
        spawner("transport_helicopter", TRANSPORT_HELI); spawner("heavy_lift_helicopter", HEAVY_HELI);
        job("paint_kit", PAINT_KIT, 1, 10, Job.in(() -> Items.WHITE_DYE, 2), Job.in(() -> Items.BLACK_DYE, 1), Job.in(() -> Items.IRON_NUGGET, 2));
        job("attack_helicopter", ATTACK_HELI_ITEM, 1, 3, 260, Job.in(JET_ENGINE, 2), reg("indcomplex:composite_rotor_blade", 4), reg("indcomplex:composite_panel", 8),
                Job.in(part("gear"), 4), Job.in(part("shaft"), 2), Job.in(part("hull_plate"), 6), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 5), Job.in(() -> Parts.WIRING_HARNESS.get(), 3));
        job("transport_helicopter", TRANSPORT_HELI_ITEM, 1, 3, 220, Job.in(JET_ENGINE, 2), reg("indcomplex:composite_rotor_blade", 4), reg("indcomplex:composite_panel", 6),
                Job.in(part("gear"), 4), Job.in(part("shaft"), 2), Job.in(part("body_panel"), 12), Job.in(part("frame_rail"), 6), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 3));
        job("heavy_lift_helicopter", HEAVY_HELI_ITEM, 1, 3, 300, Job.in(JET_ENGINE, 3), reg("indcomplex:composite_rotor_blade", 6), reg("indcomplex:composite_panel", 10),
                Job.in(part("gear"), 8), Job.in(part("shaft"), 4), Job.in(part("body_panel"), 16), Job.in(part("frame_rail"), 10), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 4));
        job("stealth_jet", STEALTH_ITEM, 1, 4, 360, reg("indcomplex:stealth_skin_panel", 16), reg("indcomplex:stealth_inlet_duct", 2), reg("indcomplex:composite_panel", 8),
                Job.in(JET_ENGINE, 2), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 12), Job.in(() -> Parts.WIRING_HARNESS.get(), 6));
        job("vehicle_engine", VEHICLE_ENGINE, 1, 20, Job.in(part("shaft"), 2), Job.in(part("gear"), 2), Job.in(part("bushing"), 2), Job.in(() -> Parts.SPRING_KIT.get(), 1));
        job("jet_engine", JET_ENGINE, 1, 40, Job.in(part("turbine_disk"), 2), Job.in(part("combustion_chamber"), 1), Job.in(part("nozzle"), 1),
                Job.in(part("shaft"), 1), Job.in(() -> Parts.WIRING_HARNESS.get(), 1));
        job("pickup_truck", PICKUP_ITEM, 1, 120, Job.in(VEHICLE_ENGINE, 5), Job.in(part("frame_rail"), 20), Job.in(part("body_panel"), 48), Job.in(part("gear"), 12),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 12), Job.in(() -> Parts.BATTERY_PACK.get(), 7), Job.in(() -> Parts.WIRING_HARNESS.get(), 9), reg("indcomplex:steel_plate", 40));
        job("forklift", FORKLIFT_ITEM, 1, 90, Job.in(VEHICLE_ENGINE, 3), Job.in(part("frame_rail"), 30), Job.in(part("body_panel"), 12),
                Job.in(part("gear"), 16), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 4), Job.in(() -> Parts.BATTERY_PACK.get(), 8), reg("indcomplex:steel_plate", 30));
        job("apc", APC_ITEM, 1, 360, Job.in(VEHICLE_ENGINE, 14), Job.in(part("frame_rail"), 80), Job.in(part("hull_plate"), 110), Job.in(part("body_panel"), 30),
                Job.in(part("gear"), 30), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 20), Job.in(() -> Parts.WIRING_HARNESS.get(), 12));
        job("fighter_jet", JET_ITEM, 1, 180, Job.in(JET_ENGINE, 2), Job.in(part("body_panel"), 14), Job.in(part("heat_shield_panel"), 4),
                Job.in(part("fin_set"), 2), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 3), Job.in(() -> Parts.WIRING_HARNESS.get(), 2));
        job("helicopter", HELI_ITEM, 1, 150, Job.in(JET_ENGINE, 1), Job.in(part("gear"), 4), Job.in(part("shaft"), 2), Job.in(part("body_panel"), 10),
                Job.in(part("frame_rail"), 4), Job.in(part("fin_set"), 1), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 2));
    }

    private static void job(String id, java.util.function.Supplier<? extends Item> out, int count, int seconds, Job.Input... ins) { job(id, out, count, 1, seconds, ins); }
    private static void job(String id, java.util.function.Supplier<? extends Item> out, int count, int tier, int seconds, Job.Input... ins) {
        MachineType.Kind kind = switch (id) {
            case "helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter" -> MachineType.Kind.JIG;
            case "jet_engine" -> MachineType.Kind.JETASM;
            case "pickup_truck", "forklift", "apc" -> MachineType.Kind.VEHICLE;
            default -> MachineType.Kind.ASSEMBLY;
        };
        Job j = new Job(id, out, count, kind, tier, List.of(ins), seconds * 20, null, false);
        // the jets are only made on the Aircraft Final Assembly Jig (jig_fighter_jet / jig_stealth_jet)
        if (id.equals("fighter_jet") || id.equals("stealth_jet")) Jobs.retire(j); else Jobs.register(j);
    }
    /** ingredient resolved lazily by registry id (the composites module may not be present) */
    private static Job.Input reg(String id, int n) {
        return new Job.Input(() -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).map(Ingredient::of).orElse(Ingredient.of(Items.BARRIER)), n);
    }

    private static void spawner(String id, java.util.function.Supplier<? extends EntityType<? extends VehicleBase>> t) {
        Hooks.vehicleTypes.put(id, (level, pos, type, faction, patrol) -> {
            VehicleBase v = t.get().create(level);
            if (v == null) return null;
            boolean air = v instanceof Fighter;
            v.moveTo(pos.getX() + 0.5, pos.getY() + (patrol && air ? 70 : 0), pos.getZ() + 0.5, level.random.nextInt(360), 0);
            v.setFaction(faction, 1 + level.random.nextInt(99));
            level.addFreshEntity(v);
            if (patrol) { v.startPatrol(v.position()); if (v instanceof Fighter f) f.launchOnPatrol(); }
            return v;
        });
    }
}
