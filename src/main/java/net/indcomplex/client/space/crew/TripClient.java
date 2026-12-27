/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.crew;

import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.space.crew.CrewInit;
import net.indcomplex.space.crew.TripNet;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientTickEvent;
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
        SceneLayers.register("gantry", GantryTower::draw);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post x) -> { GantryTower.tick(); landing(); });
    }

    private static ResourceKey<Level> was;
    private static boolean landing;

    /** Orbit, then the Moon: only a flight does that. Nothing here talks to the server or changes where anybody is. */
    private static void landing() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { was = null; landing = false; return; }
        ResourceKey<Level> now = mc.level.dimension();
        if (now == MoonTravel.MOON && was == MoonTravel.ORBIT) landing = !mc.player.isSpectator();
        if (now != MoonTravel.MOON) landing = false;
        was = now;
        if (!landing || mc.screen != null) return;          // the loading screen goes first
        landing = false;
        // an Argosy crew steps out two blocks west of their ship's own control block, away from the big lander's
        BlockPos hatch = mc.player.blockPosition().east(2);
        boolean argosy = !hatch.equals(MoonTravel.LANDER) && mc.level.getBlockState(hatch).is(CrewInit.DESCENT.get());
        mc.setScreen(new MoonLandingScreen(argosy));
    }

    @SubscribeEvent
    public static void skies(RegisterDimensionSpecialEffectsEvent e) {
        e.register(ResourceLocation.fromNamespaceAndPath("indcomplex", "orbit"), new SpaceSky(true));
        e.register(ResourceLocation.fromNamespaceAndPath("indcomplex", "moon"), new SpaceSky(false));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SpaceSky::above);
    }
}
