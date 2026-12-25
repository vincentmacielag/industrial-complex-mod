/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev commands (op): /indc space fly [plan], list, clear. A dev flight has no vehicle and no pay. */
final class SpaceCommands {
    private SpaceCommands() {}

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("space")
                .then(Commands.literal("fly").executes(c -> fly(c.getSource(), Profiles.HOP))
                        .then(Commands.argument("plan", StringArgumentType.word()).executes(c -> fly(c.getSource(), StringArgumentType.getString(c, "plan")))))
                .then(Commands.literal("list").executes(c -> {
                    SpaceData d = SpaceData.get(c.getSource().getServer());
                    say(c.getSource(), "Pieces " + d.pieces().size() + ", vehicles " + d.vehicles.size() + ", flights " + d.flights.size() + (d.broken() ? " (DATA UNREADABLE)" : ""));
                    long now = c.getSource().getServer().overworld().getGameTime();
                    for (Flight f : d.flights.values()) say(c.getSource(), f.profile + " " + f.state + " t=" + (now - f.startTick) + " at " + f.mountPos.toShortString());
                    return 1;
                }))
                .then(Commands.literal("clear").executes(c -> {
                    SpaceData d = SpaceData.get(c.getSource().getServer());
                    int n = d.flights.size();
                    d.flights.values().removeIf(f -> f.vehicleIds.isEmpty());   // dev flights only
                    d.changed();
                    say(c.getSource(), "Removed " + (n - d.flights.size()) + " test flights.");
                    return 1;
                }))));
    }

    private static int fly(CommandSourceStack src, String plan) {
        if (Profiles.get(plan) == null) { say(src, "No flight plan called " + plan + ". Plans: " + String.join(", ", Profiles.ids())); return 0; }
        SpaceData d = SpaceData.get(src.getServer());
        if (d.broken()) { say(src, "Space data could not be read; see the server log."); return 0; }
        Flight f = new Flight();
        BlockPos at = BlockPos.containing(src.getPosition()).offset(12, -1, 0);
        f.mountPos = at;
        f.padPos = at.offset(30, 4, 0);
        f.profile = plan;
        // a site built here is used: its owner (so the tower and arms move), its tower for a big plan, else its landing pad
        SiteRec mount = d.piece(at);
        boolean big = Big.isProfile(plan);
        for (SiteRec r : d.pieces())
            if (r.piece().equals(big ? Big.TOWER : "landing_pad") && r.pos().closerThan(at, big ? 16 : 80) && (!big || d.piece(r.pos().below()) == null)) f.padPos = r.pos();
        f.startTick = src.getServer().overworld().getGameTime() + Flight.COUNTDOWN_TICKS;
        if (src.getEntity() != null) { f.launcher = src.getEntity().getUUID(); f.owner = "p:" + f.launcher; }
        if (mount != null) f.owner = mount.owner();
        d.flights.put(f.id, f);
        d.changed();
        say(src, "Test flight " + plan + " lifts off from " + at.toShortString() + " in 10 s.");
        return 1;
    }
    private static void say(CommandSourceStack s, String m) { s.sendSuccess(() -> Component.literal(m), false); }
}
