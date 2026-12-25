/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Checks;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.UUID;

public final class Giveback {
    private Giveback() {}

    static {
        Checks.add("giveback", r -> {
            MinecraftServer s = r.server;
            UUID id = UUID.fromString("0f5c2a10-6e2b-4c1d-9a3e-91c0de000363");
            EconData d = EconData.get(s);
            FactionData f = FactionData.get(s.overworld());
            d.rep.put(id, 495);
            r.check("giveback: reputation is added past 500", addRep(s, id, 18)[1] == 513 && d.rep(id) == 513, "" + d.rep(id));
            f.setStanding(id, "verdant", -20);
            r.check("giveback: standing is added", addStanding(s, id, "verdant", 8)[1] == -12 && f.getStanding(id, "verdant") == -12, "" + f.getStanding(id, "verdant"));
            f.setStanding(id, "verdant", 95);
            r.check("giveback: standing stays in the normal range", addStanding(s, id, "verdant", 50)[1] == 100, "" + f.getStanding(id, "verdant"));
            r.check("giveback: an unknown name is refused", find(s, "no_such_player_x9") == null && find(s, UUID.randomUUID().toString()) == null, "");
            r.check("giveback: a player with money on record is found by uuid", bankedFind(s, d, id), "");
            d.rep.remove(id);
            f.standing.remove(id);
            d.setDirty(); f.setDirty();
            r.done();
        });
    }

    private static boolean bankedFind(MinecraftServer s, EconData d, UUID id) {
        Long had = d.bal.put(id, 1L);
        GameProfile p = find(s, id.toString());
        if (had == null) d.bal.remove(id); else d.bal.put(id, had);
        return p != null && p.getId().equals(id);
    }

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("giveback").requires(s -> s.hasPermission(4))
                .then(Commands.literal("rep").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("points", IntegerArgumentType.integer(1, 100)).executes(c ->
                                rep(c.getSource(), StringArgumentType.getString(c, "player"), IntegerArgumentType.getInteger(c, "points"))))))
                .then(Commands.literal("standing").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("points", IntegerArgumentType.integer(1, 50)).executes(c ->
                                standing(c.getSource(), StringArgumentType.getString(c, "player"), StringArgumentType.getString(c, "nation"), IntegerArgumentType.getInteger(c, "points")))))))));
    }

    /** By name or uuid, online or not: only somebody this world has a money or reputation record of (or who is on now); null = nobody. */
    static GameProfile find(MinecraftServer s, String who) {
        var online = s.getPlayerList().getPlayerByName(who);
        if (online != null) return online.getGameProfile();
        var cache = s.getProfileCache();
        GameProfile p = null;
        if (who.length() == 36) {
            try {
                UUID id = UUID.fromString(who);
                p = (cache == null ? java.util.Optional.<GameProfile>empty() : cache.get(id)).orElse(new GameProfile(id, who));
            } catch (IllegalArgumentException x) { return null; }
        } else if (cache != null) p = cache.get(who).orElse(null);
        if (p == null) return null;
        EconData d = EconData.get(s);
        return d.bal.containsKey(p.getId()) || d.rep.containsKey(p.getId()) || s.getPlayerList().getPlayer(p.getId()) != null ? p : null;
    }

    /** Before and after. */
    static int[] addRep(MinecraftServer s, UUID id, int points) {
        EconData d = EconData.get(s);
        int before = d.rep(id);
        d.rep.put(id, before + points);
        d.setDirty();
        return new int[]{before, before + points};
    }

    static int[] addStanding(MinecraftServer s, UUID id, String nation, int points) {
        FactionData f = FactionData.get(s.overworld());
        return new int[]{f.getStanding(id, nation), f.addStanding(id, nation, points)};
    }

    private static int rep(CommandSourceStack src, String who, int points) {
        GameProfile p = find(src.getServer(), who);
        if (p == null) { src.sendFailure(Component.literal("No player \"" + who + "\" has been seen here.")); return 0; }
        int[] v = addRep(src.getServer(), p.getId(), points);
        src.sendSuccess(() -> Component.literal(p.getName() + " (" + p.getId() + ") reputation " + v[0] + " -> " + v[1]), true);
        return 1;
    }

    private static int standing(CommandSourceStack src, String who, String nation, int points) {
        if (Nation.get(nation) == null) { src.sendFailure(Component.literal("Unknown nation: " + nation)); return 0; }
        GameProfile p = find(src.getServer(), who);
        if (p == null) { src.sendFailure(Component.literal("No player \"" + who + "\" has been seen here.")); return 0; }
        nation = Nation.get(nation).id();
        String n = nation;
        int[] v = addStanding(src.getServer(), p.getId(), n, points);
        src.sendSuccess(() -> Component.literal(p.getName() + " (" + p.getId() + ") " + n + " standing " + v[0] + " -> " + v[1]), true);
        return 1;
    }
}
