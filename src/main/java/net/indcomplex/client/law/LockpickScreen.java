/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.law;

import net.indcomplex.law.LawNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Five-pin lockpicking: press SPACE / click when the sliding pick is over the green notch. A miss resets the pins; three misses snap the pick. */
public class LockpickScreen extends Screen {
    private final BlockPos door;
    private int pins = 0, misses = 0, tick; private float pos; private float zone; private int flash, flashCol;
    private final java.util.Random rnd = new java.util.Random();
    public LockpickScreen(BlockPos door) { super(Component.literal("Picking the lock")); this.door = door; newZone(); }
    private void newZone() { zone = 0.15f + rnd.nextFloat() * 0.7f; }
    private float speed() { return 0.022f + pins * 0.006f; }
    @Override public void tick() {
        tick++; pos = 0.5f + 0.5f * (float) Math.sin(tick * speed() * 3.2f);
        if (flash > 0) flash--;
    }
    private void attempt() {
        float half = 0.065f;
        if (Math.abs(pos - zone) < half) {
            pins++; flash = 6; flashCol = 0xFF40E060; newZone();
            if (pins >= 5) { PacketDistributor.sendToServer(new LawNet.PickDone(door, true)); onClose(); }
        } else {
            misses++; pins = 0; flash = 8; flashCol = 0xFFE04040; newZone();
            if (misses >= 3) { PacketDistributor.sendToServer(new LawNet.PickDone(door, false)); onClose(); }
        }
    }
    @Override public boolean keyPressed(int k, int s, int m) { if (k == GLFW.GLFW_KEY_SPACE || k == GLFW.GLFW_KEY_ENTER) { attempt(); return true; } return super.keyPressed(k, s, m); }
    @Override public boolean mouseClicked(double x, double y, int b) { attempt(); return true; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int cx = width / 2, cy = height / 2, bw = 200;
        g.fill(cx - 120, cy - 60, cx + 120, cy + 50, 0xD0181410);
        g.fill(cx - 120, cy - 60, cx + 120, cy - 58, 0xFFC09030);
        g.drawCenteredString(font, "Picking the lock", cx, cy - 52, 0xFFE0A0);
        g.drawCenteredString(font, "SPACE / click when the pick is over the green notch", cx, cy - 40, 0xB0B0B0);
        for (int i = 0; i < 5; i++) {
            int x = cx - 50 + i * 22; boolean set = i < pins;
            g.fill(x, cy - 28 - (set ? 10 : 0), x + 10, cy - 8, set ? 0xFF50D070 : 0xFF808890);
            g.fill(x, cy - 8, x + 10, cy, 0xFF404048);
        }
        g.fill(cx - bw / 2, cy + 8, cx + bw / 2, cy + 26, 0xFF28282C);
        int zx = cx - bw / 2 + (int) (zone * bw);
        g.fill(zx - 7, cy + 8, zx + 7, cy + 26, 0xFF2A8A40);
        int px = cx - bw / 2 + (int) (pos * bw);
        g.fill(px - 2, cy + 4, px + 2, cy + 30, flash > 0 ? flashCol : 0xFFE8E8F0);
        g.drawCenteredString(font, "Pins " + pins + "/5   Snaps " + misses + "/3", cx, cy + 36, 0xFFFFFF);
    }
}
