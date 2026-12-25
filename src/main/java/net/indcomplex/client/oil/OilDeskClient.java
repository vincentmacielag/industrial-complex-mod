/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.oil;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.world.NpcRenderer;
import net.indcomplex.oil.site.DeskNet;
import net.indcomplex.oil.site.Product;
import net.indcomplex.oil.site.OilStaff;
import net.indcomplex.oil.site.StaffBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OilDeskClient {
    private OilDeskClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        DeskNet.clientView = t -> {
            Minecraft mc = Minecraft.getInstance();
            // a late refresh must not reopen a screen the player has closed
            if (!(mc.screen instanceof OilDeskScreen) && t.getBoolean("first")) mc.setScreen(new OilDeskScreen());
            if (mc.screen instanceof OilDeskScreen s) s.got(t);
        };
        e.enqueueWork(() -> TabletApps.add(44, "refinery", "Refinery", 0xFF7A4B1F, () -> new ItemStack(OilStaff.item(Product.GASOLINE)), () -> {
            Minecraft.getInstance().setScreen(new OilDeskScreen());
            CompoundTag d = new CompoundTag();
            d.putBoolean("first", true);
            PacketDistributor.sendToServer(new DeskNet.Act("open", d));
        }, () -> 0));
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(StaffBlocks.WORKER.get(), NpcRenderer::new); }
}
