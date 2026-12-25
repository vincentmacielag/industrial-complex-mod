/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.gcode.MachineKind;
import net.indcomplex.gcode.ProgramWizard;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;

/** Dev commands (ops): /indc cnc_demo [pos], /indc cnc_stands [pos], /indc cnc_editor [lathe|mill]. */
public final class CncCommands {
    private CncCommands() {}

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("cnc_demo")
                        .executes(c -> demo(c.getSource(), BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> demo(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("cnc_stands")
                        .executes(c -> stands(c.getSource(), BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> stands(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("cnc_editor")
                        .executes(c -> editor(c.getSource(), "lathe"))
                        .then(Commands.argument("kind", StringArgumentType.word()).executes(c -> editor(c.getSource(), StringArgumentType.getString(c, "kind"))))));
    }

    private static int editor(CommandSourceStack src, String kind) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        MachineKind k = kind.equalsIgnoreCase("mill") ? MachineKind.MILL : MachineKind.LATHE;
        PacketDistributor.sendToPlayer(p, new CncNet.OpenEditorPacket(0, BlockPos.ZERO, k.name(), "Sample", CncSamples.defaultProgram(k)));
        return 1;
    }

    private static int demo(CommandSourceStack src, BlockPos origin) {
        ServerLevel lvl = src.getLevel();
        place(lvl, origin, Cnc.LATHE.get().defaultBlockState(), Direction.SOUTH, "steel", ProgramWizard.chessPawn(), "Chess pawn");
        place(lvl, origin.offset(3, 0, 0), Cnc.MILL.get().defaultBlockState(), Direction.SOUTH, "aluminum",
                ProgramWizard.nameplate("INDC"), "INDC nameplate");
        src.sendSuccess(() -> Component.literal("CNC demo: lathe (pawn) and mill (nameplate) running. " + Cnc.BANNER), true);
        return 1;
    }

    private static void place(ServerLevel lvl, BlockPos pos, net.minecraft.world.level.block.state.BlockState st, Direction f, String mat, String prog, String name) {
        lvl.setBlock(pos, st.setValue(DesktopCncBlock.FACING, f), 3);
        if (lvl.getBlockEntity(pos) instanceof DesktopCncBlockEntity be) {
            be.inv.setStackInSlot(DesktopCncBlockEntity.STOCK, Cnc.stockItem(mat, 8));
            ItemStack card = new ItemStack(Cnc.PROGRAM_CARD.get());
            card.set(Cnc.PROGRAM.get(), new ProgramData(be.kind().name(), name, prog));
            be.inv.setStackInSlot(DesktopCncBlockEntity.CARD, card);
            String err = be.startFromSource(0);
            if (err != null) be.report(err);
        }
    }

    /** Row of finished pieces on display stands (cut instantly). */
    private static int stands(CommandSourceStack src, BlockPos origin) {
        ServerLevel lvl = src.getLevel();
        Object[][] list = {
                {MachineKind.LATHE, "steel", "Chess pawn", ProgramWizard.generate("Chess pawn", Map.of())},
                {MachineKind.LATHE, "aluminum", "Chess rook", ProgramWizard.generate("Chess rook", Map.of())},
                {MachineKind.LATHE, "titanium", "Knob", ProgramWizard.generate("Knob", Map.of())},
                {MachineKind.LATHE, "copper", "Rocket model", ProgramWizard.generate("Rocket", Map.of())},
                {MachineKind.LATHE, "steel", "Ring", ProgramWizard.generate("Ring", Map.of())},
                {MachineKind.MILL, "aluminum", "INDC nameplate", ProgramWizard.generate("Nameplate", Map.of("text", "INDC"))},
                {MachineKind.MILL, "steel", "Star pocket", ProgramWizard.generate("Star pocket", Map.of())},
                {MachineKind.MILL, "titanium", "Gear", ProgramWizard.generate("Gear", Map.of())},
                {MachineKind.MILL, "aluminum", "Engraved text", ProgramWizard.generate("Engrave text", Map.of("text", "HELLO"))}
        };
        int n = 0;
        for (Object[] o : list) {
            ItemStack part = CncSamples.cut((MachineKind) o[0], (String) o[1], (String) o[2], (String) o[3]);
            if (part == null) continue;
            BlockPos pos = origin.offset(n * 2, 0, 0);
            lvl.setBlock(pos, Cnc.STAND.get().defaultBlockState().setValue(DisplayStandBlock.FACING, Direction.SOUTH), 3);
            if (lvl.getBlockEntity(pos) instanceof DisplayStandBlockEntity be) be.setPiece(part);
            n++;
        }
        int count = n;
        src.sendSuccess(() -> Component.literal("Placed " + count + " display stands"), true);
        return n;
    }
}
