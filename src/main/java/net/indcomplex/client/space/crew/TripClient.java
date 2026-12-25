/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.crew;

import net.indcomplex.space.crew.TripNet;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TripClient {
    private TripClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        TripNet.onShow = (pos, data) -> Minecraft.getInstance().setScreen(new TripScreen(pos, data));
        // both places use the void biome, whose sky colour is a day blue: black behind the stars, and black haze
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFogColor x) -> {
            var l = Minecraft.getInstance().level;
            if (l != null && (l.dimension() == MoonTravel.MOON || l.dimension() == MoonTravel.ORBIT)) { x.setRed(0); x.setGreen(0); x.setBlue(0); }
        });
    }

    @SubscribeEvent
    public static void skies(RegisterDimensionSpecialEffectsEvent e) {
        e.register(ResourceLocation.fromNamespaceAndPath("indcomplex", "orbit"), new SpaceSky(true));
        e.register(ResourceLocation.fromNamespaceAndPath("indcomplex", "moon"), new SpaceSky(false));
    }
}
