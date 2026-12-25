/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.minemgmt;

import net.indcomplex.minemgmt.MineNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MineClient {
    private MineClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        MineNet.clientHandler = d -> Minecraft.getInstance().execute(() -> snapshot(d));
    }

    private static void snapshot(CompoundTag d) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof MineScreen s && s.pad.equals(d.getString("pad"))) s.apply(d);
        else if (d.getBoolean("open") && !d.contains("no")) {
            MineScreen s = new MineScreen(d.getString("pad"), d, null);
            mc.setScreen(s);
            s.apply(d);
        }
    }

    public static void open(String pad, CompoundTag where) {
        MineScreen s = new MineScreen(pad, where, Minecraft.getInstance().screen);
        Minecraft.getInstance().setScreen(s);
        s.send("open", null);
    }

    static void send(String action, CompoundTag data) { PacketDistributor.sendToServer(new MineNet.Req(action, data)); }
}
