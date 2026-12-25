/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.Machines;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.function.Supplier;

/** Shop automation: conveyors, part bins, robot arms, AGVs, shop robots, drone pads + cargo drones. Supplier: Skyfield Robotics. */
public final class Automation {
    private Automation() {}

    private static BlockBehaviour.Properties props() { return Machines.machineProps().strength(3f, 9f); }

    // ---- blocks ----
    public static final DeferredBlock<ConveyorBlock> CONVEYOR = Reg.BLOCKS.register("conveyor_belt", () -> new ConveyorBlock(props()));
    public static final DeferredBlock<PartBinBlock> PART_BIN = Reg.BLOCKS.register("part_bin", () -> new PartBinBlock(props()));
    public static final DeferredBlock<RobotArmBlock> ROBOT_ARM = Reg.BLOCKS.register("robot_arm", () -> new RobotArmBlock(props()));
    public static final DeferredBlock<ChargingDockBlock> CHARGING_DOCK = Reg.BLOCKS.register("charging_dock", () -> new ChargingDockBlock(props()));
    public static final DeferredBlock<DronePadBlock> DRONE_PAD = Reg.BLOCKS.register("drone_pad", () -> new DronePadBlock(props()));

    // ---- block entities ----
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ConveyorBE>> CONVEYOR_BE = be("conveyor_belt", ConveyorBE::new, CONVEYOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PartBinBE>> PART_BIN_BE = be("part_bin", PartBinBE::new, PART_BIN);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RobotArmBE>> ARM_BE = be("robot_arm", RobotArmBE::new, ROBOT_ARM);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DockBE>> DOCK_BE = be("charging_dock", DockBE::new, CHARGING_DOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DronePadBE>> DRONE_PAD_BE = be("drone_pad", DronePadBE::new, DRONE_PAD);

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity> DeferredHolder<BlockEntityType<?>, BlockEntityType<T>> be(
            String id, BlockEntityType.BlockEntitySupplier<T> f, Supplier<? extends Block> b) {
        return Reg.BLOCK_ENTITIES.register(id, () -> BlockEntityType.Builder.of(f, b.get()).build(null));
    }

    // ---- items ----
    public static final DeferredItem<Item> CONVEYOR_ITEM = blockItem("conveyor_belt", CONVEYOR);
    public static final DeferredItem<Item> PART_BIN_ITEM = blockItem("part_bin", PART_BIN);
    public static final DeferredItem<Item> ROBOT_ARM_ITEM = blockItem("robot_arm", ROBOT_ARM);
    public static final DeferredItem<Item> DOCK_ITEM = blockItem("charging_dock", CHARGING_DOCK);
    public static final DeferredItem<Item> DRONE_PAD_ITEM = blockItem("drone_pad", DRONE_PAD);
    public static final DeferredItem<TaskTabletItem> TASK_TABLET = Reg.item("task_tablet", TaskTabletItem::new, Reg.Tab.MACHINES);

    private static DeferredItem<Item> blockItem(String id, Supplier<? extends Block> b) {
        return Reg.item(id, p -> new Info.InfoBlockItem(id, b.get(), p), Reg.Tab.MACHINES);
    }

    // ---- entities ----
    public static final DeferredHolder<EntityType<?>, EntityType<AgvEntity>> AGV = Reg.ENTITIES.register("agv_robot",
            () -> EntityType.Builder.of(AgvEntity::new, MobCategory.MISC).sized(0.9f, 0.8f).clientTrackingRange(10).build("agv_robot"));
    public static final DeferredHolder<EntityType<?>, EntityType<ShopRobotEntity>> SHOP_ROBOT = Reg.ENTITIES.register("shop_robot",
            () -> EntityType.Builder.of(ShopRobotEntity::new, MobCategory.MISC).sized(0.6f, 1.95f).clientTrackingRange(10).build("shop_robot"));
    public static final DeferredHolder<EntityType<?>, EntityType<CargoDroneEntity>> DRONE = Reg.ENTITIES.register("cargo_drone",
            () -> EntityType.Builder.<CargoDroneEntity>of(CargoDroneEntity::new, MobCategory.MISC).sized(1.1f, 0.7f).clientTrackingRange(12).updateInterval(1).build("cargo_drone"));

    public static final DeferredItem<RobotItem> AGV_ITEM = Reg.item("agv_robot", p -> new RobotItem("agv_robot", AGV::get, p), Reg.Tab.MACHINES);
    public static final DeferredItem<RobotItem> SHOP_ROBOT_ITEM = Reg.item("shop_robot", p -> new RobotItem("shop_robot", SHOP_ROBOT::get, p), Reg.Tab.MACHINES);

    public static final DeferredItem<Item> CARGO_DRONE_ITEM = Reg.item("cargo_drone", p -> new Info.InfoItem("cargo_drone", p) {
        @Override public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext c) {
            var l = c.getLevel();
            if (!(l.getBlockEntity(c.getClickedPos()) instanceof DronePadBE pad) || pad.owner == null || (!pad.owner.equals(c.getPlayer().getUUID()) && !net.indcomplex.property.CompanyLand.shared(l, c.getClickedPos(), pad.owner, c.getPlayer().getUUID())))
                return net.minecraft.world.InteractionResult.PASS;
            if (l.isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
            if (pad.drones >= 3) { c.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable("message.indcomplex.drone_max"), true); return net.minecraft.world.InteractionResult.CONSUME; }
            pad.drones++; pad.sync();
            c.getItemInHand().shrink(1);
            c.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable("message.indcomplex.drone_docked", pad.drones), true);
            return net.minecraft.world.InteractionResult.CONSUME;
        }
    }, Reg.Tab.MACHINES);

    public static void init(IEventBus bus) {
        bus.addListener(Automation::caps);
        bus.addListener(Automation::attributes);
        bus.addListener(AutomationNet::register);
        Delivery.install();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(AutoDemo::register);
    }

    private static void caps(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, CONVEYOR_BE.get(), (be, side) -> be.handlerFor(side));
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, PART_BIN_BE.get(), (be, side) -> new InvWrapper(be));
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, DRONE_PAD_BE.get(), (be, side) -> new InvWrapper(be));
    }

    private static void attributes(EntityAttributeCreationEvent e) {
        e.put(AGV.get(), AutomatonEntity.attrs(0.25, 40).build());
        e.put(SHOP_ROBOT.get(), AutomatonEntity.attrs(0.34, 60).build());
    }
}
