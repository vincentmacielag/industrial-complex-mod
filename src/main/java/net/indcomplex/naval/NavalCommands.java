/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /naval buildport <pos> [north|east|south|west]  - ops: builds a port right now (testing / admin). */
public final class NavalCommands {
    private NavalCommands() {}

    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal("naval").requires(s -> s.hasPermission(2))
                .then(Commands.literal("drive").then(Commands.argument("fwd", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(-1, 1))
                        .then(Commands.argument("steer", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(-1, 1)).executes(c -> {
                            float f = com.mojang.brigadier.arguments.FloatArgumentType.getFloat(c, "fwd"), st = com.mojang.brigadier.arguments.FloatArgumentType.getFloat(c, "steer");
                            var src = c.getSource();
                            int n = 0;
                            for (ShipBase sb : src.getLevel().getEntitiesOfClass(ShipBase.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(200))) { sb.aiFwd = f; sb.aiSteer = st; n++; }
                            return n;
                        }))))
                .then(Commands.literal("fillhold").executes(c -> {
                    var src = c.getSource();
                    for (CargoFreighter f : src.getLevel().getEntitiesOfClass(CargoFreighter.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(200))) {
                        for (int i = 0; i < 30; i++) f.hold.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 64));
                        return 1;
                    }
                    return 0;
                }))
                .then(Commands.literal("ship").executes(c -> sendShip(c.getSource(), false))
                        .then(Commands.literal("docked").executes(c -> sendShip(c.getSource(), true)))
                        .then(Commands.literal("docktime").then(Commands.argument("ticks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(20, 72000)).executes(c -> {
                            int t = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "ticks");
                            NpcShip.dockTicksOverride = t;
                            int n = 0;
                            var src = c.getSource();
                            for (NpcShip sh : src.getLevel().getEntitiesOfClass(NpcShip.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(400))) { if (sh.isDocked()) { sh.setDockTimer(t); n++; } }
                            final int nn = n;
                            src.sendSuccess(() -> Component.literal("Dock time for NPC ships = " + t + " ticks (" + nn + " docked ship(s) updated)"), true);
                            return 1;
                        }))))
                .then(Commands.literal("buildport").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> build(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), Direction.EAST))
                        .then(Commands.argument("dir", StringArgumentType.word()).executes(c -> build(c.getSource(),
                                BlockPosArgument.getLoadedBlockPos(c, "pos"), Direction.byName(StringArgumentType.getString(c, "dir"))))))));
    }

    private static int sendShip(CommandSourceStack src, boolean docked) {
        ServerLevel level = src.getLevel();
        NavalData data = NavalData.get(level);
        data.drainPending();
        NavalData.Port best = null; double bd = Double.MAX_VALUE;
        for (NavalData.Port p : data.ports.values()) {
            if (!p.hasLayout()) continue;
            double d = p.origin.distSqr(BlockPos.containing(src.getPosition()));
            if (d < bd) { bd = d; best = p; }
        }
        if (best == null) { src.sendFailure(Component.literal("No port with a known layout")); return 0; }
        NpcShip s = ShipSchedule.dispatch(level, best, docked);
        final String portName = best.name; src.sendSuccess(() -> Component.literal(s == null ? "Ship visit handled off-screen" : "Container ship sent to " + portName), true);
        return 1;
    }

    private static int build(CommandSourceStack src, BlockPos pos, Direction dir0) {
        final Direction dir = (dir0 == null || dir0.getAxis().isVertical()) ? Direction.EAST : dir0;
        ServerLevel level = src.getLevel();
        // deck level: one block above the water surface block nearest the given position
        int y = pos.getY();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(pos.getX() + dir.getStepX() * 20, y + 12, pos.getZ() + dir.getStepZ() * 20);
        for (int i = 0; i < 30; i++) {
            if (level.getFluidState(p).is(FluidTags.WATER) && level.getFluidState(p.above()).isEmpty()) { y = p.getY() + 1; break; }
            p.move(0, -1, 0);
        }
        new PortBuilder(level, null, pos, dir, y).build((k, bp) -> PortBuilder.spawnNpc(level, k, bp));
        PortBuilder.blendLand(level, PortBuilder.blendBounds(pos, dir, y), pos, dir, y);
        NavalData.get(level).registerPort(pos, dir, y);
        src.sendSuccess(() -> Component.literal("Port built at " + pos.toShortString() + " facing " + dir.getName()), true);
        return 1;
    }
}
