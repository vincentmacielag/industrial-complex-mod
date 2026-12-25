/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.haul;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Reg;
import net.indcomplex.haul.HaulNet;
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
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of hauling: the Tablet tile, the screen, and the line with the arrow to the yard. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HaulClient {
    private HaulClient() {}
    static boolean viaTablet, showLine = true;
    private static CompoundTag line = new CompoundTag();
    private static long lineAt;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(29, "hauling", "Hauling", 0xFF0F766E,
                () -> new ItemStack(Items.MINECART),
                () -> { viaTablet = true; send("open", 0); },
                () -> 0));
    }
    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("haul_line"), HaulClient::draw); }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void left(ClientPlayerNetworkEvent.LoggingOut e) { line = new CompoundTag(); }
    }

    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof HaulScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) {
            if (t.getBoolean("cmd")) viaTablet = false;
            HaulScreen s = new HaulScreen(viaTablet);
            mc.setScreen(s);
            s.apply(t);
        }
    }
    public static void hud(CompoundTag t) { line = t; lineAt = System.currentTimeMillis(); }

    static void send(String action, int id) { PacketDistributor.sendToServer(new HaulNet.Act(action, id)); }

    private static final String[] ARROWS = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};

    private static void draw(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!showLine || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        if (!line.contains("line") || System.currentTimeMillis() - lineAt > 3000) return;
        double dx = line.getInt("x") - mc.player.getX(), dz = line.getInt("z") - mc.player.getZ();
        int dist = (int) Math.hypot(dx, dz);
        float rel = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getViewYRot(1f));   // 0 = straight ahead
        String head = dist <= 16 ? "You are at the yard" : ARROWS[Math.floorMod(Math.round(rel / 45f), 8)] + " " + dist + " m";
        String s = head + "  |  " + line.getString("line");
        int w = mc.font.width(s) + 12, x = (g.guiWidth() - w) / 2, y = 20;
        g.fill(x, y, x + w, y + 14, 0xC0141922);
        g.drawString(mc.font, s, x + 6, y + 3, 0xFF5EEAD4, false);
    }
}
