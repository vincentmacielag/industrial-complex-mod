/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.ArrayDeque;
import java.util.List;

/** Client entry for the Tablet: opens/updates the screen from server snapshots and draws the BREAKING banner. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class NewsClient {
    private NewsClient() {}

    private static final class Toast { String kind, headline; int color; long start; }
    private static final ArrayDeque<Toast> QUEUE = new ArrayDeque<>();
    private static final long SHOW_MS = 6500;

    public static void snapshot(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TabletScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) {
            TabletScreen s = new TabletScreen();
            mc.setScreen(s);
            s.apply(t);
        }
    }

    public static void breaking(String kind, String headline, int color) {
        if (QUEUE.size() >= 4) return;
        Toast t = new Toast();
        t.kind = kind; t.headline = headline; t.color = color;
        QUEUE.add(t);
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8f));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.2f));
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(Reg.id("news_breaking"), NewsClient::drawToast);
    }

    private static void drawToast(GuiGraphics g, DeltaTracker dt) {
        Toast t = QUEUE.peek();
        if (t == null) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (t.start == 0) t.start = now;
        long age = now - t.start;
        if (age > SHOW_MS) { QUEUE.poll(); return; }
        if (mc.options.hideGui && mc.screen == null) return;
        int sw = g.guiWidth();
        int w = Math.min(sw - 20, 300);
        List<net.minecraft.util.FormattedCharSequence> lines = mc.font.split(FormattedText.of(t.headline), w - 16);
        int n = Math.min(2, lines.size());
        int h = 20 + n * 10;
        float slide = age < 350 ? age / 350f : age > SHOW_MS - 350 ? (SHOW_MS - age) / 350f : 1f;
        slide = 1f - (1f - slide) * (1f - slide);
        int x = (sw - w) / 2;
        int y = 26 - (int) ((1f - slide) * (h + 30));
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        g.fill(x, y, x + w, y + h, 0xF0141922);
        boolean flash = (now / 300) % 2 == 0;
        g.fill(x, y, x + w, y + 11, flash ? 0xFFC81E1E : 0xFF9B1717);
        g.drawString(mc.font, "BREAKING", x + 5, y + 2, 0xFFFFFFFF, false);
        String tag = TabletScreen.kindLabel(t.kind);
        g.drawString(mc.font, tag, x + w - 5 - mc.font.width(tag), y + 2, 0xFFFFE0E0, false);
        for (int i = 0; i < n; i++) g.drawString(mc.font, lines.get(i), x + 8, y + 15 + i * 10, 0xFFE6EAF0, false);
        g.fill(x, y + h - 2, x + w, y + h, (t.color & 0x00FFFFFF) | 0xFF000000);
    }
}
