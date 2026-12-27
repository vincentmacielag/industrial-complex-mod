/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.indcomplex.core.ChunkGate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** /indc drydock ... (ops): list, build, tp, start, finish, welders, launch, reset. */
final class ShipyardCommands {
    private ShipyardCommands() {}

    static void register(RegisterCommandsEvent e) {
        LiteralArgumentBuilder<CommandSourceStack> dd = Commands.literal("drydock")
                .then(Commands.literal("list").executes(c -> list(c)))
                .then(Commands.literal("build").then(Commands.argument("id", StringArgumentType.word()).executes(c -> build(c, StringArgumentType.getString(c, "id")))))
                .then(Commands.literal("tp").then(Commands.argument("id", StringArgumentType.word()).executes(c -> tp(c, StringArgumentType.getString(c, "id")))))
                .then(Commands.literal("start").then(Commands.argument("ship", StringArgumentType.word()).executes(c -> start(c, StringArgumentType.getString(c, "ship")))))
                .then(Commands.literal("finish").executes(c -> finish(c, ShipTypes.STAGES)).then(Commands.argument("stages", IntegerArgumentType.integer(1, 5)).executes(c -> finish(c, IntegerArgumentType.getInteger(c, "stages")))))
                .then(Commands.literal("welders").then(Commands.argument("n", IntegerArgumentType.integer(0, 16)).executes(c -> welders(c, IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("launch").then(Commands.argument("mode", StringArgumentType.word()).executes(c -> launch(c, StringArgumentType.getString(c, "mode")))))
                .then(Commands.literal("menu").executes(c -> menu(c)))   // dev: the nearest project board, without walking to it
                .then(Commands.literal("pumpout").executes(c -> pump(c)))
                .then(Commands.literal("reset").then(Commands.argument("id", StringArgumentType.word()).executes(c -> reset(c, StringArgumentType.getString(c, "id")))));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(dd));
    }

    private static void say(CommandContext<CommandSourceStack> c, String s) { c.getSource().sendSuccess(() -> Component.literal(s), false); }

    static DockDef nearest(CommandContext<CommandSourceStack> c) {
        var pos = c.getSource().getPosition(); DockDef best = null; double bd = Double.MAX_VALUE;
        for (DockDef d : DockDef.list()) { BlockPos q = d.center(64); double dx = q.getX() - pos.x, dz = q.getZ() - pos.z, dist = dx * dx + dz * dz; if (dist < bd) { bd = dist; best = d; } }
        return best;
    }
    static DockDef find(CommandContext<CommandSourceStack> c, String id) { return id.equals("nearest") ? nearest(c) : DockDef.get(id); }

    private static int list(CommandContext<CommandSourceStack> c) {
        ServerLevel lv = c.getSource().getServer().overworld(); DockData data = DockData.get(lv);
        for (DockDef d : DockDef.list()) {
            DockData.State st = data.st(d.id);
            say(c, d.id + "  " + d.sizeLabel() + "  $" + String.format("%,d", d.price) + "  (" + d.x + "," + d.z + ")  " + (st.built ? "built" : st.skipped ? "SKIPPED" : DockBuilder.JOBS.containsKey(d.id) ? "building" : "not built")
                    + (st.ship.isEmpty() ? "" : "  ship=" + st.ship + " stage " + st.stage + " welders " + st.welders));
        }
        return 1;
    }
    private static int build(CommandContext<CommandSourceStack> c, String id) {
        DockDef d = find(c, id); if (d == null) { say(c, "No such dock"); return 0; }
        ServerLevel lv = c.getSource().getServer().overworld(); DockData data = DockData.get(lv); DockData.State st = data.st(d.id);
        st.skipped = false; data.setDirty();
        say(c, DockBuilder.start(lv, data, d, true) ? "Building " + d.id + " (fast). Stay within ~230 blocks, chunks load as needed." : "Not started: " + (DockBuilder.JOBS.containsKey(d.id) ? "already building" : "conflict (see log)"));
        return 1;
    }
    private static int reset(CommandContext<CommandSourceStack> c, String id) {
        DockDef d = find(c, id); if (d == null) return 0;
        DockData data = DockData.get(c.getSource().getServer().overworld()); data.reset(d.id); DockBuilder.JOBS.remove(d.id);
        say(c, "Reset the state of " + d.id + " (blocks stay; use build to redo)."); return 1;
    }
    private static int tp(CommandContext<CommandSourceStack> c, String id) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        DockDef d = find(c, id); if (d == null) { say(c, "No such dock"); return 0; }
        ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = c.getSource().getServer().overworld();
        BlockPos q = d.at(-6, -(d.hw + 4), ChunkGate.sea(lv) + 3);
        p.teleportTo(lv, q.getX() + 0.5, q.getY(), q.getZ() + 0.5, p.getYRot(), p.getXRot());
        say(c, "At " + d.name); return 1;
    }
    private static int start(CommandContext<CommandSourceStack> c, String ship) {
        DockDef d = nearest(c); ServerLevel lv = c.getSource().getServer().overworld(); DockData data = DockData.get(lv); DockData.State st = data.st(d.id);
        ShipTypes.Type t = ShipTypes.get(ship);
        if (t == null || !ShipTypes.fits(t, d)) { say(c, "Unknown ship or too big for " + d.id + ". Ships: " + ShipTypes.ALL.keySet()); return 0; }
        if (!st.ship.isEmpty() || st.phase != DockData.DRY) { say(c, "Dock busy"); return 0; }
        st.deal = 0; st.ship = ship; st.shape = ShipModel.SHAPE; st.stage = 0; st.work = 0; st.placed = 0; st.delivered.clear();
        try { st.owner = c.getSource().getPlayerOrException().getUUID().toString(); } catch (Exception ignored) {}
        data.setDirty(); say(c, "Project started at " + d.id); return 1;
    }
    /** completes every stage at once: all blocks of the hull appear */
    private static int finish(CommandContext<CommandSourceStack> c, int maxStages) {
        DockDef d = nearest(c); ServerLevel lv = c.getSource().getServer().overworld(); DockData data = DockData.get(lv); DockData.State st = data.st(d.id);
        ShipTypes.Type t = ShipTypes.get(st.ship); if (t == null) { say(c, "No project at " + d.id); return 0; }
        int floorY = ChunkGate.sea(lv) + 2 - DockDef.DEPTH, n = 0;
        int endStage = Math.min(ShipTypes.STAGES, st.stage + maxStages);
        for (int s = st.stage; s < endStage; s++) {
            List<int[]> cells = ShipModel.cells(t, s, st.shape);
            for (int i = (s == st.stage ? st.placed : 0); i < cells.size(); i++) {
                int[] cell = cells.get(i); BlockPos p = DockOps.cellPos(d, t, floorY, cell);
                if (!ChunkGate.has(lv, p)) continue;
                lv.setBlock(p, ShipModel.state(cell[3], d, t), DockOps.F); n++;
            }
        }
        st.stage = endStage; st.work = 0; st.placed = 0; st.delivered.clear(); data.setDirty();
        final int nn = n; c.getSource().sendSuccess(() -> Component.literal("Finished the " + t.label() + " (" + nn + " blocks placed, those in loaded chunks only)."), false);
        return 1;
    }
    private static int welders(CommandContext<CommandSourceStack> c, int n) {
        DockDef d = nearest(c); DockData data = DockData.get(c.getSource().getServer().overworld()); data.st(d.id).welders = Math.min(n, d.maxWelders); data.setDirty();
        say(c, d.id + " welders = " + data.st(d.id).welders); return 1;
    }
    private static int launch(CommandContext<CommandSourceStack> c, String mode) {
        DockDef d = nearest(c); ServerLevel lv = c.getSource().getServer().overworld(); DockData.State st = DockData.get(lv).st(d.id);
        String err = DockOps.launch(lv, d, st, mode); say(c, err == null ? "Launching" : err); return err == null ? 1 : 0;
    }
    private static int menu(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        DockDef d = nearest(c); ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = c.getSource().getServer().overworld();
        p.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, pl) -> new ProjectMenu(id, inv, lv, d), Component.literal(d.name + " - Ship Project")));
        return 1;
    }
    private static int pump(CommandContext<CommandSourceStack> c) {
        DockDef d = nearest(c); ServerLevel lv = c.getSource().getServer().overworld();
        String err = DockOps.pumpOut(lv, DockData.get(lv).st(d.id)); say(c, err == null ? "Pumping out" : err); return err == null ? 1 : 0;
    }
}
