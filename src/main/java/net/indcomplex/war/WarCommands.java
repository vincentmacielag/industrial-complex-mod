/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.indcomplex.compound.Compounds;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class WarCommands {
    private WarCommands() {}

    static void register(RegisterCommandsEvent e) {
        var war = Commands.literal("war")
                .then(Commands.literal("test").then(Commands.argument("source", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Director.sources(), b))
                        .then(Commands.argument("stage", IntegerArgumentType.integer(1, 4)).executes(c -> test(c)))))
                .then(Commands.literal("status").executes(c -> status(c)))
                .then(Commands.literal("end").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Raid r = Director.raid(p.getUUID());
                    if (r == null) return reply(c, "No raid running.");
                    if (r.war) WarData.get(p.server).of(p.getUUID()).war = null;
                    Director.win(r, p, "Ended by operator.");
                    return 1;
                }))
                .then(Commands.literal("reset").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Raid r = Director.raid(p.getUUID());
                    if (r != null) Director.abort(r, p.server);
                    WarData data = WarData.get(p.server);
                    WarData.P old = data.of(p.getUUID()), fresh = new WarData.P();
                    Director.restore(p.server, old, 0);
                    fresh.posts.addAll(old.posts);
                    data.players.put(p.getUUID(), fresh); data.setDirty();
                    ThreatData threat = ThreatData.get(p.server); Threat.done(p, threat.of(p.getUUID())); threat.setDirty();
                    Director.sync(p, false);
                    return reply(c, "War data reset.");
                }))
                .then(Commands.literal("lose").executes(c -> {     // test: break up to 12 fort blocks near you, then lose the raid
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Raid r = Director.raid(p.getUUID());
                    if (r == null) return reply(c, "No raid running.");
                    int n = 0;
                    for (net.minecraft.core.BlockPos q : net.minecraft.core.BlockPos.betweenClosed(p.blockPosition().offset(-8, -2, -8), p.blockPosition().offset(8, 6, 8)))
                        if (n < 12 && p.serverLevel().getBlockState(q).is(Compounds.FORTIFICATION)) { Director.breakBlock(p.serverLevel(), p.getUUID(), q.immutable()); n++; }
                    Director.lose(r, p, "Test: " + n + " blocks broken.");
                    return status(c);
                }))
                .then(Commands.literal("offer").executes(c -> {    // test: the enemy in a war offers to surrender
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    WarData.P d = WarData.get(p.server).of(p.getUUID());
                    if (d.war == null) { d.war = new WarData.War(); d.war.source = "black_ledger"; d.war.kind = Director.kindOf("black_ledger"); }
                    d.war.state = 2; d.war.offerAt = p.serverLevel().getGameTime(); d.surrenderCash = 5000;
                    Director.sync(p, false);
                    return reply(c, "Surrender offer from " + d.war.source);
                }))
                .then(Commands.literal("act").then(Commands.argument("action", StringArgumentType.word()).executes(c -> act(c, ""))
                        .then(Commands.argument("who", StringArgumentType.word()).executes(c -> act(c, StringArgumentType.getString(c, "who"))))))
                .then(Commands.literal("testdeed").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    PropertyData d = PropertyData.get(p.server.overworld());
                    ChunkPos cp = new ChunkPos(p.blockPosition());
                    int n = 0;
                    for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
                        ChunkPos at = new ChunkPos(cp.x + a, cp.z + b);
                        if (d.claimAt(at.getMiddleBlockX(), at.getMiddleBlockZ()) != null) continue;
                        Claim cl = new Claim(Claim.Kind.DEED, d.nextDeed++);
                        cl.x0 = at.getMinBlockX(); cl.z0 = at.getMinBlockZ(); cl.x1 = at.getMaxBlockX(); cl.z1 = at.getMaxBlockZ();
                        cl.owner = p.getUUID(); cl.ownerName = p.getGameProfile().getName();
                        d.deeds.add(cl); n++;
                    }
                    d.setDirty();
                    return reply(c, "Claimed " + n + " test chunks.");
                }));
        war.then(Threat.admin());
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(war));
    }

    private static int test(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String why = Director.start(p, StringArgumentType.getString(c, "source"), false, true, IntegerArgumentType.getInteger(c, "stage"), 5);
        return why == null ? 1 : reply(c, why);
    }
    private static int act(CommandContext<CommandSourceStack> c, String who) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Director.act(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "action"), who);
        return status(c);
    }
    private static int status(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Raid r = Director.raid(p.getUUID());
        WarData.P d = WarData.get(p.server).of(p.getUUID());
        String s = "[war] status raid=" + (r == null ? "none" : r.source + " phase=" + r.phase + " stage=" + r.stage + " units=" + r.units.size() + " down=" + r.down.size() + " hold=" + r.hold)
                + " defense=" + Compounds.defenseRating(p.server.overworld(), p.getUUID()) + " ledger=" + d.ledger.size() + " bill=" + d.repairBill + " w/l=" + d.wins + "/" + d.losses;
        com.mojang.logging.LogUtils.getLogger().info(s);
        return reply(c, s);
    }
    private static int reply(CommandContext<CommandSourceStack> c, String s) {
        c.getSource().sendSuccess(() -> Component.literal(s), false);
        return 1;
    }
}
