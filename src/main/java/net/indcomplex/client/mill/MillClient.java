/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.mill;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.mill.MillNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the mill: the Tablet app and the page. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MillClient {
    private MillClient() {}

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            TabletApps.add(30, "mill", "Mill", 0xFF9A5B2E, () -> new ItemStack(Items.IRON_INGOT),
                    () -> PacketDistributor.sendToServer(new MillNet.Req("open", new CompoundTag())), () -> 0);
            MillNet.clientHandler = t -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof MillScreen s) s.apply(t);
                else if (t.getBoolean("open")) { MillScreen s = new MillScreen(); mc.setScreen(s); s.apply(t); }
            };
        });
    }
}
