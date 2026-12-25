/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.landsale;

import net.indcomplex.IndComplex;
import net.indcomplex.client.factions.DiplomacyScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.landsale.LandNet;
import net.indcomplex.property.Property;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LandClient {
    private LandClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        LandNet.clientHandler = (kind, data) -> {
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof LandScreen s) s.apply(kind, data);
            else if (mc.screen instanceof net.indcomplex.client.area.ParksScreen s && kind.equals("parks")) s.apply(data);
            else if (kind.equals("parks")) { var s = new net.indcomplex.client.area.ParksScreen(); mc.setScreen(s); s.apply(data); }
            else if (kind.equals("open")) { LandScreen s = new LandScreen(); mc.setScreen(s); s.apply(kind, data); }
        };
        TabletApps.add(61, "land", "Buy land", 0xFF65A30D, () -> new ItemStack(Property.LAND_DEED.get()), LandClient::open, () -> 0);
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post ev) -> {
            if (ev.getScreen() instanceof DiplomacyScreen)
                ev.addListener(Button.builder(Component.literal("Buy land"), b -> open()).bounds(4, 4, 70, 18).build());
        });
    }

    static void open() { send("open", new CompoundTag()); }
    static void send(String action, CompoundTag data) { PacketDistributor.sendToServer(new LandNet.Req(action, data)); }
}
