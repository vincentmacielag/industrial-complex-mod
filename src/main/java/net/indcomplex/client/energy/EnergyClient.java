/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.energy;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.energy.parts.EnergyNet;
import net.indcomplex.energy.parts.EnergyParts;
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
public final class EnergyClient {
    private EnergyClient() {}

    @SubscribeEvent static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(EnergyParts.SHOW_BE.get(), ShowpieceRenderer::new);
    }
    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            net.indcomplex.client.machine.MachineModels.register(net.indcomplex.machine.MachineType.COIL_WINDER, new CoilWinderModel());
            EnergyNet.clientState = EnergyClient::state;
            TabletApps.add(40, "power_plants", "Power Plants", 0xFF0F766E,
                    () -> new ItemStack(EnergyParts.OWN.get("turbine_rotor_m").get()), EnergyClient::open, () -> 0);
        });
    }
    static void open() {
        Minecraft.getInstance().setScreen(new PowerPlantsScreen());
        PacketDistributor.sendToServer(new EnergyNet.Req("open", ""));
    }
    static void state(CompoundTag t) {
        if (Minecraft.getInstance().screen instanceof PowerPlantsScreen s) s.apply(t);
    }
}
