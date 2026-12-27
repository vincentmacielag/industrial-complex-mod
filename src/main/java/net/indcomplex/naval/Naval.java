/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Reg;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** Ships, shipyard jobs, ports and freight hauling. */
public final class Naval {
    private Naval() {}

    public static final DeferredHolder<EntityType<?>, EntityType<PatrolBoat>> PATROL_BOAT = Reg.ENTITIES.register("patrol_boat",
            () -> EntityType.Builder.<PatrolBoat>of(PatrolBoat::new, MobCategory.MISC).sized(4.6f, 2.4f)
                    .clientTrackingRange(32).updateInterval(2).fireImmune().build("patrol_boat"));
    public static final DeferredHolder<EntityType<?>, EntityType<CargoFreighter>> CARGO_FREIGHTER = Reg.ENTITIES.register("cargo_freighter",
            () -> EntityType.Builder.<CargoFreighter>of(CargoFreighter::new, MobCategory.MISC).sized(3.0f, 3.0f)
                    .clientTrackingRange(64).updateInterval(2).fireImmune().build("cargo_freighter"));

    public static final DeferredHolder<EntityType<?>, EntityType<NpcShip>> NPC_SHIP = Reg.ENTITIES.register("container_ship",
            () -> EntityType.Builder.<NpcShip>of(NpcShip::new, MobCategory.MISC).sized(3.0f, 3.0f)
                    .clientTrackingRange(160).updateInterval(2).fireImmune().build("container_ship"));
    public static final DeferredHolder<EntityType<?>, EntityType<CraneRig>> CRANE_RIG = Reg.ENTITIES.register("crane_rig",
            () -> EntityType.Builder.<CraneRig>of(CraneRig::new, MobCategory.MISC).sized(0.5f, 0.5f)
                    .clientTrackingRange(16).updateInterval(2).noSave().fireImmune().build("crane_rig"));

    public static final DeferredHolder<EntityType<?>, EntityType<WarShip>> WARSHIP = Reg.ENTITIES.register("warship",
            () -> EntityType.Builder.<WarShip>of(WarShip::new, MobCategory.MISC).sized(4.0f, 6.0f)
                    .clientTrackingRange(64).updateInterval(2).fireImmune().build("warship"));
    public static final DeferredHolder<EntityType<?>, EntityType<WarShip>> GUNBOAT = Reg.ENTITIES.register("gunboat",
            () -> EntityType.Builder.<WarShip>of(WarShip::new, MobCategory.MISC).sized(7.1f, 3.8f)
                    .clientTrackingRange(48).updateInterval(2).fireImmune().build("gunboat"));
    public static final DeferredHolder<EntityType<?>, EntityType<FleetShip>> FLEET_SHIP = Reg.ENTITIES.register("fleet_ship",   // 043
            () -> EntityType.Builder.<FleetShip>of(FleetShip::new, MobCategory.MISC).sized(3.0f, 10.0f)
                    .clientTrackingRange(64).updateInterval(2).fireImmune().build("fleet_ship"));
    public static final DeferredHolder<EntityType<?>, EntityType<ShellProjectile>> SHELL = Reg.ENTITIES.register("naval_shell",
            () -> EntityType.Builder.<ShellProjectile>of(ShellProjectile::new, MobCategory.MISC).sized(0.4f, 0.4f)
                    .clientTrackingRange(64).updateInterval(1).noSave().fireImmune().build("naval_shell"));
    public static final DeferredHolder<EntityType<?>, EntityType<ShipMissileEntity>> SHIP_MISSILE = Reg.ENTITIES.register("anti_ship_missile",
            () -> EntityType.Builder.<ShipMissileEntity>of(ShipMissileEntity::new, MobCategory.MISC).sized(0.6f, 0.6f)
                    .clientTrackingRange(24).updateInterval(1).noSave().fireImmune().build("anti_ship_missile"));

