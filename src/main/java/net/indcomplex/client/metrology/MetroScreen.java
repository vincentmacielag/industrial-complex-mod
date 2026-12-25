/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.metrology;

import net.indcomplex.IndComplex;
import net.indcomplex.metrology.MetroNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/** A gauge reading (LCD and verdict), or the dial while indicating a lathe or mill. */
public class MetroScreen extends net.indcomplex.client.news.FitScreen {
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Register {
        @SubscribeEvent static void setup(FMLClientSetupEvent e) {
            MetroNet.client = t -> {
                Minecraft mc = Minecraft.getInstance();
                if (t.getString("op").equals("gone")) { if (mc.screen instanceof MetroScreen) mc.setScreen(null); }
                else if (mc.screen instanceof MetroScreen m && m.setup && t.getString("op").equals("setup")) { m.view = t; m.rebuildWidgets(); }
                else mc.setScreen(new MetroScreen(t));
            };
        }
    }

    private static final int W = 260, H = 170;
    private CompoundTag view;
    private final boolean setup;
    private int left, top, age;
    private float needle;

    private MetroScreen(CompoundTag t) {
        super(Component.literal("Metrology"));
        view = t;
        setup = t.getString("op").equals("setup");
    }

    private static void send(String op, int jaw, int step) {
        CompoundTag t = new CompoundTag();
        t.putString("op", op); t.putInt("jaw", jaw); t.putInt("step", step);
        PacketDistributor.sendToServer(new MetroNet.Act(t));
    }

    private void button(String label, int x, int y, int w, int jaw, int step) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> send("adjust", jaw, step)).bounds(left + x, top + y, w, 14).build());
    }

    @Override protected void init() {
        fit(W, H);
        left = (width - W) / 2;
        top = (height - H) / 2;
        if (!setup) return;
        boolean lathe = view.getBoolean("lathe");
        String[] names = lathe ? new String[]{"Jaw 1", "Jaw 2", "Jaw 3", "Jaw 4"} : new String[]{"Tap away", "", "Tap toward"};
        int row = 0;
        for (int i = 0; i < names.length; i++) {
            if (names[i].isEmpty()) continue;
            int y = 40 + row++ * 18;
            button(names[i] + " .05", 140, y, 66, i + 1, 5);
            button(".01", 210, y, 44, i + 1, 1);
        }
        addRenderableWidget(Button.builder(Component.literal("Lock it down"), b -> send("lock", 0, 0)).bounds(left + 140, top + H - 24, 114, 18).build()).active = view.getBoolean("ok");
    }

    @Override public void tick() { if (setup && ++age % 10 == 0) send("ping", 0, 0); }

    @Override public void removed() { if (setup) send("close", 0, 0); }

    private static String mm(int hundredths) { return String.format(Locale.ROOT, "%+.2f", hundredths / 100.0); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, 0xFF3A4654);
        g.fill(left, top, left + W, top + H, 0xF0161B22);
        if (!setup) {
            g.drawString(font, view.getString("tool") + "   " + view.getString("u"), left + 8, top + 8, 0xFFE8B84A, false);
            g.drawString(font, font.plainSubstrByWidth(view.getString("item"), W - 16), left + 8, top + 22, 0xFFFFFFFF, false);
            int y = top + 40;
            if (view.contains("lcd")) {
                g.fill(left + 8, y, left + W - 8, y + 34, 0xFF9FB89A);
                g.pose().pushPose();
                g.pose().translate(left + W / 2f, y + 6, 0);
                g.pose().scale(3f, 3f, 1f);
                String s = view.getString("lcd") + " mm";
                g.drawString(font, s, -font.width(s) / 2, 0, 0xFF18241A, false);
                g.pose().popPose();
                y += 42;
            }
            int v = view.getInt("verdict");
            var lines = view.getList("lines", 8);
            for (int i = 0; i < lines.size(); i++) {
                boolean last = i == lines.size() - 1;
                int colour = last && v == 1 ? 0xFF7BD88F : last && v == 2 ? 0xFFFF6B6B : last && v > 2 ? 0xFFFFC060 : 0xFFD0D6DE;
                for (var line : font.split(Component.literal(lines.getString(i)), W - 16)) { g.drawString(font, line, left + 8, y, colour, false); y += 11; }
            }
            return;
        }
        boolean lathe = view.getBoolean("lathe");
        g.drawString(font, lathe ? "INDICATE THE WORK (4-JAW)" : "TRAM THE VISE", left + 8, top + 8, 0xFFE8B84A, false);
        g.drawString(font, lathe ? "Tighten the jaw that reads higher, by half." : "Bring the right end to zero.", left + 8, top + 22, 0xFF9AA6B2, false);
        int x = view.getInt("x"), y = view.getInt("y");
        // the dial: the needle sweeps between the two readings
        int cx = left + 68, cy = top + 86, r = 40;
        for (int dy = -r; dy <= r; dy++) {
            int w = (int) Math.sqrt(r * r - dy * dy);
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, 0xFFE8E8E0);
        }
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10;
            int px = cx + (int) Math.round(Math.sin(a) * (r - 5)), py = cy - (int) Math.round(Math.cos(a) * (r - 5));
            g.fill(px - 1, py - 1, px + 1, py + 1, 0xFF303030);
        }
        float swing = (float) (0.5 - 0.5 * Math.cos((System.currentTimeMillis() % 3000) / 3000.0 * Math.PI * 2));
        needle = (lathe ? -2 * x : x) * swing;
        double a = needle / 100.0 * Math.PI * 2;
        for (int i = 0; i < r - 8; i++) {
            int px = cx + (int) Math.round(Math.sin(a) * i), py = cy - (int) Math.round(Math.cos(a) * i);
            g.fill(px, py, px + 1, py + 1, 0xFFC02020);
        }
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF303030);
        if (lathe) {
            g.drawString(font, "1: 0.00   3: " + mm(-2 * x), left + 8, top + 132, 0xFFFFFFFF, false);
            g.drawString(font, "2: 0.00   4: " + mm(-2 * y), left + 8, top + 144, 0xFFFFFFFF, false);
            g.drawString(font, "Lock at 0.02 or less", left + 8, top + 156, 0xFF7C8794, false);
        } else {
            g.drawString(font, "Left: 0.00   Right: " + mm(x), left + 8, top + 132, 0xFFFFFFFF, false);
            g.drawString(font, "Lock at 0.02 or less", left + 8, top + 144, 0xFF7C8794, false);
        }
        super.draw(g, mx, my, pt);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override public boolean isPauseScreen() { return false; }
}
