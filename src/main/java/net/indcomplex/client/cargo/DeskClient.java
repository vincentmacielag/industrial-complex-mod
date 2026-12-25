/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo;

import net.indcomplex.IndComplex;
import net.indcomplex.cargo.CargoNet;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the shipping company's screen: opens the Dispatch Desk and adds the Tablet app "Cargo". */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DeskClient {
    private DeskClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            CargoNet.deskHandler = s -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof DeskScreen d && d.at(s.desk())) d.apply(s);
                else if (s.open() && !s.desk().equals(CargoNet.TABLET)) { DeskScreen d = new DeskScreen(s.desk()); mc.setScreen(d); d.apply(s); }
            };
            TabletApps.add(43, "cargo", "Shipping co.", 0xFF0E7490,
                    () -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "dispatch_desk"))),
                    DeskClient::openApp, () -> 0);
        });
    }

    public static void openApp() {
        Minecraft.getInstance().setScreen(new DeskScreen(CargoNet.TABLET));
        var c = Minecraft.getInstance().getConnection();
        if (c != null && c.hasChannel(CargoNet.Req.TYPE)) PacketDistributor.sendToServer(new CargoNet.Req(CargoNet.TABLET, "open", new CompoundTag()));
    }
}
