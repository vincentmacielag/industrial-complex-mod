/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.groundpatrol;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.groundpatrol.PatrolNet;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Registers the Facility Ground Patrol client screen and Tablet app. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PatrolClient {
    private PatrolClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            PatrolNet.clientHandler = PatrolScreen::openOrUpdate;
            TabletApps.add(50, "ground_patrol", "Ground Patrol", 0xFF166534,
                    () -> new ItemStack(Vehicles.APC_ITEM.get()),
                    () -> PacketDistributor.sendToServer(new PatrolNet.Req("open", new CompoundTag())), () -> 0);
        });
    }
}
