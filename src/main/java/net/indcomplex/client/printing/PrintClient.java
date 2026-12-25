/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.printing;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Registers the four printer models. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PrintClient {
    private PrintClient() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.DESKTOP_PRINTER, new PrintModels.Desktop());
            MachineModels.register(MachineType.PRINT_FARM, new PrintModels.Farm());
            MachineModels.register(MachineType.LARGE_PRINTER, new BigPrintModels.Large());
            MachineModels.register(MachineType.METAL_PRINTER, new BigPrintModels.Metal());
        });
    }
}
