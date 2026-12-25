/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import net.indcomplex.defense.DefNet;
import net.indcomplex.defense.LaunchPadBlockEntity;
import net.indcomplex.defense.PadMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class PadScreen extends AbstractContainerScreen<PadMenu> {
    public PadScreen(PadMenu m, Inventory inv, Component title) {
        super(m, inv, title);
        imageWidth = PadMenu.W; imageHeight = PadMenu.H;
        inventoryLabelY = 94; titleLabelX = 8; titleLabelY = 6;
    }

    @Override protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("START COUNTDOWN"), b -> DefenseClient.send(new DefNet.PadCmd(menu.pos, 0))).bounds(leftPos + 76, topPos + 40, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Abort"), b -> DefenseClient.send(new DefNet.PadCmd(menu.pos, 1))).bounds(leftPos + 76, topPos + 64, 50, 16).build());
    }

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, 0xFF10121A);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2A3040);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 88, 0xFF1C2230);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 5, 0xFFD05030);
        for (Slot s : menu.slots) g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF101420);
        g.drawString(font, "Rocket", x + 52, y + 44, 0xFFB0B8C8, false);
        g.drawString(font, "Payload", x + 52, y + 74, 0xFFB0B8C8, false);
        String st = menu.phase() == LaunchPadBlockEntity.COUNTDOWN ? "T-" + (menu.countdown() / 20 + 1) : menu.phase() == LaunchPadBlockEntity.LAUNCHED ? "PAD RESETTING" : "STANDBY";
        g.drawString(font, st, x + 12, y + 20, 0xFFFFC040, false);
        g.drawString(font, "Satellites unlock perks once in orbit", x + 12, y + 90 - 8, 0xFF8890A0, false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
    }
}
