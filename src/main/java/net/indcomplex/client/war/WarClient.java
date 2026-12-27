/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.war;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.war.War;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WarClient {
    private WarClient() {}
    static CompoundTag data = new CompoundTag();

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        net.indcomplex.war.Repair.client = DamageScreen::state;
        e.enqueueWork(() -> TabletApps.add(45, "war", "War Room", 0xFFB91C1C, () -> new ItemStack(War.COMMAND_POST.get()), WarClient::open, () -> 0));
    }
    static void send(String action, String arg) { PacketDistributor.sendToServer(new War.Act(action, arg)); }
    static void open() {
        Minecraft.getInstance().setScreen(new WarScreen());
        send("open", "");
        DamageScreen.send("count", "", 0);
    }
    public static void state(CompoundTag t) {
        data = t;
        if (Minecraft.getInstance().screen instanceof WarScreen s) s.refresh();
        if (Minecraft.getInstance().screen instanceof CampaignScreen s) s.refresh();   // 043 war
    }
}
