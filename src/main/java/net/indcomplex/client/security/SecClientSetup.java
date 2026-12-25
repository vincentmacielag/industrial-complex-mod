/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.security;

import com.mojang.blaze3d.systems.RenderSystem;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.security.SecEntities;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SecClientSetup {
    private SecClientSetup() {}
    static final ResourceLocation STAR = Reg.id("textures/gui/wanted_star.png"), STAR_OFF = Reg.id("textures/gui/wanted_star_off.png");

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(SecBlocks.VAULT_DOOR_BE.get(), VaultDoorRenderer::new);
        e.registerBlockEntityRenderer(SecBlocks.CAMERA_BE.get(), CameraRenderer::new);
        e.registerBlockEntityRenderer(SecBlocks.SIREN_BE.get(), SirenRenderer::new);
        e.registerEntityRenderer(SecEntities.GUARD.get(), GuardRenderer::new);
    }

    @SubscribeEvent
    public static void gui(RegisterGuiLayersEvent e) {
        e.registerAboveAll(Reg.id("wanted"), SecClientSetup::hud);
    }

    static void hud(GuiGraphics g, DeltaTracker dt) {
        int lvl = ClientWanted.level;
        if (lvl <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        int w = g.guiWidth();
        long t = System.currentTimeMillis();
        boolean flash = (t / 350) % 2 == 0;
        int x0 = w - 5 * 13 - 6, y0 = 6;
        // backing plate
        g.fill(x0 - 4, y0 - 3, w - 2, y0 + 25, 0x99000000);
        g.fill(x0 - 4, y0 - 3, w - 2, y0 - 2, flash && ClientWanted.alarmSecs > 0 ? 0xFFFF3030 : 0xFF6A1A1A);
        g.drawString(mc.font, "WANTED", x0, y0 + 14, flash && ClientWanted.alarmSecs > 0 ? 0xFFFF5555 : 0xFFE8C040, true);
        for (int i = 0; i < 5; i++) {
            boolean on = i < lvl;
            ResourceLocation tex = on ? STAR : STAR_OFF;
            RenderSystem.enableBlend();
            if (on && ClientWanted.alarmSecs > 0 && !flash) RenderSystem.setShaderColor(1f, 0.55f, 0.45f, 1f);
            g.blit(tex, x0 + i * 13, y0, 0, 0, 11, 11, 11, 11);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
        if (ClientWanted.fadeSecs > 0) {
            int sec = Math.max(0, ClientWanted.fadeSecs - (int) ((t - ClientWanted.receivedAt) / 1000));
            g.drawString(mc.font, sec + "s", w - 8 - mc.font.width(sec + "s"), y0 + 14, 0xFFB0B0B0, true);
        }
    }
}
