/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.turnkey.aegis.AegisAshoreBuilder;
import net.indcomplex.turnkey.aegis.AegisAshoreNet;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** Player & operator commands for Aegis CEC Tactical Radar, BVR Firing, Air Standoff Launch, and Aegis Ashore. */
public final class AegisCommands {
    private AegisCommands() {}

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("aegis")
                .then(Commands.literal("radar").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    AegisNet.openRadar(sp.server.overworld(), sp, sp.getX(), sp.getZ(), "AEGIS CEC TACTICAL SCOPE");
                    return 1;
                }))
                .then(Commands.literal("ashore").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    AegisAshoreNet.open(sp);
                    return 1;
                }))
                .then(Commands.literal("build").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    String res = AegisAshoreBuilder.buildAtStandingClaim(sp.server.overworld(), sp, true);
                    sp.sendSystemMessage(Component.literal(res));
                    return 1;
                }))
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    ServerLevel lv = sp.server.overworld();
                    List<AegisNetwork.SensorNode> sensors = AegisNetwork.linkedSensors(lv, sp.getUUID(), null, sp.getX(), sp.getZ());
                    List<AegisNetwork.Track> tracks = AegisNetwork.fusedPicture(lv, sp.getUUID(), null, sp.getX(), sp.getZ());
                    sp.sendSystemMessage(Component.literal(String.format(
                            "Aegis CEC Status: %d linked sensors (1500m datalink), %d active tracks, %d BVR missiles in flight.",
                            sensors.size(), tracks.size(), BvrMissile.active().size())));
                    return 1;
                }))
                .then(Commands.literal("airfire").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    String res = AirStandoff.fireFromJet(sp.server.overworld(), sp, 0);
                    sp.sendSystemMessage(Component.literal(res));
                    return 1;
                }))
                .then(Commands.literal("fire")
                        .then(Commands.argument("trackId", IntegerArgumentType.integer(1))
                                .executes(c -> {
                                    ServerPlayer sp = c.getSource().getPlayerOrException();
                                    String res = AegisNetwork.fireAtTrack(sp.server.overworld(), sp,
                                            IntegerArgumentType.getInteger(c, "trackId"), BvrMissile.Type.LRASM, sp.getX(), sp.getZ());
                                    sp.sendSystemMessage(Component.literal(res));
                                    return 1;
                                })
                                .then(Commands.argument("weapon", StringArgumentType.word()).executes(c -> {
                                    ServerPlayer sp = c.getSource().getPlayerOrException();
                                    String res = AegisNetwork.fireAtTrack(sp.server.overworld(), sp,
                                            IntegerArgumentType.getInteger(c, "trackId"),
                                            BvrMissile.Type.byName(StringArgumentType.getString(c, "weapon")), sp.getX(), sp.getZ());
                                    sp.sendSystemMessage(Component.literal(res));
                                    return 1;
                                })))));
    }
}
