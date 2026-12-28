/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/**
 * Commands under /indc:
 * - /indc slbm               : Opens the SLBM / MIRV Launch Control Screen for current/nearest SSBN.
 * - /indc nuke rebuild       : (OP level 2) Immediately triggers rebuild of all pending nuclear blast zones.
 * - /indc nuke status        : (OP level 2) Displays remaining rebuild countdowns & nuclear escalation status.
 * - /indc nuke test [x z]    : (OP level 2) Drops a real nuclear MIRV warhead ahead of you (or at x z).
 * - /indc nuke vfx           : (OP level 2) Previews the War Thunder mushroom cloud + flash VFX 180m ahead (no block damage).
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
                        }))
                        .then(Commands.literal("test")
                                .executes(c -> {
                                    ServerPlayer sp = c.getSource().getPlayerOrException();
                                    Vec3 look = sp.getLookAngle();
                                    double hl = Math.hypot(look.x, look.z);
                                    double dx = hl > 0.05 ? look.x / hl : 0.0;
                                    double dz = hl > 0.05 ? look.z / hl : 1.0;
                                    int tx = (int) Math.round(sp.getX() + dx * 140.0);
                                    int tz = (int) Math.round(sp.getZ() + dz * 140.0);
                                    return spawnTestMirv(sp, tx, tz);
                                })
                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                        .then(Commands.argument("z", IntegerArgumentType.integer())
                                                .executes(c -> spawnTestMirv(
                                                        c.getSource().getPlayerOrException(),
                                                        IntegerArgumentType.getInteger(c, "x"),
                                                        IntegerArgumentType.getInteger(c, "z"))))))
                        .then(Commands.literal("vfx").executes(c -> {
                            ServerPlayer sp = c.getSource().getPlayerOrException();
                            ServerLevel sl = sp.serverLevel();
                            Vec3 look = sp.getLookAngle();
                            double hl = Math.hypot(look.x, look.z);
                            double dx = hl > 0.05 ? look.x / hl : 0.0;
                            double dz = hl > 0.05 ? look.z / hl : 1.0;
                            int tx = (int) Math.round(sp.getX() + dx * 200.0);
                            int tz = (int) Math.round(sp.getZ() + dz * 200.0);
                            int ty = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz);
                            SlbmNet.sendNukeDetonation(sl, tx + 0.5, ty + 0.5, tz + 0.5,
                                    NukeRebuildData.OBLITERATE_RADIUS, NukeRebuildData.CLOUD_DURATION_TICKS);
                            c.getSource().sendSuccess(() -> Component.literal("Nuclear mushroom cloud VFX triggered at (" + tx + ", " + ty + ", " + tz + ") (no block destruction).").withStyle(ChatFormatting.GOLD), false);
                            return 1;
                        }))));
    }

    private static int spawnTestMirv(ServerPlayer sp, int tx, int tz) {
        ServerLevel sl = sp.serverLevel();
        int ty = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz);
        MirvEntity mirv = StrategicModule.MIRV.get().create(sl);
        if (mirv == null) return 0;
        mirv.configureLaunch(SlbmEntity.VARIANT_TRIDENT, true, 1, sp.getUUID(), sp.getGameProfile().getName(),
                sp.getX(), sp.getZ(), tx + 0.5, ty, tz + 0.5);
        sl.addFreshEntity(mirv);
        sp.sendSystemMessage(Component.literal("[NUKE TEST] Thermonuclear MIRV inbound to (" + tx + ", " + ty + ", " + tz + ")!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        return 1;
    }
}
