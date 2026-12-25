/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tank;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /tank spawn [faction]  (op). Without a faction: an empty player tank; with one: an NPC tank of that nation, parked. /tank patrol <faction> = patrolling. */
public final class TankCommand {
    private TankCommand() {}
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("tank").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn")
                        .executes(c -> spawn(c.getSource(), null, false))
                        .then(Commands.argument("faction", StringArgumentType.word()).executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "faction"), false))))
                .then(Commands.literal("patrol").then(Commands.argument("faction", StringArgumentType.word())
                        .executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "faction"), true))))
                .then(Commands.literal("fire").executes(c -> fire(c.getSource(), false))
                        .then(Commands.literal("mg").executes(c -> fire(c.getSource(), true)))));
    }
    /** dev: every tank within 40 blocks fires its main gun (or the coax MG) once */
    private static int fire(net.minecraft.commands.CommandSourceStack src, boolean mg) {
        int n = 0;
        for (TankEntity t : src.getLevel().getEntitiesOfClass(TankEntity.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(40))) {
            if (mg) t.fireMg(null); else t.fireMain(null);
            n++;
        }
        int fn = n;
        src.sendSuccess(() -> Component.literal("Fired " + fn + " tank(s)"), false);
        return n;
    }
    private static int spawn(net.minecraft.commands.CommandSourceStack src, String faction, boolean patrol) {
        BlockPos at = BlockPos.containing(src.getPosition());
        var level = src.getLevel();
        TankEntity t = Tank.TANK.get().create(level);
        if (t == null) return 0;
        float yaw = src.getRotation().y;
        t.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        if (faction != null) t.makeNpc(faction, patrol, at);
        level.addFreshEntity(t);
        src.sendSuccess(() -> Component.literal("Tank spawned" + (faction != null ? " for " + faction : "")), true);
        return 1;
    }
}
