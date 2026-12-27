/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonTerrain;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class CrewInit {
    private CrewInit() {}

    public static final long GANTRY_PRICE = 40_000;

    public static DeferredBlock<TripBlock> GANTRY, PANEL, DESCENT;
    public static DeferredBlock<Block> HULL;
    public static DeferredItem<Item> CAPSULE, LANDER_ITEM;

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().sound(SoundType.METAL).noOcclusion();
    }

    private static BlockBehaviour.Properties fixed() { return metal().strength(-1.0f, 3_600_000f).noLootTable(); }

    public static void init(IEventBus modBus) {
        GANTRY = Reg.BLOCKS.register("crew_gantry", () -> new TripBlock(metal().strength(3.0f, 8.0f), Block.box(1, 0, 1, 15, 16, 15)));
        Reg.item("crew_gantry", p -> new BlockItem(GANTRY.get(), p), Reg.Tab.MACHINES);
        PANEL = Reg.BLOCKS.register("cabin_panel", () -> new TripBlock(fixed().lightLevel(s -> 9), Block.box(0, 0, 0, 16, 14, 16)));
        DESCENT = Reg.BLOCKS.register("lander_descent", () -> new TripBlock(fixed().lightLevel(s -> 7), Block.box(0, 0, 0, 16, 16, 16)));
        HULL = Reg.BLOCKS.register("cabin_hull", () -> new Block(fixed()));
        CAPSULE = Reg.item("crew_capsule", Reg.Tab.PARTS);
        LANDER_ITEM = Reg.item("moon_lander", Reg.Tab.PARTS);
        Shops.price("indcomplex:crew_gantry", GANTRY_PRICE, "MACHINE");
        job("crew_capsule", 90, "titanium_plate", 12, "welded_frame", 2, "heat_shield_panel", 8, "circuit_board", 2);
        job("moon_lander", 360, "rocket_engine", 2, "regen_nozzle", 2, "welded_hull_section", 10, "titanium_plate", 16,
                "solar_cell", 16, "servo_pack", 4, "avionics_bay", 2);
        Set<String> made = Set.of("indcomplex:crew_capsule", "indcomplex:moon_lander");
        Shops.BUYERS.merge("atlas_aerospace", (id, d) -> made.contains(id) ? 0.8 : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
        MoonTerrain.init(modBus);
        modBus.addListener(TripNet::register);
        net.indcomplex.space.Space.LISTENERS.add(Trip::event);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getContainer() instanceof net.minecraft.world.inventory.ChestMenu m
                    && m.getContainer() instanceof TripData.Hold) {
                TripData d = TripData.get(p.server);
                if (d.moved) d.due = true;
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            Trip.flush(e.getServer());
            if (e.getServer().getTickCount() % 10 != 7) return;
            for (ServerPlayer p : new ArrayList<>(e.getServer().getPlayerList().getPlayers())) Trip.watch(p);
        });
        // back in the game while still recorded away (logout, crash, server stop): home
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Trip.loggedIn(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> Trip.restarted(TripData.get(e.getServer())));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Trip.loggedOut(p.server, p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p) || MoonTravel.where(p) == MoonTravel.Where.EARTH) return;
            e.setCanceled(true);
            p.setHealth(p.getMaxHealth());
            p.clearFire();
            p.setAirSupply(p.getMaxAirSupply());
            if (MoonTravel.where(p) == MoonTravel.Where.MOON && net.indcomplex.moonbase.Moonbase.on() && !e.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL))
                net.indcomplex.moonbase.Life.rescue(p, "Rescued. Your things are safe.");
            else Trip.home(p, "You blacked out and were flown home. You still have everything you carried.");
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && MoonTravel.where(p) != MoonTravel.Where.EARTH) Trip.home(p, "");
        });
        NeoForge.EVENT_BUS.addListener((PlayerSetSpawnEvent e) -> {
            ResourceLocation w = e.getSpawnLevel().location();
            if (e.getNewSpawn() != null && (w.equals(MoonTravel.MOON.location()) || w.equals(MoonTravel.ORBIT.location()))) e.setCanceled(true);
        });
        // the cabin cannot be taken apart or filled up
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof Level l && l.dimension() == MoonTravel.ORBIT && !e.getPlayer().isCreative()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getLevel() instanceof Level l && l.dimension() == MoonTravel.ORBIT
                    && !(e.getEntity() instanceof ServerPlayer p && p.isCreative())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("moontrip")
                .then(Commands.literal("home").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (MoonTravel.where(p) == MoonTravel.Where.EARTH) p.sendSystemMessage(Component.literal("You are already on the ground."));
                    else Trip.home(p, "Rescue: you are back on the ground.");
                    return 1;
                })).then(Commands.literal("seat").then(Commands.argument("gantry", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    p.sendSystemMessage(Component.literal(MountCrew.takeSeat(p, net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "gantry"))));
                    return 1;
                })))));
        Checks.add("moontrip", TripCheck::run);
        Checks.add("crewsafe", CrewSafeCheck::run);
    }

    /** Made on an Assembly Bay, tier 2. */
    private static void job(String id, int secs, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            String src = "indcomplex:" + in[k];
            ins.add(new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse(src))), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)), 1,
                MachineType.Kind.ASSEMBLY, 2, List.copyOf(ins), secs * 20, null, false));
    }
}
