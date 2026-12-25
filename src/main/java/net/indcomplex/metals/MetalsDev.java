/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metals;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Ops only: /indc_metals place crucible|arc|vacuum X Y Z puts a loaded, ready furnace there; /indc_metals state X Y Z reads one. */
final class MetalsDev {
    private MetalsDev() {}

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc_metals").requires(s -> s.hasPermission(2))
            .then(Commands.literal("place").then(Commands.argument("kind", StringArgumentType.word())
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> place(c, Direction.SOUTH)))
                .then(Commands.argument("dir", StringArgumentType.word()).then(Commands.argument("pos2", BlockPosArgument.blockPos()).executes(c -> place(c, Direction.byName(StringArgumentType.getString(c, "dir"))))))))
            .then(Commands.literal("set").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("slot", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-1, 4))
                .then(Commands.argument("item", net.minecraft.commands.arguments.item.ItemArgument.item(e.getBuildContext())).then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 64)).executes(c -> {
                    BlockPos o = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    if (c.getSource().getLevel().getBlockEntity(o) instanceof SmelterBlockEntity be) {
                        int slot = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "slot");
                        if (slot < 0) { for (int i = 0; i < SmelterBlockEntity.SLOTS; i++) be.items.setStackInSlot(i, ItemStack.EMPTY); be.units = 0; be.progress = 0; be.cycle = 0; be.active = -1; be.running = false; be.heat = 0; }
                        else be.items.setStackInSlot(slot, net.minecraft.commands.arguments.item.ItemArgument.getItem(c, "item").createItemStack(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n"), false));
                        be.sync();
                    }
                    return 1;
                }))))))
            .then(Commands.literal("break").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                BlockPos o = BlockPosArgument.getLoadedBlockPos(c, "pos");
                ServerLevel lv = c.getSource().getLevel();
                if (!(lv.getBlockState(o).getBlock() instanceof SmelterBlock sb)) return 0;
                var cells = net.indcomplex.machine.Multiblock.cells(o, lv.getBlockState(o).getValue(MultiblockControllerBlock.FACING), sb.kind.type);
                lv.destroyBlock(o, true);
                int left = 0; for (BlockPos p : cells) if (!lv.getBlockState(p).isAir()) left++;
                StringBuilder sb2 = new StringBuilder("break " + sb.kind + ": cells left=" + left + " of " + cells.size() + "; items:");
                for (var ie : lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(o).inflate(8)))
                    sb2.append(' ').append(ie.getItem().getCount()).append("x").append(ie.getItem().getItem().builtInRegistryHolder().key().location().getPath());
                String out = sb2.toString();
                c.getSource().sendSuccess(() -> Component.literal(out), false);
                net.indcomplex.IndComplex.LOG.info(out);
                return 1;
            })))
            .then(Commands.literal("grid").then(Commands.argument("on", StringArgumentType.word()).executes(c -> { Smelters.DEV_GRID = StringArgumentType.getString(c, "on").equals("on"); return 1; })))
            .then(Commands.literal("items").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                BlockPos o = BlockPosArgument.getLoadedBlockPos(c, "pos");
                StringBuilder sb = new StringBuilder("ground items near " + o.toShortString() + " block=" + c.getSource().getLevel().getBlockState(o).getBlock().builtInRegistryHolder().key().location().getPath() + ":");
                for (var ie : c.getSource().getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(o).inflate(4)))
                    sb.append(' ').append(ie.getItem().getCount()).append("x").append(ie.getItem().getItem().builtInRegistryHolder().key().location().getPath());
                net.indcomplex.IndComplex.LOG.info(sb.toString());
                return 1;
            })))
            .then(Commands.literal("state").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                BlockPos o = BlockPosArgument.getLoadedBlockPos(c, "pos");
                if (c.getSource().getLevel().getBlockEntity(o) instanceof SmelterBlockEntity be) {
                    String s = "smelter " + be.kind() + " running=" + be.running + " progress=" + be.progress + "/" + be.cycle + " units=" + be.units + " heat=" + be.heat
                            + " in=" + be.items.getStackInSlot(0) + "," + be.items.getStackInSlot(1) + "," + be.items.getStackInSlot(2) + " fuel=" + be.items.getStackInSlot(3) + " out=" + be.items.getStackInSlot(4);
                    c.getSource().sendSuccess(() -> Component.literal(s), false);
                    net.indcomplex.IndComplex.LOG.info(s);
                }
                return 1;
            }))));
    }

    private static int place(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, Direction f) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
                Smelters.Kind k = switch (StringArgumentType.getString(c, "kind")) { case "arc" -> Smelters.Kind.ARC; case "vacuum" -> Smelters.Kind.VACUUM; default -> Smelters.Kind.CRUCIBLE; };
                ServerLevel lv = c.getSource().getLevel();
                BlockPos o = BlockPosArgument.getLoadedBlockPos(c, c.getNodes().stream().anyMatch(n -> n.getNode().getName().equals("pos2")) ? "pos2" : "pos");
                var holder = k == Smelters.Kind.ARC ? Metals.ARC : k == Smelters.Kind.VACUUM ? Metals.VACUUM : Metals.CRUCIBLE;
                for (BlockPos p : net.indcomplex.machine.Multiblock.cells(o, f, k.type)) lv.removeBlock(p, false);
                BlockState st = holder.get().defaultBlockState().setValue(MultiblockControllerBlock.FACING, f);
                lv.setBlock(o, st, 3);
                holder.get().setPlacedBy(lv, o, st, null, ItemStack.EMPTY);
                if (lv.getBlockEntity(o) instanceof SmelterBlockEntity be) {
                    switch (k) {
                        case CRUCIBLE -> be.items.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 32));
                        case ARC -> be.items.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 64));
                        default -> { be.items.setStackInSlot(0, new ItemStack(Materials_nickel(), 32)); be.items.setStackInSlot(1, new ItemStack(Metals.CHROMIUM_INGOT.get(), 16)); be.items.setStackInSlot(2, new ItemStack(Items.IRON_INGOT, 16)); }
                    }
                    be.items.setStackInSlot(SmelterBlockEntity.FUEL, new ItemStack(Items.COAL, 32));
                    be.sync();
                }
                return 1;
    }
    private static net.minecraft.world.item.Item Materials_nickel() { return Metals.nickel().get(); }
}
