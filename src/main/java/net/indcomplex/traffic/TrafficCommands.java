/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.traffic;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.factions.Nation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

final class TrafficCommands {
    private TrafficCommands() {}

    static void register(RegisterCommandsEvent e) {
        var nationArg = Commands.argument("nation", StringArgumentType.word()).suggests((c, b) -> {
            List<String> l = new ArrayList<>(); for (Nation n : Nation.list()) l.add(n.id()); l.add("test");
            return SharedSuggestionProvider.suggest(l, b);
        });
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("traffic")
                        .then(Commands.literal("spawn").then(Commands.argument("n", IntegerArgumentType.integer(1, 60)).executes(c -> spawn(c.getSource(), IntegerArgumentType.getInteger(c, "n"), -1))
                                .then(Commands.argument("kind", IntegerArgumentType.integer(0, Kinds.COUNT - 1)).executes(c -> spawn(c.getSource(), IntegerArgumentType.getInteger(c, "n"), IntegerArgumentType.getInteger(c, "kind"))))))
                        .then(Commands.literal("roads").executes(c -> roads(c.getSource())))
                        .then(Commands.literal("buildroad").executes(c -> build(c.getSource())))
                        .then(Commands.literal("clear").executes(c -> clear(c.getSource()))))
                .then(Commands.literal("supply").executes(c -> supplyAll(c.getSource()))
                        .then(nationArg.executes(c -> supply(c.getSource(), StringArgumentType.getString(c, "nation")))
                                .then(Commands.literal("set").then(Commands.argument("v", DoubleArgumentType.doubleArg(0, 1)).executes(c -> setSupply(c.getSource(), StringArgumentType.getString(c, "nation"), DoubleArgumentType.getDouble(c, "v")))))))
                .then(Commands.literal("convoy").then(Commands.argument("nation", StringArgumentType.word()).suggests((c, b) -> {
                    List<String> l = new ArrayList<>(); for (Nation n : Nation.list()) l.add(n.id()); l.add("test");
                    return SharedSuggestionProvider.suggest(l, b);
                }).executes(c -> convoy(c.getSource(), StringArgumentType.getString(c, "nation"))))));
    }

    private static int spawn(CommandSourceStack s, int n, int kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        int made = TrafficManager.spawnNear(p.serverLevel(), p, n, kind);
        s.sendSuccess(() -> Component.literal("traffic: spawned " + made + " of " + n + (made == 0 ? " (no road near you: /indc traffic buildroad, or find a highway)" : "")), false);
        return made;
    }
    private static int roads(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        RoadNet net = RoadNet.get(p.serverLevel());
        int hw = 0, st = 0, te = 0;
        for (RoadNet.Road r : net.roads) { if (r.kind == RoadNet.HIGHWAY) hw++; else if (r.kind == RoadNet.STREET) st++; else te++; }
        RoadNet.Hit h = net.nearest(p.getX(), p.getZ(), 5000);
        int civ = 0, cv = 0; for (TrafficVehicle v : TrafficVehicle.ALL) if (v.isConvoy()) cv++; else civ++;
        final int fhw = hw, fst = st, fte = te, fciv = civ, fcv = cv;
        String near = h == null ? "none" : net.roads.get(h.road()).label + " " + (int) h.dist() + " m away";
        s.sendSuccess(() -> Component.literal("roads: " + net.roads.size() + " (highway " + fhw + ", street " + fst + ", other " + fte + "), " + net.totalLength() + " m total. Nearest: " + near + ". Vehicles alive: " + fciv + " civilian, " + fcv + " convoy."), false);
        for (RoadNet.Road r : net.roads) {
            int links = net.links(r).size();
            s.sendSuccess(() -> Component.literal("  #" + r.id + " " + r.label + " [" + (r.kind == RoadNet.HIGHWAY ? "highway" : r.kind == RoadNet.STREET ? "street" : "test") + "] " + (int) r.len + " m, " + links + " links, from " + (int) r.x[0] + "," + (int) r.z[0]), false);
            if (r.id >= 11) break;
        }
        return net.roads.size();
    }
    private static int build(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        String m = TrafficManager.buildTestRoad(p.serverLevel(), p.blockPosition());
        s.sendSuccess(() -> Component.literal(m + " (building in slices)"), false);
        return 1;
    }
    private static int clear(CommandSourceStack s) {
        int n = 0;
        for (TrafficVehicle v : new ArrayList<>(TrafficVehicle.ALL)) if (!v.isConvoy()) { v.discard(); n++; }
        int cnt = n;
        s.sendSuccess(() -> Component.literal("traffic: removed " + cnt), false);
        return n;
    }
    private static String bar(double v) { int n = (int) Math.round(v * 10); return "#".repeat(n) + "-".repeat(10 - n) + " " + Math.round(v * 100) + "%"; }
    private static int supplyAll(CommandSourceStack s) {
        TrafficData d = TrafficData.get(s.getLevel());
        for (Nation n : Nation.list()) s.sendSuccess(() -> Component.literal("supply " + n.name() + ": " + bar(d.supplyOf(n.id()))), false);
        s.sendSuccess(() -> Component.literal("convoys on the road: " + d.convoys.stream().filter(c -> !c.arrived).count()), false);
        return 1;
    }
    private static int supply(CommandSourceStack s, String nation) {
        TrafficData d = TrafficData.get(s.getLevel());
        long cv = d.convoys.stream().filter(c -> !c.arrived && c.nation.equals(nation)).count();
        s.sendSuccess(() -> Component.literal("supply " + TrafficData.nationName(nation) + ": " + bar(d.supplyOf(nation)) + "  convoys on the road: " + cv), false);
        return 1;
    }
    private static int setSupply(CommandSourceStack s, String nation, double v) {
        TrafficData.get(s.getLevel()).setSupply(nation, v);
        return supply(s, nation);
    }
    private static int convoy(CommandSourceStack s, String nation) {
        ServerLevel ow = s.getServer().overworld();
        TrafficData d = TrafficData.get(ow);
        ServerPlayer p = s.getEntity() instanceof ServerPlayer sp ? sp : null;
        boolean test = nation.equals("test");
        String res = d.launch(ow, test ? "ostrand" : nation, test, p);
        s.sendSuccess(() -> Component.literal("convoy: " + res), false);
        return 1;
    }
}
