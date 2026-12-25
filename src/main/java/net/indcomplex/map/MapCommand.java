/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** /indcmap list [kind] | tp <site id> | status | starts x0 z0 x1 z1 : find the places of the nations map (operators only). */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class MapCommand {
    private MapCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcmap").requires(s -> s.hasPermission(2))
                .then(Commands.literal("list").executes(c -> list(c.getSource(), null))
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("capital", "town", "estate", "colony", "outpost", "hamlet", "insurgent_city", "insurgent_village", "insurgent_camp"), b))
                                .executes(c -> list(c.getSource(), StringArgumentType.getString(c, "kind")))))
                .then(Commands.literal("tp").then(Commands.argument("id", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(NationMap.get().byId.keySet(), b))
                        .executes(c -> tp(c.getSource(), StringArgumentType.getString(c, "id")))))
                .then(Commands.literal("build").then(Commands.argument("id", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(NationMap.get().byId.keySet(), b))
                        .executes(c -> { net.indcomplex.factions.MapSites.force(StringArgumentType.getString(c, "id")); c.getSource().sendSuccess(() -> Component.literal("queued"), false); return 1; })))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("starts").then(Commands.argument("x0", IntegerArgumentType.integer()).then(Commands.argument("z0", IntegerArgumentType.integer())
                        .then(Commands.argument("x1", IntegerArgumentType.integer()).then(Commands.argument("z1", IntegerArgumentType.integer()).executes(c -> {
                            String no = StructureScan.start(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "x0"), IntegerArgumentType.getInteger(c, "z0"),
                                    IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "z1"));
                            if (no != null) { c.getSource().sendFailure(Component.literal(no)); return 0; }
                            c.getSource().sendSuccess(() -> Component.literal("scanning; the log says when world/indc_starts.jsonl is finished"), true);
                            return 1; })))))));
    }

    private static int list(CommandSourceStack src, String kind) {
        ServerLevel ow = src.getServer().overworld();
        NationMap m = NationMap.of(ow);
        if (m == null) { src.sendFailure(Component.literal("This world was not made with the Nations Map preset.")); return 0; }
        MapState st = MapState.get(ow);
        int n = 0;
        for (NationMap.Site s : m.sites) {
            if (kind != null && !s.kind().equals(kind)) continue;
            if (kind == null && !s.kind().equals("capital")) continue;
            n++;
            String line = s.id() + ": " + s.name() + " (" + s.kind() + (s.variant().isEmpty() ? "" : " " + s.variant()) + ") " + s.x() + " " + s.y() + " " + s.z() + (st.built.contains(s.id()) ? "" : "  [not built yet]");
            src.sendSuccess(() -> Component.literal(line), false);
        }
        final int cnt = n;
        src.sendSuccess(() -> Component.literal(cnt + " shown. /indcmap list <kind>, /indcmap tp <id>"), false);
        return n;
    }

    private static int tp(CommandSourceStack src, String id) {
        ServerLevel ow = src.getServer().overworld();
        NationMap m = NationMap.of(ow);
        if (m == null) { src.sendFailure(Component.literal("This world was not made with the Nations Map preset.")); return 0; }
        NationMap.Site s = m.byId.get(id);
        if (s == null) { src.sendFailure(Component.literal("No such site: " + id)); return 0; }
        ServerPlayer p;
        try { p = src.getPlayerOrException(); } catch (Exception ex) { src.sendFailure(Component.literal("Players only.")); return 0; }
        net.indcomplex.core.CalmTeleport.teleport(p, ow, s.x() + 0.5, s.y() + 60, s.z() + 70.5, p.getYRot(), 25f);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 400, 0));
        src.sendSuccess(() -> Component.literal("Teleported above " + s.name() + " (" + s.x() + " " + s.z() + ")."), false);
        return 1;
    }

    private static int status(CommandSourceStack src) {
        ServerLevel ow = src.getServer().overworld();
        NationMap m = NationMap.of(ow);
        if (m == null) { src.sendFailure(Component.literal("This world was not made with the Nations Map preset.")); return 0; }
        MapState st = MapState.get(ow);
        long sites = m.sites.stream().filter(s -> st.built.contains(s.id())).count(), roads = m.roads.stream().filter(r -> st.built.contains(r.id())).count();
        src.sendSuccess(() -> Component.literal("Nations map: " + sites + "/" + m.sites.size() + " sites built, " + roads + "/" + m.roads.size() + " roads built. " + net.indcomplex.factions.MapSites.describe()), false);
        for (String line : net.indcomplex.factions.MapSites.stopped()) src.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }
}
