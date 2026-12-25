/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.estate;

import net.indcomplex.estate.BuildNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class BuildClient {
    private BuildClient() {}
    private static boolean asked;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        BuildNet.handler = t -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof BuildScreen s) s.apply(t);
            else if (asked || t.getBoolean("open")) { BuildScreen s = new BuildScreen(); mc.setScreen(s); s.apply(t); }
            asked = false;
        };
    }

    public static void open(int claim) {
        asked = true;
        CompoundTag t = new CompoundTag();
        t.putInt("claim", claim);
        send("view", t);
    }

    static void send(String action, CompoundTag data) { PacketDistributor.sendToServer(new BuildNet.Req(action, data)); }
}
