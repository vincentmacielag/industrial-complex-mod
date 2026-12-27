/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.IndComplex;
import net.indcomplex.client.vehicles.VehicleClient;
import net.indcomplex.core.Reg;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalNet;
import net.indcomplex.naval.ShipMissiles;
import net.indcomplex.naval.WarShip;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Gunboat missiles for the two people who may fire them: the jet's missile key and a line above the hotbar. */
public final class ShipMissileClient {
    private ShipMissileClient() {}

    private static WarShip mine(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof WarShip s && ShipMissiles.operator(s, mc.player) && ShipMissiles.on() ? s : null;
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(Naval.SHIP_MISSILE.get(), ShipMissileModel.Renderer::new); }
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("ship_missile_hud"), ShipMissileClient::hud); }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        private static boolean down;
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            boolean tap = false;
            while (VehicleClient.MISSILE.consumeClick()) tap = true;   // a tap shorter than a tick
            boolean now = mine(mc) != null && mc.screen == null && (tap || VehicleClient.MISSILE.isDown());
            if (now && !down) PacketDistributor.sendToServer(new NavalNet.ShipAction(NavalNet.MISSILE));
            down = now;
        }
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        WarShip s = mine(mc);
        if (s == null || GunView.on() || mc.options.hideGui || mc.screen != null) return;
        Component key = VehicleClient.MISSILE.getTranslatedKeyMessage(), line;
        int n = s.missiles(), max = ShipMissiles.tubes(s.cls()), col = 0xFFE0E6EA;
        if (n == 0) line = Component.translatable("hud.indcomplex.shipmissile.load", max, key);
        else if (s.lockId() >= 0 && mc.level.getEntity(s.lockId()) instanceof WarShip t) {
            double dx = t.getX() - s.getX(), dz = t.getZ() - s.getZ();
            float rel = Mth.wrapDegrees((float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) - mc.player.getYRot());
            String where = Math.abs(rel) < 25 ? "ahead" : Math.abs(rel) > 140 ? "behind" : rel > 0 ? "right" : "left";
            line = Component.translatable("hud.indcomplex.shipmissile.fire", n, max, t.getDisplayName(), (int) Math.hypot(dx, dz), Component.translatable("hud.indcomplex.shipmissile." + where), key);
            col = 0xFFFF6A50;
        } else line = Component.translatable("hud.indcomplex.shipmissile.lock", n, max, key);
        int w = mc.font.width(line), x = (g.guiWidth() - w) / 2, y = g.guiHeight() - 84;
        g.fill(x - 4, y - 3, x + w + 4, y + 10, 0x90000000);
        g.drawString(mc.font, line, x, y, col, false);
    }
}
