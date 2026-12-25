/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mill;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class MillModule {
    private MillModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MillNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 20 == 11) Mill.arrive(e.getServer(), Bank.now(e.getServer()));
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("mill").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            MillNet.handle(p, "open", new CompoundTag());
            return 1;
        }))));
        Checks.add("millserv", MillCheck::run);
    }
}
