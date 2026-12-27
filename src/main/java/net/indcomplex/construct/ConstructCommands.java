/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /indc construct test|wall|demo|upgrade|jobs (operators). Everything is free and instant. */
final class ConstructCommands {
    private ConstructCommands() {}

    static void register(RegisterCommandsEvent e) {
        var test = Commands.literal("test").then(Commands.argument("id", StringArgumentType.word())
                .executes(c -> test(c.getSource(), StringArgumentType.getString(c, "id"), 1))
                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                        .executes(c -> test(c.getSource(), StringArgumentType.getString(c, "id"), IntegerArgumentType.getInteger(c, "tier")))));
        var wall = Commands.literal("wall").then(Commands.argument("kind", StringArgumentType.word()).then(Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                .then(Commands.argument("x1", IntegerArgumentType.integer()).then(Commands.argument("z1", IntegerArgumentType.integer())
                        .then(Commands.argument("x2", IntegerArgumentType.integer()).then(Commands.argument("z2", IntegerArgumentType.integer())
                                .executes(c -> wall(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "tier"),
                                        IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "z1"), IntegerArgumentType.getInteger(c, "x2"), IntegerArgumentType.getInteger(c, "z2")))))))));
        var demo = Commands.literal("demo").executes(c -> demo(c.getSource()));
        var up = Commands.literal("upgrade").then(Commands.argument("job", IntegerArgumentType.integer(1)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            return say(c.getSource(), Jobs.upgrade(p, IntegerArgumentType.getInteger(c, "job"), true), "upgrade started");
        }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("construct").then(test).then(wall).then(demo).then(up)));
    }

    private static int say(CommandSourceStack s, Jobs.Result r, String ok) {
        if (r.error() != null) { s.sendFailure(Component.literal("[construct] " + r.error())); net.indcomplex.IndComplex.LOG.info("[construct] refused: {}", r.error()); return 0; }
        s.sendSuccess(() -> Component.literal("[construct] " + ok + " (#" + r.site().id + ")."), false);
        return 1;
    }

    private static String firmFor(Catalogue.Piece p) { return p != null && !p.fort() ? "ironbridge_construction" : "bastion_works"; }

    private static int test(CommandSourceStack s, String id, int tier) throws CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        HitResult hit = p.pick(96, 1f, false);
        if (hit.getType() == HitResult.Type.MISS) { s.sendFailure(Component.literal("[construct] Look at the ground where it should go.")); return 0; }
        BlockPos at = BlockPos.containing(hit.getLocation());
        Direction f = p.getDirection();   // the front of the building faces the player
        int rot = switch (f.getOpposite()) { case WEST -> 1; case NORTH -> 2; case EAST -> 3; default -> 0; };
        return say(s, Jobs.order(p, firmFor(Catalogue.piece(id)), id, tier - 1, 0, rot, at.getX(), at.getZ(), true, true), "built " + id);
    }

    private static int wall(CommandSourceStack s, String kind, int tier, int x1, int z1, int x2, int z2) throws CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        return say(s, Jobs.orderWall(p, "bastion_works", kind, tier - 1, x1, z1, x2, z2, null, true, true), "wall built");
    }

    /** A 4x4 chunk territory round the player with walls, one gate, two towers, an ammo dump, a command post and a pit. */
    private static int demo(CommandSourceStack s) throws CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        ServerLevel lv = p.server.overworld();
        if (p.level() != lv) { s.sendFailure(Component.literal("[construct] Overworld only.")); return 0; }
        ChunkPos c = new ChunkPos(p.blockPosition());
        String why = LandGrantItem.claim(p, c, -2, 1, true);
        if (why != null && !why.startsWith("All of")) { s.sendFailure(Component.literal("[construct] " + why)); return 0; }
        // the middle of the 64 x 64 square
        int mx = c.getMinBlockX(), mz = c.getMinBlockZ(), r = 27, ok = 0;
        ok += say(s, Jobs.order(p, "bastion_works", "command_post", 1, 0, 0, mx, mz - 14, true, true), "security office");
        ok += say(s, Jobs.order(p, "bastion_works", "ammo_dump", 1, 0, 0, mx - 14, mz + 4, true, true), "ammo dump");
        ok += say(s, Jobs.order(p, "bastion_works", "pit_sandbag", 1, 0, 0, mx + 14, mz + 4, true, true), "pit");
        ok += say(s, Jobs.order(p, "bastion_works", "watchtower", 1, 0, 0, mx - 20, mz + 19, true, true), "tower");
        ok += say(s, Jobs.order(p, "bastion_works", "watchtower", 1, 0, 0, mx + 20, mz + 19, true, true), "tower");
        // two L-shaped runs close the square; the gate is in the south side
        BlockPos south = new BlockPos(mx, p.getBlockY(), mz + r);
        ok += say(s, Jobs.orderWall(p, "bastion_works", "hesco", 0, mx - r, mz + r, mx + r, mz - r, south, true, true), "south and east wall");
        ok += say(s, Jobs.orderWall(p, "bastion_works", "hesco", 0, mx + r, mz - r, mx - r, mz + r, Plans.NO_GATE, true, true), "north and west wall");
        p.teleportTo(mx + 0.5, Plans.ground(lv, mx, mz + 8) + 1, mz + 8.5);
        net.indcomplex.IndComplex.LOG.info("[construct] demo: {} of 7 built, centre {} {}", ok, mx, mz);
        return ok;
    }
}
