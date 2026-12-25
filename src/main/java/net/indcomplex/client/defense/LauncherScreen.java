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
import net.indcomplex.defense.LauncherMenu;
import net.indcomplex.defense.MissileLauncherBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class LauncherScreen extends AbstractContainerScreen<LauncherMenu> {
    private EditBox xBox, zBox;
    private boolean synced;

    public LauncherScreen(LauncherMenu m, Inventory inv, Component title) {
        super(m, inv, title);
        imageWidth = LauncherMenu.W; imageHeight = LauncherMenu.H;
        inventoryLabelY = 102; titleLabelX = 8; titleLabelY = 6;
    }

    @Override protected void init() {
        super.init();
        xBox = addRenderableWidget(new EditBox(font, leftPos + 62, topPos + 30, 52, 14, Component.literal("X")));
        zBox = addRenderableWidget(new EditBox(font, leftPos + 124, topPos + 30, 52, 14, Component.literal("Z")));
        for (EditBox b : new EditBox[]{xBox, zBox}) { b.setMaxLength(8); b.setFilter(s -> s.matches("-?\\d{0,7}")); }
        addRenderableWidget(Button.builder(Component.literal("Set target"), b -> send(false)).bounds(leftPos + 62, topPos + 50, 56, 16).build());
        addRenderableWidget(Button.builder(Component.literal("FIRE"), b -> send(true)).bounds(leftPos + 124, topPos + 50, 52, 16).build());
    }

    private void send(boolean fire) {
        int x = parse(xBox.getValue()), z = parse(zBox.getValue());
        DefenseClient.send(new DefNet.LauncherCmd(menu.pos, x, z, fire));
    }
    private static int parse(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }

    @Override protected void containerTick() {
        super.containerTick();
        if (!synced && menu.hasTarget()) { xBox.setValue(Integer.toString(menu.targetX())); zBox.setValue(Integer.toString(menu.targetZ())); synced = true; }
    }

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, 0xFF0E1410);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2D3A2F);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 78, 0xFF1F2A21);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 5, 0xFFB8A030);
        for (Slot s : menu.slots) g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF111611);
        g.drawString(font, "Missile", x + 12, y + 30, 0xFFB0B8B0, false);
        g.drawString(font, "X", x + 54, y + 33, 0xFFFFD060, false);
        g.drawString(font, "Z", x + 116, y + 33, 0xFFFFD060, false);
        String st = switch (menu.phase()) {
            case MissileLauncherBlockEntity.AIMING -> "AIMING";
            case MissileLauncherBlockEntity.LOCKED -> "LOCKED";
            case MissileLauncherBlockEntity.COOLDOWN -> "RELOADING";
            default -> menu.slots.get(0).hasItem() ? "READY" : "NO MISSILE";
        };
        g.drawString(font, "Status: " + st, x + 12, y + 70, menu.phase() == 0 && menu.slots.get(0).hasItem() ? 0xFF60E080 : 0xFFFFB040, false);
        if (menu.hasTarget()) {
            int d = menu.distance();
            boolean ok = d >= MissileLauncherBlockEntity.MIN_RANGE && d <= MissileLauncherBlockEntity.MAX_RANGE;
            g.drawString(font, d + " m  (range " + MissileLauncherBlockEntity.MIN_RANGE + "-" + MissileLauncherBlockEntity.MAX_RANGE + ")", x + 90, y + 70, ok ? 0xFF60E080 : 0xFFFF6060, false);
        }
        g.drawString(font, "Target Designator copies X and Z", x + 12, y + 86, 0xFF8FA090, false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
    }
}
