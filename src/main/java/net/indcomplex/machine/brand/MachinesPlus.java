/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import net.neoforged.bus.api.IEventBus;

public final class MachinesPlus {
    private MachinesPlus() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MachineNet::register);
        net.indcomplex.core.Hooks.services.put("machine_catalog", MachineNet::open);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MachineCommands::register);
    }
}
