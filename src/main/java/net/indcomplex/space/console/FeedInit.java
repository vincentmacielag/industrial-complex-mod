/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.console;

import com.mojang.brigadier.context.CommandContext;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** FEED start: console packets, ConsoleTabs data, the wall panel and /webcast. */
public final class FeedInit {
    private FeedInit() {}
    public static void init(IEventBus modBus) {
        WallBlock.register();
        ConsoleServer.init();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 10 == 7) ConsoleServer.announce(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("webcast")
                .executes(c -> webcast(c, false))
                .then(Commands.literal("replay").executes(c -> webcast(c, true)))));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || p.isSecondaryUseActive() || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || p.serverLevel() != p.server.overworld()) return;
            SiteRec r = SpaceData.get(p.server).piece(e.getPos());
            if (r == null || !r.piece().equals(ConsoleServer.CONSOLE)) return;
            ConsoleServer.send(p, e.getPos(), "fleet", "", true);
        });
    }

    private static int webcast(CommandContext<CommandSourceStack> c, boolean replay) {
        return c.getSource().getEntity() instanceof ServerPlayer p ? ConsoleServer.webcast(p, replay) : 0;
    }
}
