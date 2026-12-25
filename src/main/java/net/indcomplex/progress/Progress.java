/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Lanes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Progress {
    private Progress() {}

    private static final Map<UUID, Deque<String>> LINES = new HashMap<>();
    private static final Map<UUID, Integer> NEXT = new HashMap<>();

    public static boolean on() { return Lanes.on("progress"); }

    public static void init(IEventBus modBus) {
        Trophies.init();
        Cabinets.init();
        Benches.init();
        Unlocks.init();
        Marks.init();
        modBus.addListener(ProgressNet::register);
        ProgressCheck.register(); MarksCheck.register(); LabsCheck.register();
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { LINES.clear(); NEXT.clear(); Effects.forget(); if (on()) Feed.safe(() -> { Backfill.run(e.getServer()); Marks.backfill(e.getServer()); }); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Feed.safe(() -> tick(e.getServer())));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!on() || !(e.getEntity() instanceof ServerPlayer p)) return;
            Feed.safe(() -> {
                ProgressData d = ProgressData.get(p.server);
                String line = d.player(p.getUUID()).getString("welcome");
                if (line.isEmpty()) return;
                d.player(p.getUUID()).remove("welcome");
                d.setDirty();
                p.sendSystemMessage(Component.literal(line));
            });
        });
    }

    /** One action-bar line, at most one per 5 seconds, the rest queued. */
    public static void tell(MinecraftServer s, UUID who, String msg) {
        if (s.getPlayerList().getPlayer(who) == null) return;
        Deque<String> q = LINES.computeIfAbsent(who, k -> new ArrayDeque<>());
        if (q.size() < 8) q.add(msg);
    }

    private static void tick(MinecraftServer s) {
        int now = s.getTickCount();
        if (now % 40 == 11) { if (on()) Regulars.pass(s); else Regulars.settle(s); }   // switched off: running orders still pause offline
        if (!on()) return;
        if (now % 40 == 23) { Marks.pass(s); Research.pass(s); }
        if (now % 200 == 57) { Marks.backfill(s); Certified.pass(s); }
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            UUID u = p.getUUID();
            Deque<String> q = LINES.get(u);
            if (q != null && !q.isEmpty() && now >= NEXT.getOrDefault(u, 0)) {
                p.displayClientMessage(Component.literal(q.poll()), true);
                NEXT.put(u, now + 100);
            }
            // cash, land, licence and company goals have no event: looked at every 10 seconds
            if (Math.floorMod(now + u.hashCode(), 200) == 0) {
                if (!ProgressData.get(s).root.getBoolean("backfill")) Backfill.run(s);   // switched on while running
                Levels.refresh(s, u, false);
            }
        }
    }
}
