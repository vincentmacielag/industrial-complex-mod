/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.fort;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.fort.FortNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FortClient {
    private FortClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            FortNet.clientHandler = (kind, data) -> {
                var mc = Minecraft.getInstance();
                if (kind.equals("noland")) {
                    if (mc.screen instanceof net.indcomplex.client.news.TabletScreen ts) ts.notice(data.getString("why"));
                    else if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(data.getString("why")), false);
                    return;
                }
                if (mc.screen instanceof FortScreen s) {
                    if (kind.equals("opts")) s.options(data); else if (kind.equals("progress")) s.progress(data); else s.update(data);
                } else if (kind.equals("open")) mc.setScreen(new FortScreen(data));
                else if (kind.equals("byhand")) net.indcomplex.client.construct.ConstructClient.openByHand("walls");
            };
            TabletApps.add(46, "defenses", "Defenses", 0xFF4B5563, () -> new ItemStack(net.indcomplex.war.War.COMMAND_POST.get()), () -> open(false), () -> 0);
        });
    }

    /** Asks the server for the screen; from the Wall Planner it may answer "draw by hand" instead. */
    public static void open(boolean fromPlanner) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("planner", fromPlanner);
        PacketDistributor.sendToServer(new FortNet.Req("open", t));
    }
}
