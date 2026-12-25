/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.townlife;

import net.indcomplex.IndComplex;
import net.indcomplex.townlife.TownNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TownClient {
    private TownClient() {}
    public static boolean portrait = false;
    static long fadeStart = -1; static int fadeTotal; static String fadeText = "";

    public static void page(TownNet.PagePayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (p.close()) { if (mc.screen instanceof TownScreen) mc.setScreen(null); return; }
        if (mc.screen instanceof TownScreen ts) ts.update(p); else mc.setScreen(new TownScreen(p));
    }
    public static void fade(int ticks, String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownScreen) mc.setScreen(null);
        fadeStart = mc.level == null ? -1 : mc.level.getGameTime(); fadeTotal = ticks; fadeText = text;
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, "town_fade"), (g, dt) -> {
            Minecraft mc = Minecraft.getInstance();
            if (fadeStart < 0 || mc.level == null) return;
            float t = (mc.level.getGameTime() - fadeStart + dt.getGameTimeDeltaPartialTick(false)) / fadeTotal;
            if (t >= 1f) { fadeStart = -1; return; }
            float a = t < 0.25f ? t / 0.25f : t > 0.75f ? (1f - t) / 0.25f : 1f;
            int alpha = (int) (Math.max(0, Math.min(1, a)) * 255);
            int w = g.guiWidth(), h = g.guiHeight();
            g.fill(0, 0, w, h, alpha << 24);
            if (a > 0.5f) { int ta = (int) (Math.min(1f, (a - 0.5f) * 2f) * 255); g.drawCenteredString(mc.font, fadeText, w / 2, h / 2 - 4, (ta << 24) | 0xC8C8C8); }
        });
    }

    public static final class TownScreen extends Screen {
        TownNet.PagePayload pg;
        TownScreen(TownNet.PagePayload p) { super(Component.literal(p.name())); this.pg = p; }
        void update(TownNet.PagePayload p) { this.pg = p; rebuildWidgets(); }
        @Override protected void init() {
            int pw = Math.min(width - 20, 440), px = (width - pw) / 2, py = height - 150 - pg.choices().size() * 22;
            py = Math.max(10, py);
            int bx = px + 90, bw = pw - 100;
            List<FormattedCharSequence> lines = font.split(Component.literal(pg.text()), bw);
            int y = py + 38 + lines.size() * 10 + 8;
            for (int i = 0; i < pg.choices().size(); i++) {
                final int idx = i;
                addRenderableWidget(Button.builder(Component.literal(pg.choices().get(i)), b -> PacketDistributor.sendToServer(new TownNet.ChoicePayload(idx))).bounds(bx, y + i * 22, bw, 20).build());
            }
        }
        @Override public boolean isPauseScreen() { return false; }
        /** No blur/dim over the scene: the panel and the NPC behind it stay sharp. */
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {
            int pw = Math.min(width - 20, 440), px = (width - pw) / 2;
            int bw = pw - 100;
            List<FormattedCharSequence> lines = font.split(Component.literal(pg.text()), bw);
            int ph = 38 + lines.size() * 10 + 12 + pg.choices().size() * 22 + 10;
            int py = Math.max(10, height - 150 - pg.choices().size() * 22);
            g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFF000000);
            g.fill(px, py, px + pw, py + ph, 0xE01A1C22);
            g.fill(px, py, px + 84, py + ph, 0xFF23262F);
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.level.getEntity(pg.entityId()) instanceof LivingEntity le)
            { portrait = true; try { InventoryScreen.renderEntityInInventoryFollowsMouse(g, px + 2, py + 4, px + 82, py + Math.min(ph - 4, 140), 38, 0.0625f, mx, my, le); } finally { portrait = false; } }
            g.drawString(font, pg.name(), px + 90, py + 8, 0xFFFFFF, true);
            g.drawString(font, pg.role(), px + 90, py + 20, 0xE0B040, false);
            int y = py + 36;
            for (FormattedCharSequence l : lines) { g.drawString(font, l, px + 90, y, 0xD8D8D8, false); y += 10; }
            super.render(g, mx, my, pt);
        }
    }
}
