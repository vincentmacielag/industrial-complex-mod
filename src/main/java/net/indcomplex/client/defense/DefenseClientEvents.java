/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.defense;

import net.indcomplex.IndComplex;
import net.indcomplex.defense.DefNet;
import net.indcomplex.defense.GunItem;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Game-bus client events: reload key, auto-fire polling, recoil recovery. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
public final class DefenseClientEvents {
    private DefenseClientEvents() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (DefenseClient.recover > 0.01f) {
            float step = DefenseClient.recover * 0.3f;
            mc.player.setXRot(mc.player.getXRot() + step);
            DefenseClient.recover -= step;
        }
        boolean gun = mc.player.getMainHandItem().getItem() instanceof GunItem;
        while (DefenseClient.RELOAD.consumeClick()) if (gun && mc.screen == null && !(mc.player.getVehicle() instanceof net.indcomplex.vehicles.Fighter)) PacketDistributor.sendToServer(new DefNet.Reload());
        if (gun && mc.screen == null && mc.options.keyUse.isDown() && ((GunItem) mc.player.getMainHandItem().getItem()).gun.auto)
            PacketDistributor.sendToServer(new DefNet.HoldFire());
    }
}
