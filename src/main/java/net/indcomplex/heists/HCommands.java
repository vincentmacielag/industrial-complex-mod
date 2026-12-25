/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Locale;

/** /indcheists site <bank|casino|branch|west> <nation> <pos> [dir] | respawn [force] | info | scan */
public final class HCommands {
    private HCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indcheists").requires(s -> s.hasPermission(2))
            .then(Commands.literal("site")
                .then(Commands.argument("kind", StringArgumentType.word())
                    .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(new String[]{"bank", "casino", "branch", "west"}, b))
                    .then(Commands.argument("nation", StringArgumentType.word())
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                            .executes(c -> site(c.getSource(), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "nation"), BlockPosArgument.getBlockPos(c, "pos"), "south"))
                            .then(Commands.argument("front", StringArgumentType.word())
                                .executes(c -> site(c.getSource(), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "nation"), BlockPosArgument.getBlockPos(c, "pos"), StringArgumentType.getString(c, "front"))))))))
            .then(Commands.literal("respawn")
                .executes(c -> respawn(c.getSource(), false))
                .then(Commands.literal("force").executes(c -> respawn(c.getSource(), true))))
            .then(Commands.literal("info").executes(c -> info(c.getSource())))
            .then(Commands.literal("kill").executes(c -> killGuards(c.getSource()))));
    }

    static int site(CommandSourceStack src, String kind, String nation, BlockPos pos, String front) {
        ServerLevel lv = src.getLevel();
        String n = nation.toLowerCase(Locale.ROOT);
        Design des = switch (kind) {
            case "casino" -> n.equals("red_mesa") ? Casinos.redMesa() : Casinos.valemont();
            case "branch" -> Sites2.branchFor(n, false);
            case "west" -> Banks.west("bank_west_" + n, "Copperhead Gulch", "Bank & Trust");
            default -> Sites2.bankFor(n);
        };
        int sq = Math.max(des.sx(), des.sz());
        Direction f = Direction.byName(front.toLowerCase(Locale.ROOT));
        if (f == null || f.getAxis().isVertical()) f = Direction.SOUTH;
        int gy = Lots.ground(lv, pos.getX(), pos.getZ(), null);
        if (gy == Integer.MIN_VALUE) gy = pos.getY() - 1;
        Lots.Lot lot = new Lots.Lot(pos.getX() - sq / 2, pos.getZ() - sq / 2, gy, f, new net.minecraft.world.level.levelgen.structure.BoundingBox(pos.getX() - sq / 2, gy - 8, pos.getZ() - sq / 2, pos.getX() + sq / 2, gy + 40, pos.getZ() + sq / 2));
        Jobs.queue(lv, des, lot, sq, n, des.title(), "cmd:" + System.nanoTime());
        src.sendSuccess(() -> Component.literal("Building " + des.title() + " (" + sq + "x" + sq + "), over " + Math.max(1, (sq / 16 + 1) * (sq / 16 + 1)) + " ticks."), true);
        return 1;
    }

    static int respawn(CommandSourceStack src, boolean force) {
        var server = src.getServer();
        HeistData d = HeistData.get(server);
        long now = server.overworld().getGameTime();
        int aged = 0;
        if (!force) for (HeistData.Post p : d.posts) if (p.missingSince >= 0) { p.missingSince = now - HConfig.respawnTicks() - 1; aged++; }
        int made = GuardPosts.step(server, force);
        // step(false) also marks fresh misses; run once more so just-aged posts that were detected now are handled
        int left = GuardPosts.missing(server);
        src.sendSuccess(() -> Component.literal("Respawn: replaced " + made + " guards, " + left + " still missing (waiting on chunk loaded / wanted player nearby / alarm)."), true);
        return made;
    }

    static int killGuards(CommandSourceStack src) {
        int n = 0;
        for (var e : src.getLevel().getAllEntities()) if (e instanceof net.indcomplex.security.SecurityGuard g && g.getOwnerId() == null && g.distanceToSqr(src.getPosition()) < 80 * 80) { g.kill(); n++; }
        src.sendSuccess(() -> Component.literal("Killed nearby site guards (their posts will refill after the respawn delay)."), true);
        return n;
    }

    static int info(CommandSourceStack src) {
        var server = src.getServer();
        HeistData d = HeistData.get(server);
        int banks = 0, casinos = 0, branches = 0;
        for (HeistData.Site s : d.sites) { if (s.kind().equals("casino")) casinos++; else if (s.kind().equals("branch")) branches++; else banks++; }
        int b = banks, c = casinos, br = branches;
        src.sendSuccess(() -> Component.literal("Heists: " + b + " banks, " + br + " branch banks, " + c + " casinos built; " + d.posts.size() + " guard posts (" + GuardPosts.missing(server) + " missing); build queue " + Jobs.queued() + ", pending lots " + Heists.PENDING.size()
            + "; respawn delay " + HConfig.respawnTicks() + " ticks."), false);
        for (HeistData.Site s : d.sites) src.sendSuccess(() -> Component.literal(" - " + s.name() + " [" + s.kind() + "] " + s.pos().toShortString()), false);
        return 1;
    }
}
