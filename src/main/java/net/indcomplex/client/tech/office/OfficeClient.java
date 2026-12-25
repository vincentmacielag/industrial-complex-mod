/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.tech.office;

import net.indcomplex.IndComplex;
import net.indcomplex.client.business.BizClient;
import net.indcomplex.tech.office.OfficeNet;
import net.indcomplex.tech.office.TechOffice;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client side of the office computer: shows its screen, and says on the four computer items that they can be set down. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OfficeClient {
    private OfficeClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            OfficeNet.clientHandler = d -> Minecraft.getInstance().execute(() -> state(d));
            NeoForge.EVENT_BUS.addListener((ItemTooltipEvent t) -> {
                if (TechOffice.kindOf(t.getItemStack()) != null)
                    t.getToolTip().add(Component.translatable("tooltip.indcomplex.office_place").withStyle(ChatFormatting.GRAY));
            });
        });
    }

    private static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = BlockPos.of(t.getLong("pos"));
        boolean here = mc.screen instanceof OfficeScreen s && s.at(pos);
        if (t.getBoolean("close")) { if (here) mc.setScreen(null); }
        else if (t.getBoolean("business")) BizClient.openApp();
        else if (here) ((OfficeScreen) mc.screen).apply(t);
        else if (t.getBoolean("open")) mc.setScreen(new OfficeScreen(pos, t));
    }
}
