/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.construct;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.construct.Construct;
import net.indcomplex.construct.ConstructNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the builders: the Tablet app "Builders", the planners' screen and the outline that follows the crosshair. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConstructClient {
    private ConstructClient() {}
    /** last price list and job list from the server */
    static CompoundTag last = new CompoundTag();

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            ConstructNet.clientState = ConstructClient::state;
            ConstructNet.openPlanner = ConstructClient::open;
            TabletApps.add(41, "builders", "Builders", 0xFFB45309, () -> new ItemStack(Construct.SITE_PLANNER.get()), () -> open("build"), () -> 0);
            NeoForge.EVENT_BUS.addListener(Ghost::input);
            NeoForge.EVENT_BUS.addListener(Ghost::world);
            NeoForge.EVENT_BUS.addListener(Ghost::hud);
            NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut ev) -> { Ghost.stop(); last = new CompoundTag(); });
        });
    }

    static void open(String tab) {
        if (tab.equals("walls")) { net.indcomplex.client.fort.FortClient.open(true); return; }
        openByHand(tab);
    }

    public static void openByHand(String tab) {
        Ghost.stop();
        Minecraft.getInstance().setScreen(new BuildersScreen(tab));
        CompoundTag t = new CompoundTag(); t.putString("a", "open");
        send(t);
    }
    static void send(CompoundTag t) { PacketDistributor.sendToServer(new ConstructNet.Req(t)); }
    static void state(CompoundTag t) {
        last = t;
        net.indcomplex.client.milbase.BaseClient.learn(t.getList("weapons", net.minecraft.nbt.Tag.TAG_COMPOUND));   // 042 milbase
        if (t.contains("ask")) {
            CompoundTag again = t.getCompound("again");
            var mc = Minecraft.getInstance();
            mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> { mc.setScreen(null); if (yes) send(again); },
                    net.minecraft.network.chat.Component.literal("Before the crew starts"), net.minecraft.network.chat.Component.literal(t.getString("ask")),
                    net.minecraft.network.chat.Component.literal(t.getString("ask").contains("Clear it and build") ? "Clear it and build" : "Build anyway"), net.minecraft.network.chat.Component.literal("Cancel")));
            return;
        }
        if (Minecraft.getInstance().screen instanceof BuildersScreen s) s.refresh();
    }

    static long price(long base, double mult) { return Math.max(10, Math.round(base * mult / 10.0) * 10L); }
    static String money(long v) { return "$" + String.format("%,d", v); }
}
