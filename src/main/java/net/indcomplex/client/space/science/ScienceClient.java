/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.science;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.space.ConsoleViews;
import net.indcomplex.space.science.Samples;
import net.indcomplex.space.science.ScienceNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.function.BiConsumer;

/** 040 moonmis, client: the Moon app on the tablet and the Moon tab of the flight console. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ScienceClient {
    private ScienceClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        ScienceNet.clientHandler = data -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (data.getBoolean("open") && !(mc.screen instanceof MissionScreen)) mc.setScreen(new MissionScreen());
            if (mc.screen instanceof MissionScreen s) s.got(data);
        });
        e.enqueueWork(() -> {
            TabletApps.add(44, "moonjobs", "Moon", 0xFF4A5A78, () -> new ItemStack(Samples.item(Samples.ROCK_ID)),
                    () -> Minecraft.getInstance().setScreen(new MissionScreen()), () -> 0);
            ConsoleViews.register("moonjobs", new Tab());
        });
    }

    /** short: how many are open, and the way to the board */
    private static final class Tab implements ConsoleViews.View {
        @Override public String title() { return "Moon"; }
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            if (!s.getBoolean("on")) { g.drawString(font, "Moon contracts are switched off right now.", x + 2, y + 4, 0xFF9FB0C0); return; }
            ListTag open = s.getList("active", Tag.TAG_COMPOUND);
            boolean over = mx >= x + w - 84 && mx < x + w - 2 && my >= y && my < y + 16;
            g.fill(x + w - 84, y, x + w - 2, y + 16, over ? 0xFF3F8FC4 : 0xFF2F6F9F);
            g.drawCenteredString(font, "Open board", x + w - 43, y + 4, 0xFFFFFFFF);
            g.drawString(font, "Open Moon contracts: " + open.size(), x + 2, y + 4, 0xFFF1F4F7);
            for (int i = 0; i < open.size() && 22 + (i + 1) * 24 <= h; i++) {
                CompoundTag c = open.getCompound(i);
                g.drawString(font, font.plainSubstrByWidth(c.getString("title") + ", " + c.getString("nation") + ": " + c.getString("pay"), w - 4), x + 2, y + 22 + i * 24, 0xFFFFD166);
                g.drawString(font, font.plainSubstrByWidth(c.getString("progress") + " " + c.getString("time"), w - 4), x + 2, y + 32 + i * 24, 0xFF9FB0C0);
            }
            if (open.isEmpty()) g.drawString(font, font.plainSubstrByWidth("Countries pay for samples, surveys, supplies and rescues on the Moon.", w - 4), x + 2, y + 24, 0xFF9FB0C0);
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
            if (!s.getBoolean("on") || mx < x + w - 84 || mx >= x + w - 2 || my < y || my >= y + 16) return false;
            send.accept("open", new CompoundTag());
            return true;
        }
    }
}
