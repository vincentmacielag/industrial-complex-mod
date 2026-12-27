/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/**
 * Commands under /indc:
 * - /indc slbm               : Opens the SLBM / MIRV Launch Control Screen for current/nearest SSBN.
 * - /indc nuke rebuild       : (OP level 2) Immediately triggers rebuild of all pending nuclear blast zones.
 * - /indc nuke status        : (OP level 2) Displays remaining rebuild countdowns & nuclear escalation status.
 */
public final class StrategicCommands {
    private StrategicCommands() {}

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc")
                .then(Commands.literal("slbm").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    SlbmNet.openForPlayer(sp, -1);
                    return 1;
                }))
                .then(Commands.literal("nuke")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("rebuild").executes(c -> {
                            int n = NukeRebuildData.triggerRebuildNow(c.getSource().getServer());
                            if (n <= 0) {
                                c.getSource().sendSuccess(() -> Component.literal("No pending nuclear blast zones to rebuild.").withStyle(ChatFormatting.YELLOW), false);
                            } else {
                                c.getSource().sendSuccess(() -> Component.literal("Triggered immediate reconstruction for " + n + " nuclear blast zone(s).").withStyle(ChatFormatting.GREEN), true);
                            }
                            return n;
                        }))
                        .then(Commands.literal("status").executes(c -> {
                            List<String> lines = NukeRebuildData.statusLines(c.getSource().getServer());
                            for (String line : lines) {
                                c.getSource().sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.AQUA), false);
                            }
                            return lines.size();
                        }))));
    }
}
