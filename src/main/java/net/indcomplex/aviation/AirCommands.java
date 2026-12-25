/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /indc air list | open <id> | close <id> | place <id> [reset] | tp <id> | build <id|nearest> | status | spawn <civil_plane|private_jet|passenger_airliner> */
final class AirCommands {
    private AirCommands() {}

    static void register(RegisterCommandsEvent e) {
        LiteralArgumentBuilder<CommandSourceStack> air = Commands.literal("air")
                .then(Commands.literal("list").executes(c -> {
                    var sv = c.getSource().getServer();
                    for (Ap a : Airports.all()) {
                        int[] p = Airports.progress(sv, a);
                        AirData d = AirData.get(sv);
                        String why = d.held.get(a.id);
                        String state = !d.done.contains("open:" + a.id) ? "CLOSED" : why != null ? "HELD (" + why + ")" : d.done.contains("pass:" + a.id) ? "OPEN" : "OPEN, being checked or waiting for its check";
                        c.getSource().sendSuccess(() -> Component.literal(a.id + "  " + a.name + " (" + a.nation + ", " + (a.isPark() ? "park" : (a.intl() ? "intl" : "strip") + (a.park ? " + park" : "")) + ")  at " + a.cx() + " " + a.y + " " + a.cz() + "  [" + (d.placed.containsKey(a.id) ? "save" : "jar") + "]  built " + p[0] + "/" + p[1] + "  " + state), false);
                    }
                    return Airports.all().size(); }))
                .then(Commands.literal("tp").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Airports.all().stream().map(a -> a.id), b)).executes(c -> {
                    Ap a = find(c.getSource(), StringArgumentType.getString(c, "id"));
                    if (a == null) return 0;
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    BlockPos s = Airports.lay(a).stop;
                    p.teleportTo(p.server.overworld(), s.getX() + .5, s.getY() + 1, s.getZ() + .5, p.getYRot(), 0);
                    c.getSource().sendSuccess(() -> Component.literal("at " + a.name + (a.isPark() ? " (the end of its access road" : " (the terminal stop") + "; the airport builds as you arrive, or use /indc air build)"), false);
                    return 1; })))
                .then(Commands.literal("build").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Airports.all().stream().map(a -> a.id), b)).executes(c -> {
                    Ap a = find(c.getSource(), StringArgumentType.getString(c, "id"));
                    if (a == null) return 0;
                    if (!Airports.ready(c.getSource().getServer(), a)) { c.getSource().sendFailure(Component.literal(a.id + " is not open and checked (/indc air open " + a.id + ", then /indc air list)")); return 0; }
                    Airports.force(a);
                    c.getSource().sendSuccess(() -> Component.literal("building " + a.name + ": the chunks are requested nearest first and built over the next seconds (/indc air list shows progress)"), true);
                    return 1; })))
                .then(Commands.literal("open").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Airports.all().stream().map(a -> a.id), b)).executes(c -> {
                    Ap a = find(c.getSource(), StringArgumentType.getString(c, "id"));
                    if (a == null) return 0;
                    String no = Airports.open(c.getSource().getServer(), a);
                    if (no != null) { c.getSource().sendFailure(Component.literal(no)); return 0; }
                    c.getSource().sendSuccess(() -> Component.literal(a.id + " opened: the whole site is checked first, then built. Tickets and lots sell once the check passes (/indc air list)"), true);
                    return 1; })))
                .then(Commands.literal("close").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Airports.all().stream().map(a -> a.id), b)).executes(c -> {
                    Ap a = find(c.getSource(), StringArgumentType.getString(c, "id"));
                    if (a == null) return 0;
                    Airports.close(c.getSource().getServer(), a);
                    c.getSource().sendSuccess(() -> Component.literal(a.id + " closed: no building, no tickets, no lot sales. What stands stays."), true);
                    return 1; })))
                .then(Commands.literal("place").then(Commands.argument("id", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Airports.all().stream().map(a -> a.id), b))
                        .executes(c -> place(c.getSource(), StringArgumentType.getString(c, "id"), false))
                        .then(Commands.literal("reset").executes(c -> place(c.getSource(), StringArgumentType.getString(c, "id"), true)))))
                .then(Commands.literal("spawn").then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(AirCraft.IDS, b)).executes(c -> {
                    Player p = c.getSource().getPlayerOrException();
                    ServerLevel lv = c.getSource().getLevel();
                    var v = AirCraft.spawn(StringArgumentType.getString(c, "type"), lv, p.blockPosition().relative(p.getDirection(), 6), p.getYRot());
                    if (v == null) { c.getSource().sendFailure(Component.literal("types: civil_plane, private_jet, passenger_airliner")); return 0; }
                    c.getSource().sendSuccess(() -> Component.literal("spawned " + StringArgumentType.getString(c, "type") + " (right-click to board; W/S throttle, mouse to steer)"), false);
                    return 1; })));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(air));
    }

    private static int place(CommandSourceStack s, String id, boolean reset) {
        Ap a = Airports.byId(id);
        if (a == null) a = AirPark.stub(id);   // a park whose position comes from the file
        if (a == null) a = find(s, id);
        if (a == null) return 0;
        String no = Airports.place(s.getServer(), a, reset);
        if (no != null) { s.sendFailure(Component.literal(no)); return 0; }
        Ap now = Airports.byId(a.id);
        if (now == null) { s.sendSuccess(() -> Component.literal(id + " is gone: it was only in the file"), true); return 1; }
        s.sendSuccess(() -> Component.literal(now.id + " is now at " + now.cx() + " " + now.y + " " + now.cz() + (reset ? " (jar)" : " (save)") + ", closed: /indc air open " + now.id), true);
        return 1;
    }

    static Ap find(CommandSourceStack s, String id) {
        if (id.equals("nearest")) {
            try { return Airports.nearest(s.getPlayerOrException().blockPosition()); } catch (Exception ex) { s.sendFailure(Component.literal("run it as a player")); return null; }
        }
        Ap a = Airports.byId(id);
        if (a == null) s.sendFailure(Component.literal("no airport '" + id + "' (see /indc air list)"));
        return a;
    }
}
