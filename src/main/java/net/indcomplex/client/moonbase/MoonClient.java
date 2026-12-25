/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.moonbase;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.moonbase.BaseNet;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.indcomplex.moonbase.Moonbase;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client side of the moon base: the console screen and the air gauge. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MoonClient {
    private MoonClient() {}
    private static int air = -1;
    private static boolean suit = true;

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        BaseNet.airHandler = a -> { air = a.ticks(); suit = a.suit(); };
        BaseNet.viewHandler = (pos, data) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof MoonScreen s) s.apply(pos, data);
            else mc.setScreen(new MoonScreen(pos, data));
        };
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut x) -> air = -1);
    }

    @SubscribeEvent static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Moonbase.ROVER.get(), ctx -> new VehicleRenderer<>(ctx, RoverModel::render, 6f, VehicleRenderer.Tilt.LAND));
    }

    @SubscribeEvent static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(Reg.id("moon_air"), (g, delta) -> {
            if (air < 0 || Minecraft.getInstance().options.hideGui) return;
            int full = suit ? 12000 : 300;
            int x = 6, y = 6, w = 80;
            g.fill(x - 2, y - 2, x + w + 2, y + 17, 0xA0101418);
            g.drawString(Minecraft.getInstance().font, (suit ? "AIR " : "NO SUIT ") + air / 20 / 60 + ":" + String.format("%02d", air / 20 % 60), x, y, 0xFFFFFFFF);
            g.fill(x, y + 11, x + w, y + 14, 0xFF303840);
            g.fill(x, y + 11, x + w * Math.min(air, full) / full, y + 14, air * 5 < full ? 0xFFE0483A : 0xFF4FB0E8);
        });
    }
}
