/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.yard;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.shipyard.Shipyard;
import net.indcomplex.turnkey.yard.CoastalYardNet;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Registers the "Shipyard" Coastal Shipyard & Naval Port Builder app on the Tablet. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CoastalYardClient {
    private CoastalYardClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            CoastalYardNet.clientHandler = d -> {
                if (Minecraft.getInstance().screen instanceof CoastalYardScreen s) s.show(d);
            };
            TabletApps.add(55, "coastal_yard", "Shipyard", 0xFF0C4A6E,
                    () -> new ItemStack(Shipyard.BOARD_ITEM.get()),
                    CoastalYardClient::open, () -> 0);
        });
    }

    public static void open() { Minecraft.getInstance().setScreen(new CoastalYardScreen()); }
}
