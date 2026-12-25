/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** Dev / admin commands for the defense module (op level 2). */
public final class DefCommands {
    private DefCommands() {}

    public static void register(RegisterCommandsEvent e) { registerAll(e.getDispatcher()); }

    static void registerAll(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("defense").requires(s -> s.hasPermission(2))
                .then(Commands.literal("launcher").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("tx", IntegerArgumentType.integer()).then(Commands.argument("tz", IntegerArgumentType.integer()).executes(c -> {
                            ServerLevel l = c.getSource().getLevel();
                            BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            place(l, p, Direction.SOUTH, Defense.LAUNCHER_BLOCK.get(), MachineType.MISSILE_LAUNCHER);
                            if (l.getBlockEntity(p) instanceof MissileLauncherBlockEntity be) {
                                be.inv.setStackInSlot(0, new ItemStack(DefItems.TACTICAL_MISSILE.get(), 4));
                                be.setTarget(IntegerArgumentType.getInteger(c, "tx"), IntegerArgumentType.getInteger(c, "tz"));
                            }
                            return 1;
                        })))))
                .then(Commands.literal("fire").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof MissileLauncherBlockEntity be) be.requestFireAnon(c.getSource().getEntity() != null ? c.getSource().getEntity().getUUID() : null);
                    return 1;
                })))
                .then(Commands.literal("pad").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerLevel l = c.getSource().getLevel();
                    BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    place(l, p, Direction.SOUTH, Defense.PAD_BLOCK.get(), MachineType.LAUNCH_PAD);
                    if (l.getBlockEntity(p) instanceof LaunchPadBlockEntity be) {
                        be.inv.setStackInSlot(0, new ItemStack(DefItems.ORBITAL_ROCKET.get()));
                        be.inv.setStackInSlot(1, new ItemStack(DefItems.RECON_SAT.get()));
                    }
                    return 1;
                })))
                .then(Commands.literal("countdown").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 400)).executes(c -> {
                            if (c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof LaunchPadBlockEntity be)
                                be.startAnon(IntegerArgumentType.getInteger(c, "ticks"));
                            return 1;
                        }))))
                .then(Commands.literal("perk").then(Commands.argument("name", StringArgumentType.word()).executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    Perks pk = Perks.get(sp.server);
                    String n = StringArgumentType.getString(c, "name");
                    if (n.equals("clear")) pk.clear(sp.getUUID()); else pk.add(sp.getUUID(), n);
                    Perks.sync(sp);
                    if (pk.has(sp.getUUID(), "gps")) Perks.pushGps(sp);
                    c.getSource().sendSuccess(() -> Component.literal("Perks: " + pk.of(sp.getUUID())), false);
                    return 1;
                })))
                .then(Commands.literal("shoot").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    Gunplay.tryFire(sp, sp.getMainHandItem());
                    return 1;
                }))
                .then(Commands.literal("recon").executes(c -> { SatelliteUplinkItem.openConsole(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("put").then(Commands.argument("what", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    ServerLevel l = c.getSource().getLevel();
                    BlockPos p = BlockPosArgument.getLoadedBlockPos(c, "pos");
                    net.minecraft.world.level.block.Block b = switch (StringArgumentType.getString(c, "what")) {
                        case "board" -> Defense.RANGE_BOARD.get(); case "hulk" -> Defense.RANGE_HULK.get(); case "radar" -> Defense.RANGE_RADAR.get();
                        case "console" -> Defense.RANGE_CONSOLE.get(); default -> Defense.ENGINE_STAND.get(); };
                    l.setBlock(p, b.defaultBlockState().setValue(PropBlock.FACING, Direction.SOUTH), 3);
                    if (b == Defense.ENGINE_STAND.get() && l.getBlockEntity(p) instanceof EngineStandBlockEntity be) {
                        ItemStack e = new ItemStack(DefItems.ROCKET_ENGINE.get());
                        e.set(net.indcomplex.machine.Machines.GRADE.get(), StringArgumentType.getString(c, "what").equals("standok") ? 0 : 2);
                        be.inv.setStackInSlot(0, e);
                    }
                    return 1;
                }))))
                .then(Commands.literal("rangestart").then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("tier", IntegerArgumentType.integer(1, 3)).executes(c -> {
                    if (c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof RangeConsoleBlockEntity be) {
                        be.tier = IntegerArgumentType.getInteger(c, "tier"); be.start(c.getSource().getPlayerOrException());
                    }
                    return 1;
                }))))
                .then(Commands.literal("standfire").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                    if (c.getSource().getLevel().getBlockEntity(BlockPosArgument.getLoadedBlockPos(c, "pos")) instanceof EngineStandBlockEntity be) be.startFire(c.getSource().getPlayerOrException());
                    return 1;
                })))
                .then(Commands.literal("rpgfire").executes(c -> {
                    var pl = c.getSource().getPlayerOrException();
                    RpgRocketEntity r = new RpgRocketEntity(Defense.RPG_ROCKET.get(), pl.level());
                    var look = pl.getLookAngle();
                    r.launch(pl.getEyePosition().add(look.scale(1.1)).add(0, -0.25, 0), look, pl.getUUID());
                    pl.level().addFreshEntity(r);
                    return 1;
                }))
                .then(Commands.literal("grenade").executes(c -> {
                    var pl = c.getSource().getPlayerOrException();
                    FragGrenadeEntity g = new FragGrenadeEntity(pl.level(), pl);
                    g.setItem(new ItemStack(DefItems.FRAG_GRENADE.get()));
                    g.shootFromRotation(pl, pl.getXRot(), pl.getYRot(), -6f, 1.1f, 1f);
                    pl.level().addFreshEntity(g);
                    return 1;
                }))
                .then(Commands.literal("fakestructures").executes(c -> {
                    Hooks.structureFinders.add((lv, from, r) -> List.of("Keystone Steel Works @ 240, 64, -310", "Bauxite Bay Smelter @ -420, 70, 180",
                            "Defense Contractor HQ @ 610, 66, 95", "Scrapyard @ -90, 63, -150", "Launch Facility @ 1200, 70, 900"));
                    return 1;
                })));
    }

    public static void place(ServerLevel level, BlockPos origin, Direction facing, MultiblockControllerBlock block, MachineType t) {
        for (BlockPos p : Multiblock.cells(origin, facing, t)) level.removeBlock(p, false);
        BlockState st = block.defaultBlockState().setValue(MultiblockControllerBlock.FACING, facing);
        level.setBlock(origin, st, 3);
        block.setPlacedBy(level, origin, st, null, ItemStack.EMPTY);
    }
}
