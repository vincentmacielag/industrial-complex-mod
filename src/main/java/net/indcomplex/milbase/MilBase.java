/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.core.Lanes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 042 milbase: the player's own base with its people. Designated spots on finished buildings: guard posts, mounted weapons, sentries;
 * the control center crew; the security company. Off switch "milbase": nothing new is offered or charged, what stands and who is hired stays.
 * Shared by the three builders (posts, weapons, screens): agree before changing MilBase, SpotKind, BaseSpot, Frame, Weapon, CrewRole, BaseData, BaseNet.
 */
public final class MilBase {
    private MilBase() {}
    public static final String LANE = "milbase";
    public static final String OFF = "The base service is switched off on this server.";

    public static boolean on() { return Lanes.on(LANE); }

    public static void init(IEventBus modBus) {
        modBus.addListener(BaseNet::register);
        Crew.init(modBus);
        MilCompany.init();
        MilBaseCheck.register();
        MilBasesV2Check.register();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> MilBaseCheck.command(e.getDispatcher()));
        // both walk only their own saved lines, never the world or an entity list
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (!on()) return;
            int t = e.getServer().getTickCount();
            if (t % 20 == 3) Mounts.tick(e.getServer());
            if (t % Supply.EVERY == 37) Supply.tick(e.getServer());
            if (t % 20 == 13) Posts.tick(e.getServer());
            if (t % 200 == 57) MilCompany.tick(e.getServer());
        });
    }
}
