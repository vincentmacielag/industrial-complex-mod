/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.cnc.CncMenu;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.cnc.DesktopCncBlockEntity.State;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

/** Desktop CNC GUI: stock / card / book slots, run + stop, progress, current line, errors. */
public class CncScreen extends AbstractContainerScreen<CncMenu> {
    public CncScreen(CncMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = CncMenu.W; imageHeight = CncMenu.H;
        inventoryLabelY = 102; titleLabelY = 4;
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("Run"), b -> click(0)).bounds(leftPos + 40, topPos + 22, 44, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Stop"), b -> click(1)).bounds(leftPos + 88, topPos + 22, 44, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Editor"), b -> openEditor()).bounds(leftPos + 40, topPos + 42, 92, 16).build());
    }

    private void openEditor() {
        DesktopCncBlockEntity be = menu.be;
        if (be == null || minecraft == null) return;
        String text = be.program;
        var card = be.inv.getStackInSlot(DesktopCncBlockEntity.CARD);
        var pd = card.get(net.indcomplex.cnc.Cnc.PROGRAM.get());
        if (pd != null && !pd.text().isEmpty()) text = pd.text();
        EditorScreen.openFor(be.kind(), be.progName.isEmpty() ? (pd != null ? pd.name() : "program") : be.progName, text, EditorScreen.Mode.MACHINE, be.getBlockPos());
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2F36);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF3A4049);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 14, 0xFF22262C);
        slotBox(g, x + CncMenu.STOCK_X, y + CncMenu.STOCK_Y); slotBox(g, x + CncMenu.CARD_X, y + CncMenu.CARD_Y);
        slotBox(g, x + CncMenu.BOOK_X, y + CncMenu.BOOK_Y); slotBox(g, x + CncMenu.OUT_X, y + CncMenu.OUT_Y);
        g.drawString(font, "Stock", x + 36 - 22 + 2, y + 14 + 0, 0xFF9AA4B0, false);
        g.drawString(font, "Card", x + CncMenu.CARD_X + 22, y + CncMenu.CARD_Y + 5, 0xFF9AA4B0, false);
        g.drawString(font, "Book & Quill", x + CncMenu.BOOK_X + 22, y + CncMenu.BOOK_Y + 5, 0xFF9AA4B0, false);
        g.drawString(font, "Part", x + CncMenu.OUT_X - 22, y + CncMenu.OUT_Y + 5, 0xFF9AA4B0, false);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) slotBox(g, x + 8 + c * 18, y + 114 + r * 18);
        for (int c = 0; c < 9; c++) slotBox(g, x + 8 + c * 18, y + 172);
        // status panel
        int px = x + 8, py = y + 100 - 0;
        State st = menu.state();
        int bx = x + 40, by = y + 64, bw = 92;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 9, 0xFF14171B);
        g.fill(bx, by, bx + Math.round(bw * menu.progress()), by + 8, st == State.DONE ? 0xFF4CAF50 : 0xFF3E8ED8);
        String s = st == State.RUNNING ? String.format("Cutting  line %d  (%d%%)", menu.line(), Math.round(menu.progress() * 100))
                : st == State.DONE ? "Done" : "Idle";
        g.drawString(font, s, bx, by + 11, 0xFFE6EAF0, false);
        DesktopCncBlockEntity be = menu.be;
        if (be != null) {
            String m = be.message == null ? "" : be.message;
            if (!m.isEmpty()) {
                List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(m), 120);
                int ly = by + 22;
                for (int i = 0; i < Math.min(3, lines.size()); i++) { g.drawString(font, lines.get(i), bx, ly, 0xFFFF8A80, false); ly += 9; }
            } else if (!be.progName.isEmpty()) {
                g.drawString(font, be.progName, bx, by + 22, 0xFF9AA4B0, false);
            }
        }
        g.drawString(font, "Game simulation - not a real cut", x + 8, y + 100 - 0 - 0 + 0 - 0, 0x00000000, false);
    }

    private static void slotBox(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF14171B);
        g.fill(x, y, x + 16, y + 16, 0xFF555C66);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
    }
}