    public static final DeferredHolder<EntityType<?>, EntityType<FleetMissile>> FLEET_MISSILE = Reg.ENTITIES.register("fleet_missile",   // 043
            () -> EntityType.Builder.<FleetMissile>of(FleetMissile::new, MobCategory.MISC).sized(0.4f, 0.4f)
                    .clientTrackingRange(24).updateInterval(1).noSave().fireImmune().build("fleet_missile"));
    public static final DeferredHolder<EntityType<?>, EntityType<TargetDrone>> TARGET_DRONE = Reg.ENTITIES.register("target_drone",   // 043
            () -> EntityType.Builder.<TargetDrone>of(TargetDrone::new, MobCategory.MISC).sized(1.6f, 0.8f)
                    .clientTrackingRange(24).updateInterval(1).noSave().fireImmune().build("target_drone"));
    public static final DeferredHolder<EntityType<?>, EntityType<NavalHeli>> NAVAL_HELI = Reg.ENTITIES.register("naval_heli",   // 043 fleet ops
            () -> EntityType.Builder.<NavalHeli>of(NavalHeli::new, MobCategory.MISC).sized(3.6f, 2.8f)
                    .clientTrackingRange(64).updateInterval(2).fireImmune().build("naval_heli"));
    public static final DeferredHolder<EntityType<?>, EntityType<RhibEntity>> RHIB = Reg.ENTITIES.register("rhib",   // 043 fleet ops
            () -> EntityType.Builder.<RhibEntity>of(RhibEntity::new, MobCategory.MISC).sized(2.6f, 1.4f)
                    .clientTrackingRange(32).updateInterval(2).fireImmune().build("rhib"));
    public static final DeferredHolder<EntityType<?>, EntityType<LifeRaftEntity>> LIFE_RAFT = Reg.ENTITIES.register("life_raft",   // 043 fleet ops
            () -> EntityType.Builder.<LifeRaftEntity>of(LifeRaftEntity::new, MobCategory.MISC).sized(2.4f, 1.2f)
                    .clientTrackingRange(32).updateInterval(2).fireImmune().build("life_raft"));
    public static final DeferredHolder<EntityType<?>, EntityType<SonobuoyEntity>> SONOBUOY = Reg.ENTITIES.register("sonobuoy",   // 043 ASW
            () -> EntityType.Builder.<SonobuoyEntity>of(SonobuoyEntity::new, MobCategory.MISC).sized(0.45f, 1.4f)
                    .clientTrackingRange(48).updateInterval(4).fireImmune().build("sonobuoy"));

