/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.defense.DefItems;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.naval.ShipMissileItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/**
 * Aegis CEC Datalink, Beyond-Visual-Range (BVR) Radar & Missile Warfare,
 * Tactical Radar Console, and Air-Launched Stealth LRASM / JASSM-ER Missiles.
 */
public final class AegisModule {
    private AegisModule() {}

    public static final DeferredBlock<AegisConsoleBlock> AEGIS_CONSOLE = Reg.BLOCKS.register("aegis_console",
            () -> new AegisConsoleBlock(true, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN).strength(3.5f, 20f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 7)));
    public static final DeferredItem<BlockItem> AEGIS_CONSOLE_ITEM = Reg.item("aegis_console",
            p -> new BlockItem(AEGIS_CONSOLE.get(), p), Reg.Tab.DEFENSE);

    public static final DeferredBlock<AegisConsoleBlock> TACTICAL_RADAR_CONSOLE = Reg.BLOCKS.register("tactical_radar_console",
            () -> new AegisConsoleBlock(false, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE).strength(3.0f, 15f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 7)));
    public static final DeferredItem<BlockItem> TACTICAL_RADAR_CONSOLE_ITEM = Reg.item("tactical_radar_console",
            p -> new BlockItem(TACTICAL_RADAR_CONSOLE.get(), p), Reg.Tab.DEFENSE);

    public static final DeferredItem<ShipMissileItem> LRASM_MISSILE = Reg.item("lrasm_missile",
            p -> new ShipMissileItem("lrasm_missile", p), Reg.Tab.DEFENSE);
    public static final DeferredItem<ShipMissileItem> JASSM_MISSILE = Reg.item("jassm_missile",
            p -> new ShipMissileItem("jassm_missile", p), Reg.Tab.DEFENSE);

    public static void init(IEventBus modBus) {
        modBus.addListener(AegisNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            AegisNetwork.tick(e.getServer());
            BvrMissile.tick(e.getServer());
            AirStandoff.tickValemontFlights(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            AegisNetwork.clear();
            BvrMissile.clear();
        });
        NeoForge.EVENT_BUS.addListener(AirStandoff::onEntityInteract);
        NeoForge.EVENT_BUS.addListener(AegisCommands::register);
        Checks.add("aegis_bvr", AegisBvrCheck::run);

        // High-tier list prices (LRASM / JASSM-ER / Aegis Console are NEVER_SOLD -> crafted in factory / munitions cell)
        Shops.price("indcomplex:lrasm_missile", 18500, Shops.ARMS);
        Shops.price("indcomplex:jassm_missile", 16500, Shops.ARMS);
        Shops.price("indcomplex:aegis_console", 45000, Shops.ARMS);
        Shops.price("indcomplex:tactical_radar_console", 28000, Shops.ARMS);

        // Munitions & Assembly Bay crafting jobs
        Jobs.register(new Job("lrasm_missile", LRASM_MISSILE, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                Job.in(DefItems.SOLID_ROCKET_MOTOR, 2),
                Job.in(DefItems.GUIDANCE_UNIT, 2),
                Job.in(DefItems.WARHEAD, 2),
                lazy("indcomplex:stealth_skin_panel", 4),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 4),
                Job.in(() -> Parts.get("fin_set").get(), 2)),
                45 * 20, null, false));

        Jobs.register(new Job("jassm_missile", JASSM_MISSILE, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                Job.in(DefItems.SOLID_ROCKET_MOTOR, 2),
                Job.in(DefItems.GUIDANCE_UNIT, 2),
                Job.in(DefItems.WARHEAD, 2),
                lazy("indcomplex:stealth_skin_panel", 3),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 3),
                Job.in(() -> Parts.get("fin_set").get(), 2)),
                40 * 20, null, false));

        Jobs.register(new Job("aegis_console", AEGIS_CONSOLE_ITEM, 1, MachineType.Kind.ASSEMBLY, 3, List.of(
                lazy("indcomplex:display_panel", 4),
                lazy("indcomplex:control_deck", 2),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 8),
                Job.in(() -> Parts.WIRING_HARNESS.get(), 4),
                Job.in(() -> Parts.get("hull_plate").get(), 4)),
                50 * 20, null, false));

        Jobs.register(new Job("tactical_radar_console", TACTICAL_RADAR_CONSOLE_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(
                lazy("indcomplex:display_panel", 2),
                lazy("indcomplex:control_deck", 1),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 5),
                Job.in(() -> Parts.WIRING_HARNESS.get(), 2),
                Job.in(() -> Parts.get("body_panel").get(), 4)),
                35 * 20, null, false));
    }

    private static Job.Input lazy(String id, int n) {
        return new Job.Input(() -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .map(Ingredient::of).orElse(Ingredient.of(Items.IRON_INGOT)), n);
    }
}
