/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.RobotItem;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class Plants {
    private Plants() {}

    /** Parts that made a built machine (Build spec). */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<String>> BUILD =
            Reg.COMPONENTS.registerComponentType("build", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    public static final DeferredBlock<Build.Bench> BENCH = Reg.BLOCKS.register("machine_build_bench",
            () -> new Build.Bench(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Build.BenchBE>> BENCH_BE = Reg.BLOCK_ENTITIES.register("machine_build_bench",
            () -> BlockEntityType.Builder.of(Build.BenchBE::new, BENCH.get()).build(null));
    public static final DeferredItem<Item> BENCH_ITEM = Reg.item("machine_build_bench", p -> new BlockItem(BENCH.get(), p), Reg.Tab.MACHINES);

    public static final DeferredHolder<EntityType<?>, EntityType<HumanoidRobotEntity>> HUMANOID = Reg.ENTITIES.register("humanoid_robot",
            () -> EntityType.Builder.of(HumanoidRobotEntity::new, MobCategory.MISC).sized(0.6f, 1.95f).clientTrackingRange(10).build("humanoid_robot"));
    public static final int HUMANOIDS_EACH = 2;
    public static final DeferredItem<RobotItem> HUMANOID_ITEM = Reg.item("humanoid_robot", p -> new RobotItem("humanoid_robot", HUMANOID::get, p) {
        @Override public InteractionResult useOn(UseOnContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer sp) {
                if (!Lanes.on("plants")) { sp.displayClientMessage(Component.literal("Humanoid robots are switched off on this server."), true); return InteractionResult.FAIL; }
                if (humanoids(sp) >= HUMANOIDS_EACH) { sp.displayClientMessage(Component.literal("You already run " + HUMANOIDS_EACH + " humanoid robots, the most one owner can."), true); return InteractionResult.FAIL; }
            }
            return super.useOn(ctx);
        }
    }, Reg.Tab.MACHINES);

    /** This player's humanoids that are loaded right now. */
    static int humanoids(ServerPlayer p) {
        int n = 0;
        for (var level : p.server.getAllLevels())
            n += level.getEntities(HUMANOID.get(), e -> p.getUUID().equals(e.owner)).size();
        return n;
    }

    /** Every new plain item: id, what it is made on, tier, seconds, inputs (id, count). */
    private record Made(String id, MachineType.Kind kind, int tier, int secs, Object... in) {}
    private static final MachineType.Kind AS = MachineType.Kind.ASSEMBLY;
    private static final Made[] MADE = {
            // machine components
            new Made("welded_machine_base", AS, 1, 30, "steel_plate", 8, "steel_ingot", 4),
            new Made("cast_machine_base", MachineType.Kind.MILLING, 1, 40, "minecraft:iron_block", 4, "steel_ingot", 4),
            new Made("epoxy_granite_base", AS, 1, 40, "steel_plate", 6, "epoxy_resin", 3, "minecraft:gravel", 32),
            new Made("linear_rail_set", MachineType.Kind.GRIND, 1, 20, "steel_ingot", 4, "bearing_race", 4),
            new Made("box_way_set", MachineType.Kind.GRIND, 2, 40, "steel_plate", 6, "bushing", 8),
            new Made("rolled_ball_screw_set", MachineType.Kind.TURNING, 1, 16, "shaft", 2, "bearing_race", 2),
            new Made("ground_ball_screw_set", MachineType.Kind.GRIND, 2, 30, "ground_shaft", 2, "bearing_race", 4, "bushing", 2),
            new Made("belt_spindle", AS, 1, 30, "shaft", 1, "motor_casing", 1, "bearing_race", 4, "brushless_motor_set", 1),
            new Made("highspeed_spindle", AS, 1, 40, "ground_shaft", 1, "bearing_race", 8, "brushless_motor_set", 1, "aluminum_plate", 2),
            new Made("stepper_drive_kit", AS, 1, 16, "brushless_motor_set", 1, "circuit_board", 2, "wiring_harness", 1),
            new Made("servo_drive_kit", AS, 1, 24, "servo_pack", 2, "circuit_board", 1),
            new Made("hobby_control_kit", AS, 1, 14, "circuit_board", 3, "wiring_harness", 1, "aluminum_plate", 1),
            new Made("machine_enclosure", MachineType.Kind.BEND, 1, 24, "steel_plate", 8, "minecraft:glass_pane", 8, "aluminum_plate", 2),
            // humanoid robot parts
            new Made("strain_wave_gearbox", MachineType.Kind.MILLING, 2, 30, "titanium_ingot", 1, "bearing_race", 2, "spur_gear_set", 2, "aluminum_plate", 1),
            new Made("rotary_actuator", AS, 1, 24, "brushless_motor_set", 1, "strain_wave_gearbox", 1, "circuit_board", 1, "bracket", 1),
            new Made("linear_actuator", AS, 1, 24, "brushless_motor_set", 1, "rolled_ball_screw_set", 1, "aluminum_plate", 1, "circuit_board", 1),
            new Made("gripper_hand", AS, 1, 20, "rotary_actuator", 1, "aluminum_plate", 2, "bracket", 4),
            new Made("robot_torso", AS, 1, 30, "aluminum_plate", 8, "battery_pack", 3, "control_cabinet", 1, "robot_shell", 2),
            // hospital goods
            new Made("infusion_pump", AS, 1, 18, "plastic_housing", 2, "circuit_board", 1, "wiring_harness", 1, "brushless_motor_set", 1),
            new Made("hospital_bed_kit", AS, 1, 30, "steel_plate", 4, "steel_ingot", 4, "wiring_harness", 1, "minecraft:white_wool", 3),
            new Made("exam_monitor", AS, 1, 24, "display_panel", 1, "plastic_housing", 2, "circuit_board", 2, "wiring_harness", 1),
            new Made("surgical_tool_set", MachineType.Kind.MILLING, 2, 30, "titanium_ingot", 2, "steel_ingot", 2),
            // reactor fuel
            new Made("reactor_fuel_assembly", AS, 2, 60, "titanium_plate", 4, "steel_plate", 4, "minecraft:glowstone_dust", 32, "minecraft:copper_ingot", 8),
            new Made("fusion_fuel_cell", AS, 2, 60, "titanium_plate", 2, "battery_pack", 4, "minecraft:quartz", 32, "minecraft:packed_ice", 4),
    };
    public static final List<DeferredItem<Item>> ITEMS = new ArrayList<>();
    static {
        for (Made m : MADE) ITEMS.add(Reg.item(m.id(), Reg.Tab.PARTS));
    }

    public static final Set<String> HOSPITAL_GOODS = Set.of("infusion_pump", "hospital_bed_kit", "exam_monitor", "surgical_tool_set", "hip_implant");

    public static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id));
    }

    private static void job(String id, MachineType.Kind kind, int tier, int secs, Metal metal, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> item(id), 1, kind, tier, List.copyOf(ins), secs * 20, metal, false));
    }

    private static void jobs() {
        for (Made m : MADE) {
            Metal metal = m.kind() == MachineType.Kind.MILLING ? (m.id().startsWith("cast") ? Metal.STEEL : Metal.TITANIUM)
                    : m.kind() == MachineType.Kind.TURNING || m.kind() == MachineType.Kind.GRIND ? Metal.STEEL : null;
            job(m.id(), m.kind(), m.tier(), m.secs(), metal, m.in());
        }
        job("machine_build_bench", AS, 1, 30, null, "steel_plate", 6, "steel_ingot", 6);
        job("humanoid_robot", AS, 1, 90, null, "rotary_actuator", 12, "linear_actuator", 4, "gripper_hand", 2, "robot_torso", 1, "sensor_suite", 1);
    }

    private static void buyer(String company, double f, Set<String> paths) {
        Shops.BUYERS.merge(company, (id, d) -> id.startsWith("indcomplex:") && paths.contains(id.substring(11)) ? f : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(PlantsNet::register);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(HUMANOID.get(), AutomatonEntity.attrs(0.36, 80).build()));
        Companies.register("civic_health", "Civic Health Trust", Companies.Kind.ISSUER, "exec", "buys pumps, beds, monitors, surgical tools, hip implants");
        jobs();
        Set<String> parts = new java.util.HashSet<>();
        for (Made m : MADE) if (!HOSPITAL_GOODS.contains(m.id()) && !m.id().endsWith("fuel_assembly") && !m.id().endsWith("fuel_cell")) parts.add(m.id());
        parts.add("humanoid_robot");
        buyer("meridian_motors", 0.8, parts);
        buyer("civic_health", 0.88, HOSPITAL_GOODS);
        Contracts.addPool("infusion_pump", 2, 8, "civic_health", 0, -1);
        Contracts.addPool("hospital_bed_kit", 2, 6, "civic_health", 0, -1);
        Contracts.addPool("exam_monitor", 2, 6, "civic_health", 1, -1);
        Contracts.addPool("surgical_tool_set", 2, 8, "civic_health", 1, -1);
        Contracts.addPool("rotary_actuator", 4, 12, "meridian_motors", 2, -1);
        Contracts.addPool("linear_rail_set", 2, 8, "meridian_motors", 1, -1);
        PlantsNet.HANDLERS.put("bench", Build.MENU);
        PlantsNet.HANDLERS.put("services", Services.MENU);
        Checks.add("plants", PlantsCheck::run);
    }
}
