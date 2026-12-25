/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.property.Claim;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Movers {
    private Movers() {}

    /** At most one automatic step per this many ticks (each saves the whole world twice). */
    private static final int GAP = 200;
    private static long lastStep = -GAP;
    /** jobs whose automatic delivery was tried since the start and put nothing down */
    private static final Set<Integer> TRIED = new HashSet<>();

    public static void init(IEventBus modBus) {
        modBus.addListener(MoversNet::register);
        // before the first tick: nothing has moved yet, so a cut-short step can simply be applied again
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerStartedEvent.class, e -> Tx.recover(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { Store.forget(); TRIED.clear(); lastStep = -GAP; });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // a copy of a worker or robot the movers took: whenever its chunk loads, it does not come back
            if (e.getLevel().isClientSide() || e.getLevel().getServer() == null) return;
            int gen = Store.gen(e.getLevel().getServer(), e.getEntity().getUUID());
            if (gen > e.getEntity().getPersistentData().getInt(Tx.GEN)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        net.indcomplex.landsale.Busy.add(c -> {
            MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            return s == null ? null : Moves.busy(s, c);
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(
                Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("movers")
                        .then(Commands.literal("list").executes(c -> {
                            CompoundTag st = Store.state(c.getSource().getServer());
                            for (var j : Store.jobs(st)) c.getSource().sendSuccess(() -> Component.literal("job " + ((CompoundTag) j).getInt("id") + " " + ((CompoundTag) j).getString("from") + " -> " + ((CompoundTag) j).getString("to")), false);
                            for (var u : Store.truck(st)) c.getSource().sendSuccess(() -> Component.literal("truck #" + ((CompoundTag) u).getInt("uid") + " " + ((CompoundTag) u).getString("label") + " " + ((CompoundTag) u).getString("ownerKey")), false);
                            c.getSource().sendSuccess(() -> Component.literal(Store.jobs(st).size() + " jobs, " + Store.truck(st).size() + " on the truck"), false);
                            return 1;
                        }))
                        .then(Commands.literal("cancel").then(Commands.argument("job", IntegerArgumentType.integer()).executes(c ->
                                Moves.cancel(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "job")) ? 1 : 0))))));
        Checks.add("tools", MoversCheck::run);
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % 20 != 7) return;
        long now = s.overworld().getGameTime();
        if (now - lastStep < GAP && now >= lastStep) return;
        Moves.inherit(s);
        CompoundTag state = Store.state(s);
        for (var t : Store.jobs(state)) {
            CompoundTag j = (CompoundTag) t;
            if (!Lanes.on("tools")) {
                if (Moves.cancel(s, j.getInt("id"))) Bank.tell(s, j.getUUID("hirer"), "Movers are switched off: your job was cancelled and refunded.", false);
                lastStep = now;
                return;
            }
            if (j.getLong("readyAt") > now) continue;
            if (Moves.pickup(s, j.getInt("id"))) { lastStep = now; return; }
        }
        CompoundTag maps = state.getCompound("maps");
        for (String key : maps.getAllKeys()) {
            int job = Integer.parseInt(key);
            CompoundTag m = maps.getCompound(key);
            if (!m.getBoolean("auto") || TRIED.contains(job)) continue;
            UUID hirer = null;
            for (var u : Store.truck(state)) if (((CompoundTag) u).getInt("job") == job) hirer = ((CompoundTag) u).getUUID("hirer");
            Claim to = Survey.claim(s, m.getString("target"));
            if (hirer == null || to == null) { TRIED.add(job); continue; }
            int n = Moves.deliver(s, hirer, job, to, null);
            if (n < 0) continue;
            TRIED.add(job);
            int left = 0;
            for (var u : Store.truck(Store.state(s))) if (((CompoundTag) u).getInt("job") == job) left++;
            Bank.tell(s, hirer, "Movers delivered " + n + (left > 0 ? ". " + left + " did not fit and wait on the truck (Tablet > Property > Movers)." : "."), left == 0);
            lastStep = now;
            return;
        }
    }
}
