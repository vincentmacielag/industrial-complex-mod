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
import net.indcomplex.oil.site.OilPlant;
import net.indcomplex.oil.site.OilPlantNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OilPlantClient {
    private OilPlantClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(OilPlant.CORE_BE.get(), OilPlantRenderer::new); }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        OilPlantNet.clientView = t -> {
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.screen instanceof OilPlantScreen) && t.getBoolean("first")) mc.setScreen(new OilPlantScreen());
            if (mc.screen instanceof OilPlantScreen s) s.got(t);
        };
        // the "Machines" button in the header of the control screen
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post ev) -> {
            if (!(ev.getScreen() instanceof OilDeskScreen desk)) return;
            int x = (desk.width - 360) / 2, y = (desk.height - 232) / 2;
            ev.addListener(Button.builder(Component.literal("Machines"), b -> open("", true)).bounds(x + 116, y + 4, 52, 18).build());
        });
    }

    static void open(String plot, boolean first) {
        CompoundTag d = new CompoundTag();
        d.putString("plot", plot);
        d.putBoolean("first", first);
        PacketDistributor.sendToServer(new OilPlantNet.Act("open", d));
    }
}
