/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.groundpatrol;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Stationed & Patrolling Player Ground Vehicles at Facilities, Military Bases, Shipyards, and Aegis Ashore stations.
 * Features per-vehicle & per-facility Posture (GUARD_POST / PERIMETER_PATROL / QRF_ESCORT),
 * ROE (HOLD_FIRE / DEFEND_ONLY / FREE_FIRE), and realistic daily crew wages (safe pause if unpaid).
 */
public final class GroundPatrolModule {
    private GroundPatrolModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(PatrolNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> PatrolTick.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(GroundPatrolModule::registerCommands);
    }

    private static void registerCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("patrol")
                .executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    PatrolNet.open(sp);
                    return 1;
                })
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    PatrolData d = PatrolData.get(sp.server);
                    long mine = d.vehicles.values().stream().filter(v -> sp.getUUID().equals(v.owner)).count();
                    long paused = d.vehicles.values().stream().filter(v -> sp.getUUID().equals(v.owner) && v.paused).count();
                    sp.sendSystemMessage(Component.literal("Ground Patrol: " + mine + " stationed vehicles (" + paused + " paused)."));
                    return 1;
                })));
    }
}
