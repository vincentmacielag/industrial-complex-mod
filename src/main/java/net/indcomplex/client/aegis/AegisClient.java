/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aegis;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.aegis.AegisModule;
import net.indcomplex.aegis.AegisNet;
import net.indcomplex.aircombat.AirNet;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.vehicles.VehicleClient;
import net.indcomplex.turnkey.aegis.AegisAshoreNet;
import net.indcomplex.vehicles.Fighter;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client-side hooks for Aegis CEC Tactical Radar Console, Aegis Ashore Builder,
 * Tablet shortcuts, and Air-Launched BVR LRASM/JASSM firing keybind.
 */
public final class AegisClient {
    private AegisClient() {}

    public static final KeyMapping BVR_FIRE = new KeyMapping("key.indcomplex.aegis_bvr_fire", InputConstants.KEY_B, VehicleClient.CAT);

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent e) {
            e.enqueueWork(() -> {
                AegisNet.clientHandler = TacticalRadarScreen::openOrUpdate;
                AegisAshoreNet.clientHandler = AegisAshoreScreen::openOrUpdate;
                TabletApps.add(48, "aegis_radar", "Aegis CIC", 0xFF0E7490,
                        () -> new ItemStack(AegisModule.TACTICAL_RADAR_CONSOLE_ITEM.get()),
                        () -> PacketDistributor.sendToServer(new AegisNet.Req("open", new CompoundTag())), () -> 0);
                TabletApps.add(49, "aegis_ashore", "Aegis Ashore", 0xFF1D4ED8,
                        () -> new ItemStack(AegisModule.AEGIS_CONSOLE_ITEM.get()),
                        () -> PacketDistributor.sendToServer(new AegisAshoreNet.Req("open", new CompoundTag())), () -> 0);
            });
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(BVR_FIRE);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Pre e) {
            boolean fired = false;
            while (BVR_FIRE.consumeClick()) fired = true;
            if (!fired) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof Fighter f && f.getControllingPassenger() == mc.player) {
                PacketDistributor.sendToServer(new AirNet.Key(AirNet.BVR_FIRE));
            }
        }
    }
}
