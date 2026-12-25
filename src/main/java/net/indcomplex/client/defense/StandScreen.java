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
import net.indcomplex.defense.EngineStandBlockEntity;
import net.indcomplex.defense.StandMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class StandScreen extends AbstractContainerScreen<StandMenu> {
    public StandScreen(StandMenu m, Inventory inv, Component title) {
        super(m, inv, title);
        imageWidth = StandMenu.W; imageHeight = StandMenu.H;
        inventoryLabelY = 82; titleLabelX = 8; titleLabelY = 6;
    }
    @Override protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("STATIC FIRE"), b -> DefenseClient.send(new DefNet.StandCmd(menu.pos))).bounds(leftPos + 52, topPos + 36, 80, 18).build());
    }
    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, 0xFF14100C);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF3A322A);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 78, 0xFF221C16);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 5, 0xFFE0802A);
        for (Slot s : menu.slots) g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF120E0A);
        g.drawString(font, "Engine", x + 12, y + 28, 0xFFC8B8A0, false);
        int ph = menu.phase();
        String st = ph == EngineStandBlockEntity.COUNT ? "T-" + (menu.timer() / 20 + 1) : ph == EngineStandBlockEntity.BURN ? "BURN" : ph == EngineStandBlockEntity.COOL ? (menu.exploded() ? "ENGINE LOST" : "COOLDOWN") : menu.slots.get(0).hasItem() ? "READY" : "NO ENGINE";
        g.drawString(font, st, x + 140, y + 41, ph == EngineStandBlockEntity.BURN ? 0xFFFFB040 : menu.exploded() ? 0xFFFF5050 : 0xFF70E090, false);
        // thrust gauge
        g.drawString(font, "Thrust", x + 12, y + 62, 0xFFC8B8A0, false);
        g.fill(x + 48, y + 60, x + 188, y + 72, 0xFF0A0806);
        int w = (int) (138f * Math.min(1f, menu.thrust() / 190f));
        g.fill(x + 49, y + 61, x + 49 + w, y + 71, menu.thrust() > 150 ? 0xFFFF8A20 : 0xFFE0C030);
        g.drawString(font, menu.thrust() + " kN", x + 120, y + 62, 0xFFFFFFFF, false);
    }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) { super.render(g, mx, my, pt); renderTooltip(g, mx, my); }
}
