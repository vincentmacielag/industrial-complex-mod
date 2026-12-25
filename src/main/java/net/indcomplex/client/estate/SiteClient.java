/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.estate;

import net.indcomplex.estate.EstateNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SiteClient {
    private SiteClient() {}
    private static boolean asked;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        EstateNet.handler = t -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof SiteScreen s) s.apply(t);
            else if (asked) { SiteScreen s = new SiteScreen(); mc.setScreen(s); s.apply(t); }
            asked = false;
        };
    }

    public static void open() {
        asked = true;
        send("open", new CompoundTag());
    }

    /** From a row of My businesses: the screen of that claim's site. */
    public static void open(int claim) {
        asked = true;
        CompoundTag t = new CompoundTag();
        t.putInt("claim", claim);
        send("open", t);
    }

    static void send(String action, CompoundTag data) { PacketDistributor.sendToServer(new EstateNet.Req(action, data)); }
}