    public static final DeferredItem<ShipItem> PATROL_BOAT_ITEM = Reg.item("patrol_boat", p -> new ShipItem(PATROL_BOAT, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<ShipItem> CARGO_FREIGHTER_ITEM = Reg.item("cargo_freighter", p -> new ShipItem(CARGO_FREIGHTER, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<ShipItem> GUNBOAT_ITEM = Reg.item("gunboat", p -> new ShipItem(GUNBOAT, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> CANNON_SHELL = Reg.item("cannon_shell", Reg.Tab.DEFENSE);
    public static final DeferredItem<ShipMissileItem> ANTI_SHIP_MISSILE = Reg.item("anti_ship_missile", ShipMissileItem::new, Reg.Tab.DEFENSE);
    public static final DeferredItem<ShipMissileItem> CRUISE_MISSILE = Reg.item("cruise_missile", p -> new ShipMissileItem("cruise_missile", p), Reg.Tab.DEFENSE);   // 043 navy
    public static final DeferredItem<SonobuoyEntity.BuoyItem> SONOBUOY_ITEM = Reg.item("sonobuoy", SonobuoyEntity.BuoyItem::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> MARINE_ENGINE = Reg.item("marine_engine", Reg.Tab.PARTS);

    public static final DeferredBlock<HarborMasterBlock> HARBOR_MASTER = Reg.BLOCKS.register("harbor_master",
            () -> new HarborMasterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3f, 20f)
                    .sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> HARBOR_MASTER_ITEM = Reg.item("harbor_master",
            p -> new BlockItem(HARBOR_MASTER.get(), p), Reg.Tab.ECONOMY);

    public static final DeferredHolder<StructureType<?>, StructureType<PortStructure>> PORT_TYPE =
            Reg.STRUCTURE_TYPES.register("port", () -> () -> PortStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PORT_PIECE =
            Reg.STRUCTURE_PIECES.register("port_piece", () -> (StructurePieceType.ContextlessType) PortPiece::new);

    public static void init(IEventBus modBus) {
        CoastalDefense.init(modBus);
        modBus.addListener(NavalNet::register);
        FleetSale.init(modBus);   // 043
        net.indcomplex.naval.inside.InsideInit.init(modBus);
        modBus.addListener(ShipOpsNet::register);
        net.indcomplex.core.Checks.add("stations", ShipOpsCheck::run);
        net.indcomplex.core.Checks.add("fleetops", FleetOpsCheck::run);
        NeoForge.EVENT_BUS.addListener(FleetOrders::serverTick);
        NeoForge.EVENT_BUS.addListener(NavalCommands::register);
        NeoForge.EVENT_BUS.addListener(ShipSchedule::tick);
        NeoForge.EVENT_BUS.addListener(NavalWar::register);
        NavalWar.init();
        NavalBases.init(modBus);   // 043 faction naval bases, coastal defenses & fleet logistics
        CapitalPort.init();
        net.indcomplex.core.Shops.price("indcomplex:gunboat", 85000, net.indcomplex.core.Shops.ARMS);
        net.indcomplex.core.Shops.price("indcomplex:cannon_shell", 120, net.indcomplex.core.Shops.ARMS);

        net.indcomplex.core.Shops.price("indcomplex:cruise_missile", 6500, net.indcomplex.core.Shops.ARMS);   // 043 navy: job in DefItems
        net.indcomplex.core.Shops.price("indcomplex:sonobuoy", 1400, net.indcomplex.core.Shops.ARMS);

        Jobs.retire(new Job("patrol_boat", PATROL_BOAT_ITEM, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(() -> Parts.get("hull_plate").get(), 6), Job.in(MARINE_ENGINE, 1),
                Job.in(() -> Parts.get("propeller").get(), 1), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 1)),
                60 * 20, null, false));
        Jobs.retire(new Job("cargo_freighter", CARGO_FREIGHTER_ITEM, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(() -> Parts.get("hull_plate").get(), 16), Job.in(MARINE_ENGINE, 2),
                Job.in(() -> Parts.get("propeller").get(), 2), Job.in(() -> Parts.WIRING_HARNESS.get(), 1)),
                120 * 20, null, false));
        Jobs.retire(new Job("gunboat", GUNBOAT_ITEM, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(() -> Parts.get("hull_plate").get(), 10), Job.in(MARINE_ENGINE, 2),
                Job.in(() -> Parts.get("propeller").get(), 2), Job.in(() -> Parts.get("rifle_barrel").get(), 2),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 2)),
                90 * 20, null, false));
        Jobs.register(new Job("cannon_shell", CANNON_SHELL, 8, MachineType.Kind.MUNITIONS, 1, List.of(
                Job.in(() -> Parts.get("hull_plate").get(), 1), Job.in(() -> net.minecraft.world.item.Items.GUNPOWDER, 4)),
                20 * 20, null, false));
        Jobs.register(new Job("sonobuoy", SONOBUOY_ITEM, 4, MachineType.Kind.MUNITIONS, 1, List.of(
                Job.in(() -> Parts.get("hull_plate").get(), 1), Job.in(() -> Parts.CIRCUIT_BOARD.get(), 1)),
                20 * 20, null, false));
        net.indcomplex.core.Checks.add(ShipMissiles.LANE, ShipMissileCheck::run);
        net.indcomplex.core.Checks.add("navy", NavyCheck::run);
    }
}
