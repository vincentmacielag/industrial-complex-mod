/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.diplo;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Reg;
import net.indcomplex.factions.Diplo;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DiploClient {
    private DiploClient() {}
    private static String tName = ""; private static int tx, tz; private static boolean has;

    public static void setTarget(String name, int x, int z) { tName = name; tx = x; tz = z; has = true; }
    static void clearTarget() { has = false; }
    static boolean hasTarget() { return has; }
    /** x, z of the chosen destination, or null (mini map). */
    public static int[] target() { return has ? new int[]{tx, tz} : null; }

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            Diplo.clientState = DiploClient::state;
            TabletApps.add(30, "nations", "Nations", 0xFFB45309, () -> new ItemStack(Items.WHITE_BANNER), DiploClient::open, () -> 0);
        });
    }
    public static net.minecraft.client.KeyMapping MAP_KEY;
    @SubscribeEvent static void keys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent e) {
        e.register(MAP_KEY = new net.minecraft.client.KeyMapping("key.indcomplex.world_map", com.mojang.blaze3d.platform.InputConstants.KEY_J, "key.categories.indcomplex"));
    }
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post e) {
            var mc = Minecraft.getInstance();
            if (MAP_KEY != null && mc.player != null) while (MAP_KEY.consumeClick()) if (mc.screen == null) WorldMapScreen.open();
        }
    }
    @SubscribeEvent static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("nations_way"), DiploClient::drawWay); }

    static void open() {
        Minecraft.getInstance().setScreen(new NationsScreen());
        PacketDistributor.sendToServer(new Diplo.ReqPayload("open", "", ""));
    }
    static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NationsScreen s) s.apply(t);
        else if (mc.screen instanceof WorldMapScreen w) w.apply(t);
    }

    private static void drawWay(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!has || mc.player == null || (mc.options.hideGui && mc.screen == null)) return;
        double dx = tx - mc.player.getX(), dz = tz - mc.player.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 40) { has = false; mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("You have arrived: " + tName), true); return; }
        // angle from where you look to where it is (MC yaw: 0 = +z, so the bearing is atan2(-dx, dz))
        float want = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        float rel = Mth.wrapDegrees(want - mc.player.getYRot());
        String arrow = Math.abs(rel) < 20 ? "^" : Math.abs(rel) > 160 ? "v (behind you)" : rel > 0 ? ">>" : "<<";
        String s = tName + "  " + (int) dist + " m  " + arrow;
        int w = mc.font.width(s) + 12, x = (g.guiWidth() - w) / 2, y = 4;
        g.fill(x, y, x + w, y + 14, 0xC0141922);
        g.drawString(mc.font, s, x + 6, y + 3, 0xFFFBBF24, false);
    }
}
