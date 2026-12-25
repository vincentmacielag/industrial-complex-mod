/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.tech.factory;

import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The Computer Factory's two machine models. */
@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TechModels {
    private TechModels() {}

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.COMPUTER_LINE, new ComputerLineModel());
            MachineModels.register(MachineType.BURN_IN_RACK, new BurnInModel());
        });
    }
}
