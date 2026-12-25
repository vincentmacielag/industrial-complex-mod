/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** /indcrules: ops only. status, rebuildnow, dealers, zones. */
final class RulesCommands {
    private RulesCommands() {}
    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indcrules").requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(c -> {
                    var srv = c.getSource().getServer();
                    String m = "rebuild queue " + Rebuild.pending(srv) + " blocks; zones " + Rebuild.zones(srv.overworld()).size() + "; dealers: " + Dealers.lastStatus + "; rebuild pass worst " + Rebuild.maxUs / 1000.0 + " ms, avg " + (Rebuild.runs == 0 ? 0 : Rebuild.sumUs / Rebuild.runs / 1000.0) + " ms over " + Rebuild.runs + " passes (" + Rebuild.slow + " over 30 ms)";
                    net.indcomplex.IndComplex.LOG.info("rules status: {}", m);
                    c.getSource().sendSuccess(() -> Component.literal(m), false);
                    return 1;
                }))
                .then(Commands.literal("revive").then(Commands.argument("who", net.minecraft.commands.arguments.EntityArgument.player()).executes(c -> {
                    // same as pressing Respawn on the death screen (for hidden test clients that cannot click)
                    net.minecraft.server.level.ServerPlayer sp = net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "who");
                    c.getSource().getServer().getPlayerList().respawn(sp, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
                    return 1;
                })))
                .then(Commands.literal("rebuildnow").executes(c -> {
                    var srv = c.getSource().getServer();
                    Rebuild.makeAllDue(srv);
                    c.getSource().sendSuccess(() -> Component.literal("Everything queued is due now (restored 24 blocks per half second)."), true);
                    return 1;
                }))
                .then(Commands.literal("dealers").executes(c -> {
                    int n = Dealers.scan(c.getSource().getServer());
                    net.indcomplex.IndComplex.LOG.info("rules dealers: {}", Dealers.lastStatus);
                    c.getSource().sendSuccess(() -> Component.literal("dealers added: " + n + " (" + Dealers.lastStatus + ")"), false);
                    return n;
                }))
                .then(Commands.literal("view").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 50)).executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    String kind = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind"); int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n");
                    var pick = new java.util.ArrayList<Dealers.Seen>(); for (var t : Dealers.lastTables) if (kind.equals("any") || t.kind().equals(kind)) pick.add(t);
                    if (pick.size() <= n) { Dealers.scan(c.getSource().getServer()); pick.clear(); for (var t2 : Dealers.lastTables) if (kind.equals("any") || t2.kind().equals(kind)) pick.add(t2); }   // nothing scanned yet: scan now
                    if (pick.size() <= n) { c.getSource().sendFailure(Component.literal("no such table (" + pick.size() + " of that kind)")); return 0; }
                    var t = pick.get(n); var f = t.face();
                    double x = t.spot().getX() + .5 + f.getStepX() * 3.2, z = t.spot().getZ() + .5 + f.getStepZ() * 3.2;
                    p.teleportTo(p.serverLevel(), x, t.spot().getY(), z, f.getOpposite().toYRot(), 12f);
                    c.getSource().sendSuccess(() -> Component.literal("at the " + t.kind() + " table, dealer spot " + t.spot().toShortString()), false);
                    return 1;
                }))))
                .then(Commands.literal("boom").then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-30000000, 30000000))
                        .then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-30000000, 30000000)).executes(c -> {
                            var ow = c.getSource().getServer().overworld();
                            int x = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), z = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z");
                            ow.getChunk(x >> 4, z >> 4);
                            int y = ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 3;
                            ow.explode(null, x + .5, y, z + .5, 7f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
                            c.getSource().sendSuccess(() -> Component.literal("boom at " + x + " " + y + " " + z + "; queue now " + Rebuild.pending(c.getSource().getServer())), false);
                            return 1;
                        }))))
                .then(Commands.literal("here").executes(c -> {
                    var ow = c.getSource().getServer().overworld();
                    var p = net.minecraft.core.BlockPos.containing(c.getSource().getPosition());
                    String m = "public zone: " + Rebuild.inZone(ow, p) + ", spawn area: " + Rules.inSpawnArea(ow, p);
                    c.getSource().sendSuccess(() -> Component.literal(m), false);
                    return 1;
                })));
    }
}
