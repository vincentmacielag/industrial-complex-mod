/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Nation;
import net.indcomplex.military.MilData;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class Goto {
    private Goto() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("goto").executes(c -> list(c.getSource()))
                        .then(Commands.argument("nation", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Nation.ALL.keySet(), b))
                                .executes(c -> go(c.getSource(), StringArgumentType.getString(c, "nation"), "capital", 1))
                                .then(Commands.argument("what", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("capital", "base", "outpost"), b))
                                        .executes(c -> go(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "what"), 1))
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 20))
                                                .executes(c -> go(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "what"), IntegerArgumentType.getInteger(c, "n"))))))));
    }

    /** "red", "Red Mesa", "red-mesa" -> red_mesa. */
    private static Nation find(String s) {
        String k = s.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        Nation n = Nation.get(k);
        if (n != null) return n;
        for (Nation x : Nation.list()) if (x.id().startsWith(k)) return x;
        return null;
    }

    private static int list(CommandSourceStack src) {
        ServerLevel ow = src.getServer().overworld();
        FactionData fd = FactionData.get(ow);
        MilData md = MilData.get(ow);
        src.sendSuccess(() -> Component.literal("Nations (/indc goto <nation> [capital|base|outpost] [n]):"), false);
        for (Nation n : Nation.list()) {
            FactionData.Site c = fd.capital(n.id());
            int[] q = c == null ? Factions.queued(n.id(), "capital", 1) : null;
            MilData.Site b = base(md, n.id(), 1);
            int outs = outposts(fd, n.id()).size();
            String cap = c != null ? c.x() + " " + c.y() + " " + c.z() : q != null ? q[0] + " " + q[1] + " (being built)" : Factions.planning() ? "still being planned" : "none";
            String line = " " + n.id() + ": capital " + cap
                    + ", air base " + (b == null ? "comes after the capital" : b.center.getX() + " " + b.center.getY() + " " + b.center.getZ())
                    + ", " + outs + " outpost" + (outs == 1 ? "" : "s") + " built";
            src.sendSuccess(() -> Component.literal(line).withStyle(n.color()), false);
        }
        if (Factions.planning()) src.sendSuccess(() -> Component.literal("New world: it takes about 2 minutes to choose where the nations go, then it builds them one by one.").withStyle(ChatFormatting.GRAY), false);
        else if (Factions.queuedCount() > 0) src.sendSuccess(() -> Component.literal(Factions.queuedCount() + " sites and roads still being built. Goto still takes you to a capital's spot before it is built.").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static List<FactionData.Site> outposts(FactionData fd, String nation) {
        List<FactionData.Site> out = new ArrayList<>();
        for (FactionData.Site s : fd.sites) if (!s.capital() && s.nation().equals(nation)) out.add(s);
        return out;
    }

    private static MilData.Site base(MilData md, String nation, int n) {
        int i = 0;
        for (MilData.Site s : md.sites) if ("base".equals(s.kind) && nation.equals(s.nation) && ++i == n) return s;
        return null;
    }

    private static int go(CommandSourceStack src, String nationArg, String what, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Nation nation = find(nationArg);
        if (nation == null) { src.sendFailure(Component.literal("Unknown nation '" + nationArg + "'. Try: " + String.join(", ", Nation.ALL.keySet()))); return 0; }
        ServerLevel ow = src.getServer().overworld();
        FactionData fd = FactionData.get(ow);
        int x, y, z; String label;
        switch (what.toLowerCase(Locale.ROOT)) {
            case "capital", "city" -> {
                FactionData.Site c = fd.capital(nation.id());
                int[] q = c == null ? Factions.queued(nation.id(), "capital", 1) : null;
                if (c == null && q == null) { notYet(src, nation, "capital"); return 0; }
                if (c != null) { x = c.x(); y = c.y(); z = c.z(); label = nation.name() + " capital"; }
                else { x = q[0]; z = q[1]; y = ground(ow, x, z); label = nation.name() + " capital (still being built: it appears here within a few minutes)"; }
            }
            case "base", "airbase", "military" -> {
                MilData.Site b = base(MilData.get(ow), nation.id(), n);
                if (b == null) { notYet(src, nation, "air base"); return 0; }
                x = b.center.getX(); y = b.center.getY(); z = b.center.getZ(); label = b.name();
            }
            case "outpost", "town" -> {
                List<FactionData.Site> os = outposts(fd, nation.id());
                if (n <= os.size()) {
                    FactionData.Site o = os.get(n - 1);
                    x = o.x(); y = o.y(); z = o.z(); label = o.name() == null || o.name().isEmpty() ? nation.name() + " outpost " + n : o.name();
                } else {
                    int[] q = Factions.queued(nation.id(), "outpost", n - os.size());
                    if (q == null && os.isEmpty()) { notYet(src, nation, "outpost"); return 0; }
                    if (q == null) { src.sendFailure(Component.literal(nation.name() + " has " + os.size() + " outposts.")); return 0; }
                    x = q[0]; z = q[1]; y = ground(ow, x, z); label = nation.name() + " outpost " + n + " (still being built: it appears here later)";
                }
            }
            default -> { src.sendFailure(Component.literal("Use capital, base or outpost.")); return 0; }
        }
        double tx = x + 0.5, ty = y + 45, tz = z + 60.5;
        float pitch = (float) Math.toDegrees(Math.atan2(45, 60));
        p.teleportTo(ow, tx, ty, tz, 180f, pitch);   // yaw 180 = facing north, back toward the spot
        if (!p.isCreative() && !p.isSpectator()) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0));
        String msg = label + " at " + x + " " + y + " " + z;
        src.sendSuccess(() -> Component.literal(msg).withStyle(nation.color()), false);
        return 1;
    }

    private static void notYet(CommandSourceStack src, Nation n, String what) {
        String why = Factions.planning() ? " yet: a new world takes about 2 minutes to choose where the nations go, then builds them one by one. Try again in a minute."
                : what.equals("air base") ? " yet: it is placed right after its capital is built. Try again in a minute."
                : Factions.queuedCount() > 0 ? " yet: the world is still building its sites. Try again in a minute." : ".";
        src.sendFailure(Component.literal(n.name() + " has no " + what + why));
    }

    /** ground height at a spot that may not be generated yet (noise height, no chunk load) */
    private static int ground(ServerLevel ow, int x, int z) {
        return Math.max(net.indcomplex.core.ChunkGate.height(ow, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, x, z), net.indcomplex.core.ChunkGate.sea(ow));
    }
}
