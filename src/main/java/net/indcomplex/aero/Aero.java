/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import net.indcomplex.core.Shops;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class Aero {
    private Aero() {}

    public static void init(IEventBus modBus) {
        AeroJobs.load();
        AeroJobs.economy();
        // the robots are "bought" goods: skyline_metals sells them on the market
        Shops.price("indcomplex:welding_robot", 38000, "BOUGHT");
        Shops.price("indcomplex:aircraft_assembly_robot", 62000, "BOUGHT");
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> AeroCommands.register(e));
        // touch the robot registry so the blocks/items register in this module's init
        AeroRobots.WELDING.getId();
    }
}
