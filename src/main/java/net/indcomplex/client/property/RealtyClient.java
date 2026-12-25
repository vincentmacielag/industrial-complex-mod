/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.property;

import net.indcomplex.IndComplex;
import net.indcomplex.property.ForSaleSignBE;
import net.indcomplex.property.Property;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/** Client side of the realty module: opens the screen from the server snapshot, draws FOR SALE sign text and the waypoint HUD. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RealtyClient {
    private RealtyClient() {}

    public static BlockPos waypoint;
    public static String waypointName = "";

    public static void open(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RealtyScreen s) s.update(t);
        else if (!t.contains("peek"))   // a late answer to the sale check never opens the screen again
             mc.setScreen(new RealtyScreen(t));
    }

    public static void setWaypoint(BlockPos p, String name) { waypoint = p; waypointName = name; }
    public static void clearWaypoint() { waypoint = null; }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Property.FOR_SALE_BE.get(), ForSaleSignRenderer::new);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, "realty_waypoint"), RealtyClient::drawWaypoint);
    }

    private static void drawWaypoint(GuiGraphics g, net.minecraft.client.DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (waypoint == null || mc.player == null || mc.options.hideGui) return;
        double dx = waypoint.getX() + 0.5 - mc.player.getX(), dz = waypoint.getZ() + 0.5 - mc.player.getZ();
        int dist = (int) Math.sqrt(dx * dx + dz * dz);
        if (dist < 4) { waypoint = null; return; }
        double ang = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot();
        ang = ((ang % 360) + 540) % 360 - 180;           // -180..180, 0 = straight ahead
        String arrow = Math.abs(ang) < 22.5 ? "\u2191" : Math.abs(ang) > 157.5 ? "\u2193" : ang > 0 ? (ang < 67.5 ? "\u2196" : ang < 112.5 ? "\u2190" : "\u2199") : (ang > -67.5 ? "\u2197" : ang > -112.5 ? "\u2192" : "\u2198");
        String s = arrow + "  " + waypointName + "  " + dist + " m";
        int w = mc.font.width(s);
        int x = g.guiWidth() / 2 - w / 2, y = 6;
        g.fill(x - 4, y - 3, x + w + 4, y + 11, 0x99101418);
        g.fill(x - 4, y - 3, x - 2, y + 11, 0xFFE8A428);
        g.drawString(mc.font, s, x, y, 0xFFFFD27A, true);
    }
}
