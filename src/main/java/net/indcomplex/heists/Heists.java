/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.indcomplex.world.B;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Locale;

/** Heists module: robbable banks in every capital, branch banks, two more casinos, the Golden Spindle count room, guard respawn. */
public final class Heists {
    private Heists() {}

    record Pending(ServerLevel lv, BlockPos centre, String nation, String kind, int radius) {}
    static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, HConfig.SPEC, "indcomplex-heists.toml");
        HBlocks.init();
        Hooks.settlementBuilt.add(Heists::onSettlement);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartingEvent e) -> GuardPosts.wrap(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Heists::onStarted);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { PENDING.clear(); Jobs.Q.clear(); Jobs.claimed.clear(); });
        NeoForge.EVENT_BUS.addListener(Heists::onTick);
        NeoForge.EVENT_BUS.addListener(GuardPosts::onDeath);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> HCommands.register(e.getDispatcher()));
    }

    static void onStarted(ServerStartedEvent e) {
        GuardPosts.wrap(e.getServer());
        // re-claim every site we built so townlife/military/other lots keep out after a restart
        for (HeistData.Site s : HeistData.get(e.getServer()).sites) if (!Hooks.reservedAreas.contains(s.box())) { Hooks.reservedAreas.add(s.box()); Jobs.claimed.add(s.box()); }
        // stolen goods must never be priced by a legit market: only fences and launderers cash these out
        for (String id : new String[]{"casino_plaque", "cash_bundle", "gold_bar", "bearer_bond"})
            if (Shops.EXTRA.remove("indcomplex:" + id) != null) IndComplex.LOG.warn("heists: removed {} from Shops.EXTRA (loot is fence-only)", id);
    }

    static void onTick(ServerTickEvent.Post e) {
        GuardPosts.onTick(e);
        Jobs.tick(e.getServer());
        if (e.getServer().getTickCount() % 200 == 100 && PENDING.isEmpty()) Sites2.retro(e.getServer());
        if (!PENDING.isEmpty() && Jobs.queued() < 3 && e.getServer().getTickCount() % 10 == 0) {
            Pending p = PENDING.poll();
            try { Sites2.place(p); } catch (Exception ex) { IndComplex.LOG.error("heists: placing site for {} failed", p.nation(), ex); }
        }
    }

    static void onSettlement(ServerLevel lv, BlockPos centre, String nation, String kind, int radius) {
        if (!HConfig.sites() || lv.dimension() != net.minecraft.world.level.Level.OVERWORLD || nation == null) return;
        PENDING.add(new Pending(lv, centre.immutable(), nation.toLowerCase(Locale.ROOT), kind, radius));
    }
}
