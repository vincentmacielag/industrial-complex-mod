/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.UUID;

/** Operator / test commands: /indcdoors open|close|toggle|info|break|own|may pos, place pos facing style w h. */
final class DoorCommands {
    private DoorCommands() {}

    private interface On { String run(ServerLevel lv, Door d, BlockPos pos) throws com.mojang.brigadier.exceptions.CommandSyntaxException; }

    private static int on(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, On f) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        ServerLevel lv = c.getSource().getLevel();
        Door d = Door.find(lv, pos);
        if (d == null) { c.getSource().sendFailure(Component.literal("doors: no door at " + pos.toShortString())); return 0; }
        String out = f.run(lv, d, pos);
        c.getSource().sendSuccess(() -> Component.literal("doors: " + out), false);
        return 1;
    }

    private static String info(ServerLevel lv, Door d) {
        return "origin " + d.origin().toShortString() + " facing " + d.facing() + " " + d.width() + "x" + d.height() + " cells " + d.cells().size() + " lift " + d.lift(lv)
                + (DoorData.get(lv).moving.containsKey(d.origin().asLong()) ? " moving" : "") + " owner " + DoorData.get(lv).owner(d.origin());
    }

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcdoors").requires(s -> s.hasPermission(2))
                .then(Commands.literal("open").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> on(c, (lv, d, p) -> say(DoorControl.move(lv, d, true), "opening")))))
                .then(Commands.literal("close").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> on(c, (lv, d, p) -> say(DoorControl.move(lv, d, false), "closing")))))
                .then(Commands.literal("toggle").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> on(c, (lv, d, p) -> say(DoorControl.toggle(lv, d), "toggled")))))
                .then(Commands.literal("info").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> on(c, (lv, d, p) -> info(lv, d)))))
                .then(Commands.literal("break").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> on(c, (lv, d, p) -> {
                    DoorControl.breakDoor(lv, p, true);
                    lv.removeBlock(p, false);
                    return "broke a " + d.width() + "x" + d.height() + " door";
                }))))
                .then(Commands.literal("own").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("uuid", StringArgumentType.word()).executes(c -> on(c, (lv, d, p) -> {
                    UUID u = UUID.fromString(StringArgumentType.getString(c, "uuid"));
                    for (BlockPos q : d.cells()) DoorData.get(lv).setOwner(q, u);
                    return "owner set";
                })))))
                .then(Commands.literal("may").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("uuid", StringArgumentType.word()).executes(c -> on(c, (lv, d, p) ->
                        "may=" + DoorControl.mayUse(lv, d, UUID.fromString(StringArgumentType.getString(c, "uuid")), false))))))
                .then(Commands.literal("place").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("facing", StringArgumentType.word())
                        .then(Commands.argument("style", StringArgumentType.word()).then(Commands.argument("w", IntegerArgumentType.integer(1, 9))
                                .then(Commands.argument("h", IntegerArgumentType.integer(1, 6)).executes(c -> {
                                    BlockPos at = BlockPosArgument.getLoadedBlockPos(c, "pos");
                                    Direction f = Direction.byName(StringArgumentType.getString(c, "facing"));
                                    String style = StringArgumentType.getString(c, "style");
                                    if (f == null || f.getAxis().isVertical() || !GarageDoors.STYLES.contains(style)) return 0;
                                    ServerLevel lv = c.getSource().getLevel();
                                    boolean ok = GarageDoors.place(lv, at, IntegerArgumentType.getInteger(c, "w"), IntegerArgumentType.getInteger(c, "h"), f, style, true, GarageDoors::free);
                                    c.getSource().sendSuccess(() -> Component.literal("doors: " + (ok ? "placed" : "blocked, nothing changed")), false);
                                    return ok ? 1 : 0;
                                }))))))));
    }

    private static String say(Component why, String ok) { return why == null ? ok : why.getString(); }
}
