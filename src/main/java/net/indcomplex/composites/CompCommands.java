/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /indccomp plant [X Y Z] and /indccomp give (op only). */
final class CompCommands {
    private CompCommands() {}

    static void init() { NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> register(e)); }

    private static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indccomp").requires(s -> s.hasPermission(2))
                .then(Commands.literal("plant")
                        .executes(c -> plant(c.getSource(), BlockPos.containing(c.getSource().getPosition()).offset(0, 0, -40)))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> plant(c.getSource(), BlockPosArgument.getBlockPos(c, "pos")))))
                .then(Commands.literal("give").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    for (var it : Composites.ITEMS.values()) {
                        ItemStack st = new ItemStack(it.get(), 16);
                        if (!p.getInventory().add(st)) p.drop(st, false);
                    }
                    c.getSource().sendSuccess(() -> Component.literal("Composites: gave 16 of each item"), false);
                    return 1;
                }))
                .then(Commands.literal("run").then(Commands.argument("job", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos at = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            var lv = c.getSource().getLevel();
                            if (lv.getBlockEntity(at) instanceof net.indcomplex.machine.MachinePartBlockEntity part && part.controller() != null) at = part.controller();
                            if (lv.getBlockEntity(at) instanceof net.indcomplex.machine.ProductionMachineBlockEntity be) {
                                net.indcomplex.dev.DevCommands.load(be, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "job"));
                                return 1;
                            }
                            c.getSource().sendFailure(Component.literal("no production machine at " + at.toShortString()));
                            return 0;
                        }))))
                .then(Commands.literal("stock").executes(c -> {
                    for (String id : CompShop.DAILY.keySet())
                        c.getSource().sendSuccess(() -> Component.literal(id + ": " + CompShop.left(id) + " left today"), false);
                    return 1;
                })));
    }

    /** Position = plant centre; Y = ground level (the plant floor sits at Y). */
    private static int plant(net.minecraft.commands.CommandSourceStack src, BlockPos pos) {
        BlockPos at = CompWorld.buildLive(src.getLevel(), pos.getX(), pos.getZ(), Rotation.NONE, pos.getY());
        src.sendSuccess(() -> Component.literal("Aerolite Composites plant built around " + at.getX() + ", " + at.getY() + ", " + at.getZ()), true);
        return 1;
    }
}
