/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.printing;

import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /indcprint demo X Y Z: places all four printers running different jobs (dev helper). */
public final class PrintCommands {
    private PrintCommands() {}
    static final Object[][] DEMO = {
            {MachineType.DESKTOP_PRINTER, "drone_frame", 0},
            {MachineType.PRINT_FARM, "desk_dragon", 3},
            {MachineType.LARGE_PRINTER, "uav_airframe", 8},
            {MachineType.METAL_PRINTER, "inconel_injector", 13}};

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcprint").requires(s -> s.hasPermission(2))
                .then(Commands.literal("demo").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    BlockPos o = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    var level = c.getSource().getLevel();
                    for (Object[] d : DEMO) {
                        BlockPos at = o.offset((Integer) d[2], 0, 0);
                        MachineType t = (MachineType) d[0];
                        if (DevCommands.place(level, at, Direction.SOUTH, t) && level.getBlockEntity(at) instanceof ProductionMachineBlockEntity be)
                            DevCommands.load(be, (String) d[1]);
                    }
                    c.getSource().sendSuccess(() -> Component.literal("Printing demo placed"), true);
                    return 4;
                })))
                .then(Commands.literal("job").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("job", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                            BlockPos at = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            if (c.getSource().getLevel().getBlockEntity(at) instanceof ProductionMachineBlockEntity be) {
                                var id = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "job");
                                if (be.running()) be.toggleRunning();
                                DevCommands.load(be, id);
                            }
                            return 1;
                        })))));
    }
}
