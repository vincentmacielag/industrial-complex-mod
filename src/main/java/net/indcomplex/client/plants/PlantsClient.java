/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.plants;

import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.plants.Plants;
import net.indcomplex.plants.PlantsNet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PlantsClient {
    private PlantsClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.GEN_REACTOR, new ReactorModels.Fission());
            MachineModels.register(MachineType.GEN_FUSION, new ReactorModels.Fusion());
            PlantsNet.clientHandler = t -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof MenuScreen s && s.kind().equals(t.getString("kind"))) s.apply(t);
                else mc.setScreen(new MenuScreen(t));
            };
            TabletApps.add(47, "services", "Services", 0xFF0EA5E9, () -> new ItemStack(Plants.BENCH_ITEM.get()),
                    () -> PacketDistributor.sendToServer(new PlantsNet.Req("services", BlockPos.ZERO, "open")), () -> 0);
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Plants.HUMANOID.get(), net.indcomplex.client.automation.HumanoidRenderer::new);
    }
}
