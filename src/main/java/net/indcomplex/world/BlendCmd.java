/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.IndComplex;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/** Dev commands for Blend: /indcblend off|on (switch the airstrip wiring), ring X0 Z0 X1 Z1 Y (grade a test ring around a flat rectangle), road RADIUS (street from your feet to the nearest road), reset. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class BlendCmd {
    private BlendCmd() {}
    static final List<Blend.Spec> RINGS = new ArrayList<>();
    static final List<Blend.Road> ROADS = new ArrayList<>();
    static final List<int[]> ROADQ = new ArrayList<>();
    static final List<String> PLOTS = new ArrayList<>();
    /** test pads: a flat concrete pad DY blocks above (or below) the natural ground at its centre, with or without the Blend ring */
    record Pad(Blend.Spec spec, int x0, int z0, int x1, int z1, int y, boolean ring, boolean[] built) {}
    static final List<Pad> PADS = new ArrayList<>();

    @SubscribeEvent
    public static void cmds(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcblend").requires(s -> s.hasPermission(2))
            .then(Commands.literal("off").executes(c -> { Blend.enabled = false; c.getSource().sendSuccess(() -> Component.literal("blend off"), false); return 1; }))
            .then(Commands.literal("on").executes(c -> { Blend.enabled = true; c.getSource().sendSuccess(() -> Component.literal("blend on"), false); return 1; }))
            .then(Commands.literal("reset").executes(c -> { RINGS.clear(); ROADS.clear(); return 1; }))
            .then(Commands.literal("ring").then(Commands.argument("x0", IntegerArgumentType.integer()).then(Commands.argument("z0", IntegerArgumentType.integer())
                .then(Commands.argument("x1", IntegerArgumentType.integer()).then(Commands.argument("z1", IntegerArgumentType.integer()).then(Commands.argument("y", IntegerArgumentType.integer()).executes(c -> {
                    Blend.Spec s = new Blend.Spec("test_ring_" + RINGS.size(), IntegerArgumentType.getInteger(c, "x0"), IntegerArgumentType.getInteger(c, "z0"), IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "z1"), IntegerArgumentType.getInteger(c, "y"));
                    s.edge = Blend.Edge.FENCE; RINGS.add(s);
                    c.getSource().sendSuccess(() -> Component.literal("ring " + s.id), false); return 1; })))))))
            .then(Commands.literal("pad").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                .then(Commands.argument("w", IntegerArgumentType.integer(8, 200)).then(Commands.argument("d", IntegerArgumentType.integer(8, 200))
                .then(Commands.argument("dy", IntegerArgumentType.integer(-40, 40)).then(Commands.argument("ring", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
                    ServerLevel lv = c.getSource().getLevel();
                    int x = IntegerArgumentType.getInteger(c, "x"), z = IntegerArgumentType.getInteger(c, "z"), w = IntegerArgumentType.getInteger(c, "w"), d = IntegerArgumentType.getInteger(c, "d");
                    int g = net.indcomplex.core.ChunkGate.height(lv, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                    int y = g + IntegerArgumentType.getInteger(c, "dy");
                    Blend.Spec sp = new Blend.Spec("test_pad_" + PADS.size(), x - w / 2, z - d / 2, x + w / 2, z + d / 2, y);
                    sp.edge = Blend.Edge.FENCE; sp.seed = x * 31L + z;
                    PADS.add(new Pad(sp, sp.x0, sp.z0, sp.x1, sp.z1, y, com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "ring"), new boolean[1]));
                    c.getSource().sendSuccess(() -> Component.literal("pad " + sp.id + " at " + x + "," + z + " ground " + g + " pad y " + y), false); return 1; }))))))))
            .then(Commands.literal("roadat").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer()).then(Commands.argument("radius", IntegerArgumentType.integer(8, 160)).executes(c -> {
                ServerLevel lv = c.getSource().getLevel();
                int x = IntegerArgumentType.getInteger(c, "x"), z = IntegerArgumentType.getInteger(c, "z");
                ROADQ.add(new int[]{x, z, IntegerArgumentType.getInteger(c, "radius")});
                c.getSource().sendSuccess(() -> Component.literal("road queued at " + x + "," + z), false); return 1; })))))
            .then(Commands.literal("plot").then(Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                PLOTS.add(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "id")); return 1; })))
            .then(Commands.literal("road").then(Commands.argument("radius", IntegerArgumentType.integer(8, 160)).executes(c -> {
                var p = c.getSource().getPlayerOrException();
                Blend.Road r = new Blend.Road("test_road_" + ROADS.size(), p.getBlockX(), p.getBlockY() - 1, p.getBlockZ(), IntegerArgumentType.getInteger(c, "radius"));
                ROADS.add(r); c.getSource().sendSuccess(() -> Component.literal("road " + r.id), false); return 1; }))));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        try { Blend.pump(e.getServer().overworld(), e.getServer().getTickCount()); } catch (Exception ex) { IndComplex.LOG.error("[blend] pump failed", ex); }
        if (RINGS.isEmpty() && ROADS.isEmpty() && PADS.isEmpty() && ROADQ.isEmpty() && PLOTS.isEmpty()) return;
        ServerLevel lv = e.getServer().overworld();
        PLOTS.removeIf(id -> { boolean ok = net.indcomplex.property.PlotDistricts.debugForce(lv, id); if (ok) IndComplex.LOG.info("[blend] plot district {} built", id); return ok; });
        ROADQ.removeIf(q -> {
            if (!net.indcomplex.core.ChunkGate.ready(lv, q[0] - 8, q[1] - 8, q[0] + 8, q[1] + 8)) return false;
            int g = net.indcomplex.core.ChunkGate.height(lv, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, q[0], q[1]) - 1;
            ROADS.add(new Blend.Road("test_road_" + ROADS.size(), q[0], g, q[1], q[2]));
            IndComplex.LOG.info("[blend] road test start {} {} {} radius {}", q[0], g, q[1], q[2]); return true; });
        for (Pad p : PADS) {
            if (!p.ring()) {
                if (!p.built()[0] && net.indcomplex.core.ChunkGate.ready(lv, p.x0() - 20, p.z0() - 20, p.x1() + 20, p.z1() + 20)) { build(lv, p); p.built()[0] = true; }
                continue;
            }
            if (!p.built()[0]) { if (net.indcomplex.core.ChunkGate.ready(lv, p.x0() - 20, p.z0() - 20, p.x1() + 20, p.z1() + 20)) { build(lv, p); p.built()[0] = true; } else continue; }
            if (e.getServer().getTickCount() % 10 == 0) Blend.request(lv, p.spec());
            Blend.tick(lv, p.spec(), 4_000_000L);
        }
        for (Blend.Spec s : RINGS) { if (e.getServer().getTickCount() % 10 == 0) Blend.request(lv, s); Blend.tick(lv, s, 4_000_000L); }
        for (Blend.Road r : ROADS) { Blend.Status st = Blend.tie(lv, r, 4_000_000L); if (st == Blend.Status.NONE && e.getServer().getTickCount() % 200 == 0) IndComplex.LOG.info("[blend] {}: NONE", r.id); }
    }

    private static void build(ServerLevel lv, Pad p) {
        net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(); var st = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(); var con = net.minecraft.world.level.block.Blocks.GRAY_CONCRETE.defaultBlockState();
        for (int x = p.x0(); x <= p.x1(); x++) for (int z = p.z0(); z <= p.z1(); z++) {
            for (int y = p.y() - 24; y < p.y(); y++) lv.setBlock(m.set(x, y, z), st, 18);
            lv.setBlock(m.set(x, p.y(), z), con, 18);
            for (int y = p.y() + 1; y <= p.y() + 40; y++) if (!lv.getBlockState(m.set(x, y, z)).isAir()) lv.setBlock(m, air, 18);
        }
        IndComplex.LOG.info("[blend] test pad {} built at y {}", p.spec().id, p.y());
    }
}
