/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.ship;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.ship.ShipNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the Parcels app: registers the Tablet tile and shows server snapshots in ShipScreen. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ShipClient {
    private ShipClient() {}
    static boolean viaTablet;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(28, "shipping", "Parcels", 0xFFD97706,
                () -> new ItemStack(Items.CHEST_MINECART),
                () -> { viaTablet = true; PacketDistributor.sendToServer(new ShipNet.Act("open", new CompoundTag())); },
                () -> 0));
    }

    public static void snapshot(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShipScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) {
            if (!(mc.screen instanceof net.indcomplex.client.news.TabletScreen)) viaTablet = false;
            ShipScreen s = new ShipScreen(viaTablet);
            mc.setScreen(s);
            s.apply(t);
        }
    }

    static void send(String action, CompoundTag args) { PacketDistributor.sendToServer(new ShipNet.Act(action, args)); }
}
