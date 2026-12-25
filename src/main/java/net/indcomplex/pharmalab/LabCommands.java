/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import com.mojang.brigadier.context.CommandContext;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * /pharmalab records (your last 20 lots) and /pharmalab audit (each of your lab machines, PASS or FAIL with the reason). A root of
 * its own with no permission: "indc" is for operators only.
 */
final class LabCommands {
    private LabCommands() {}

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("pharmalab")
                .then(Commands.literal("records").executes(LabCommands::records))
                .then(Commands.literal("audit").executes(LabCommands::audit)));
    }

    private static void say(CommandContext<CommandSourceStack> c, String s) {
        c.getSource().sendSuccess(() -> Component.literal(s), false);
    }

    private static int records(CommandContext<CommandSourceStack> c) {
        if (!PharmaLab.on()) say(c, PharmaLab.OFF + ". Your lot records are kept.");
        ServerPlayer p = c.getSource().getPlayer();
        List<BatchData.Lot> mine = new ArrayList<>();
        for (BatchData.Lot l : BatchData.get(c.getSource().getServer()).lots)
            if (p == null || p.getUUID().equals(l.owner)) mine.add(l);
        if (mine.isEmpty()) { say(c, "No lots yet. Pack a medicine on the Packaging Line to make the first one."); return 0; }
        say(c, "Your last lots (newest first):");
        for (int i = mine.size() - 1; i >= Math.max(0, mine.size() - 20); i--) {
            BatchData.Lot l = mine.get(i);
            String state = switch (l.state) {
                case BatchData.RELEASED -> "released, grade " + (l.grade == 0 ? "A" : "B");
                case BatchData.FAILED -> "failed QC (grade C): orders will not take it";
                default -> "waiting for the QC lab";
            };
            say(c, "Lot " + l.number + ": " + l.quantity + "x " + PharmaLab.name(l.product) + ", day " + l.day + ", " + state);
        }
        return mine.size();
    }

    private static int audit(CommandContext<CommandSourceStack> c) {
        if (!PharmaLab.on()) { say(c, PharmaLab.OFF + ". Your machines and items are kept."); return 0; }
        ServerPlayer p = c.getSource().getPlayer();
        MinecraftServer s = c.getSource().getServer();
        ShopRegistry reg = ShopRegistry.get(s);
        List<ShopRegistry.Rec> recs = p == null ? new ArrayList<>(reg.recs.values()) : reg.mine(s, p);
        int n = 0;
        for (ShopRegistry.Rec r : recs) {
            MachineType t = PharmaLab.type(r.snap.getString("typeId"));
            if (t == null || t.kind != MachineType.Kind.PHARMALAB) continue;
            n++;
            ProductionMachineBlockEntity be = reg.loaded(s, r);
            String result = be == null ? "not checked: too far away" : !CleanZone.needed(t) ? "PASS (needs no clean zone)"
                    : CleanZone.problem(be.getLevel(), be.getBlockPos(), t.h) == null ? "PASS"
                    : "FAIL: " + CleanZone.problem(be.getLevel(), be.getBlockPos(), t.h);
            say(c, t.display + " at " + r.pos.toShortString() + ": " + result);
        }
        if (n == 0) say(c, "You have no pharma lab machines on your shop floor.");
        return n;
    }
}
