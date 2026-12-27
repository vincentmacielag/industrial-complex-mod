/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.datacenter;

import net.indcomplex.IndComplex;
import net.indcomplex.datacenter.DcNet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-side registration for the tabbed Data Center Console UI. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DcClient {
    private DcClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> DcNet.clientHandler = d -> Minecraft.getInstance().execute(() -> apply(d)));
    }

    private static void apply(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = BlockPos.of(t.getLong("pos"));
        boolean openHere = mc.screen instanceof DcConsoleScreen s && s.at(pos);
        if (t.getBoolean("close")) {
            if (openHere) mc.setScreen(null);
        } else if (openHere) {
            ((DcConsoleScreen) mc.screen).apply(t);
        } else if (t.getBoolean("open")) {
            mc.setScreen(new DcConsoleScreen(pos, t));
        }
    }
}
