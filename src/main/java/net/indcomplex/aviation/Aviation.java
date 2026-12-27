/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.EconData;
import net.indcomplex.map.NationMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 023 air: civilian airports (international airports at the rich capitals, airstrips at the poor capitals and some towns), airline flights between
 * them (Travel), flyable civil aircraft sold by Skyway Aircraft Sales, and the Aerospace Parks (buyable hangar / aerospace / test-site lots) beside the big airports.
 */
public final class Aviation {
    private Aviation() {}

    public static void init(IEventBus modBus) {
        AirCraft.init();
        AtcService.init();
        PavingCheck.init();
        NeoForge.EVENT_BUS.addListener(Airports::onTick);
        NeoForge.EVENT_BUS.addListener(Aviation::dealer);
        NeoForge.EVENT_BUS.addListener(AirCommands::register);
        net.indcomplex.world.NoStructures.reserve(AirReserve::boxes);
        // the overworld is there and no chunk of it is generated yet: positions first, then the structures are held off them
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (net.neoforged.neoforge.event.level.LevelEvent.Load e) -> {
            if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel lv) || lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
            Airports.choose(lv.getServer());   // NationMap.mapMode is not set yet at this point, so every world (a flat one just pins)
            net.indcomplex.world.NoStructures.install(lv);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Airports.reset());
    }

    /** a player at an airport terminal gets to know the aircraft dealer (it shows up in the Tablet market) */
    private static void dealer(ServerTickEvent.Post e) {
        if (!NationMap.mapMode || e.getServer().getTickCount() % 100 != 41) return;
        var lv = e.getServer().overworld();
        EconData d = null;
        for (ServerPlayer p : lv.players()) {
            for (Ap a : Airports.all()) {
                if (a.isPark()) continue;
                if (Math.abs(a.cx() - p.getBlockX()) > 400 || Math.abs(a.cz() - p.getBlockZ()) > 400) continue;
                var s = Airports.lay(a).stop;
                if (Math.abs(s.getX() - p.getBlockX()) < 90 && Math.abs(s.getZ() - p.getBlockZ()) < 90) {
                    if (d == null) d = EconData.get(e.getServer());
                    d.meet(p.getUUID(), AirCraft.DEALER);
                }
            }
        }
    }
}
