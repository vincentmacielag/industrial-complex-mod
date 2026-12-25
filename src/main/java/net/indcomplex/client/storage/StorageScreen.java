/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.storage;

import net.indcomplex.storage.StorageMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Storage units: scrolling slot grid with a search box; the workbench adds a crafting grid on the left. */
public class StorageScreen extends AbstractContainerScreen<StorageMenu> {
    private static final int C = StorageMenu.COLS;
    private EditBox search;
    private String query = "";
    /** Storage slot indices that match the search (all of them when it is empty). Recomputed only when the text changes. */
    private final List<Integer> shown = new ArrayList<>();
    private int scroll;
    private boolean dragging;

    public StorageScreen(StorageMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = menu.left + StorageMenu.PANEL;
        imageHeight = 18 + menu.rows * 18 + 13 + 76 + 7;
        titleLabelX = menu.left + 8;
        inventoryLabelX = menu.left + 8;
        inventoryLabelY = 18 + menu.rows * 18 + 2;
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(font, leftPos + menu.left + StorageMenu.PANEL - 79, topPos + 5, 70, 10, Component.translatable("gui.indcomplex.storage.search"));
        search.setBordered(false);
        search.setTextColor(0xFFFFFF);
        search.setMaxLength(40);
        search.setValue(query);
        search.setHint(Component.translatable("gui.indcomplex.storage.search").withColor(0x808080));
        search.setResponder(s -> { query = s; scroll = 0; filter(); layout(); });
        addRenderableWidget(search);
        filter();
        layout();
    }

    private void filter() {
        shown.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < menu.size; i++) {
            if (q.isEmpty()) { shown.add(i); continue; }
            ItemStack s = menu.slots.get(i).getItem();
            if (s.isEmpty()) continue;
            if (s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)
                    || BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().contains(q.replace(' ', '_'))) shown.add(i);
        }
    }

    private int maxScroll() { return Math.max(0, (shown.size() + C - 1) / C - menu.rows); }

    /** Put the matching slots of the current page on the grid and everything else off screen. */
    private void layout() {
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        boolean[] placed = new boolean[menu.size];
        for (int cell = 0; cell < menu.rows * C; cell++) {
            int k = scroll * C + cell;
            if (k >= shown.size()) break;
            int i = shown.get(k);
            placed[i] = true;
            move(i, menu.left + 8 + (cell % C) * 18, 18 + (cell / C) * 18, true);
        }
        for (int i = 0; i < menu.size; i++) if (!placed[i]) move(i, -2000, -2000, false);
    }

    private void move(int i, int x, int y, boolean on) {
        Slot old = menu.slots.get(i);
        if (old.x == x && old.y == y && old.isActive() == on) return;
        Slot s = new StorageMenu.StorageSlot(old.container, old.getContainerSlot(), x, y, on);
        s.index = i;
        menu.slots.set(i, s);
    }

    private int barX() { return menu.left + 174; }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        panel(g, x + menu.left, y, StorageMenu.PANEL, imageHeight);
        g.fill(x + menu.left + StorageMenu.PANEL - 82, y + 4, x + menu.left + StorageMenu.PANEL - 7, y + 15, 0xFF000000);
        for (int cell = 0; cell < menu.rows * C; cell++) {
            boolean used = scroll * C + cell < shown.size();
            well(g, x + menu.left + 7 + (cell % C) * 18, y + 17 + (cell / C) * 18, used ? 0xFF8B8B8B : 0xFFADADAD);
        }
        for (Slot s : menu.slots) if (s.index >= menu.size && !(menu.bench && s.index == menu.size + 36)) well(g, x + s.x - 1, y + s.y - 1, 0xFF8B8B8B);
        // scroll bar
        int bx = x + barX(), by = y + 17, bh = menu.rows * 18;
        g.fill(bx, by, bx + 12, by + bh, 0xFF373737);
        g.fill(bx + 1, by + 1, bx + 11, by + bh - 1, 0xFF8B8B8B);
        int max = maxScroll();
        int th = max == 0 ? bh - 2 : Math.max(8, (bh - 2) * menu.rows / (menu.rows + max));
        int ty = by + 1 + (max == 0 ? 0 : (bh - 2 - th) * scroll / max);
        g.fill(bx + 1, ty, bx + 11, ty + th, max == 0 ? 0xFFAAAAAA : 0xFFE8E8E8);
        g.fill(bx + 2, ty + th - 1, bx + 11, ty + th, 0xFF555555);
        if (menu.bench) {
            panel(g, x, y, StorageMenu.SIDE - 3, 120);
            for (Slot s : menu.slots) if (s.index > menu.size + 36) well(g, x + s.x - 1, y + s.y - 1, 0xFF8B8B8B);
            g.fill(x + 36, y + 76, x + 42, y + 83, 0xFF6E6E6E);
            g.fill(x + 33, y + 83, x + 45, y + 85, 0xFF6E6E6E);
            g.fill(x + 36, y + 85, x + 42, y + 87, 0xFF6E6E6E);
            well(g, x + 29, y + 95, 0xFF8B8B8B);
        }
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6);
        g.fill(x + 1, y + 1, x + w - 2, y + 2, 0xFFFFFFFF);
        g.fill(x + 1, y + 1, x + 2, y + h - 2, 0xFFFFFFFF);
        g.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, 0xFF555555);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, 0xFF555555);
    }

    private static void well(GuiGraphics g, int x, int y, int inner) {
        g.fill(x, y, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x, y, x + 17, y + 17, 0xFF373737);
        g.fill(x + 1, y + 1, x + 17, y + 17, inner);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, font.plainSubstrByWidth(title.getString(), StorageMenu.PANEL - 92), titleLabelX, titleLabelY, 0x404040, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        int used = 0;
        for (int i = 0; i < menu.size; i++) if (menu.slots.get(i).hasItem()) used++;
        String count = used + " / " + menu.size;
        g.drawString(font, count, menu.left + StorageMenu.PANEL - 8 - font.width(count), inventoryLabelY, 0x606060, false);
        if (shown.isEmpty()) g.drawCenteredString(font, Component.translatable("gui.indcomplex.storage.none"), menu.left + 89, 18 + menu.rows * 9 - 4, 0x404040);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (maxScroll() > 0 && dy != 0) {
            scroll -= (int) Math.signum(dy);
            layout();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void drag(double my) {
        int bh = menu.rows * 18;
        scroll = (int) Math.round((my - (topPos + 17) - 6) / (bh - 12) * maxScroll());
        layout();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        double x = mx - leftPos, y = my - topPos;
        if (button == 0 && maxScroll() > 0 && x >= barX() && x < barX() + 12 && y >= 17 && y < 17 + menu.rows * 18) {
            dragging = true;
            drag(my);
            return true;
        }
        if (!search.isMouseOver(mx, my)) { search.setFocused(false); setFocused(null); }
        else if (button == 1) search.setValue("");
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) { drag(my); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    /** While typing, the inventory key and the number keys belong to the search box. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search.isFocused() && key != 256) {
            search.keyPressed(key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
