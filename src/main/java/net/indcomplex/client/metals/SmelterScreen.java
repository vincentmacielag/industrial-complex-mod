/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.metals;

import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.metals.SmelterMenu;
import net.indcomplex.metals.Smelters;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static net.indcomplex.metals.SmelterMenu.*;

/** Smelter GUI: ingredients, fuel, output, a progress arrow, a heat bar and the list of everything this furnace can make. */
public class SmelterScreen extends AbstractContainerScreen<SmelterMenu> {
    private static final int LIST_X = 178, LIST_Y = 22, ROW_H = 19;
    private long tick;
    private boolean showAll;
    private net.minecraft.client.gui.components.Button allBtn;

    public final net.indcomplex.client.machine.ContractsPanel contracts;

    public SmelterScreen(SmelterMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        contracts = new net.indcomplex.client.machine.ContractsPanel(menu.pos, null);
        imageWidth = GUI_W; imageHeight = GUI_H;
        inventoryLabelX = INV_X; inventoryLabelY = INV_Y - 11;
        titleLabelX = 8; titleLabelY = 6;
    }

    @Override protected void init() {
        super.init();
        allBtn = net.minecraft.client.gui.components.Button.builder(Component.literal("All metals"), b -> { showAll = !showAll; menu.guide = showAll; b.setMessage(Component.literal(showAll ? "Back" : "All metals")); })
                .bounds(leftPos + GUI_W - 70, topPos + 3, 62, 13).build();
        addRenderableWidget(allBtn);
        contracts.place(leftPos + GUI_W - 4, topPos + 124, 13, leftPos + 4, topPos + 18, GUI_W - 8, GUI_H - 22);
    }

    @Override protected void containerTick() { super.containerTick(); contracts.tick(); }
    @Override public boolean mouseClicked(double mx, double my, int button) { return contracts.click(font, mx, my) || super.mouseClicked(mx, my, button); }
    @Override public boolean mouseReleased(double mx, double my, int button) { return contracts.release() || super.mouseReleased(mx, my, button); }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (contracts.open()) { contracts.wheel(sy); return true; }
        if (!showAll && recipes().size() > ROWS) { first = Math.max(0, Math.min(recipes().size() - ROWS, first - (int) Math.signum(sy))); return true; }
        return super.mouseScrolled(mx, my, sx, sy);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (contracts.open()) { if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) contracts.close(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    private static final String[][] GUIDE = {
        {"Steel", "Iron ore -64..72, any biome", "Crucible or Arc. Tools, plates"},
        {"Aluminum", "Bauxite -16..112, red: hot top", "Crucible or Arc. Frames, parts"},
        {"Nickel", "Nickel ore -56..56 (iron pick)", "Crucible or Arc. For Inconel"},
        {"Chromium", "Chromite -64..8, rare (iron pick)", "Arc only. Needed for Inconel"},
        {"Titanium", "Ore -64..16 rare; peaks y 40+", "Vacuum only. Aircraft, armor"},
        {"Inconel", "Made: 2 nickel+1 chrome+1 iron", "Vacuum only. Engines, top gear"},
    };

    private List<SmeltRecipe> recipes() { return Smelters.forKind(menu.kind); }
    private static final int ROWS = 5;
    private int first;
    private List<SmeltRecipe> page() { List<SmeltRecipe> all = recipes(); return all.subList(Math.min(first, Math.max(0, all.size() - ROWS)), Math.min(all.size(), Math.min(first, Math.max(0, all.size() - ROWS)) + ROWS)); }


    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        tick++;
        super.render(g, mx, my, pt);
        contracts.render(g, font, mx, my);
        if (contracts.open()) return;
        renderTooltip(g, mx, my);
        // recipe row tooltips
        List<SmeltRecipe> rs = page();
        for (int i = 0; i < rs.size() && !showAll; i++) {
            int x = leftPos + LIST_X, y = topPos + LIST_Y + i * ROW_H;
            if (mx >= x && mx < x + 112 && my >= y && my < y + ROW_H - 1) {
                SmeltRecipe r = rs.get(i);
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal("Makes " + r.outCount() + "x " + r.icon().getHoverName().getString()).withStyle(ChatFormatting.WHITE));
                for (SmeltRecipe.In in : r.inputs()) {
                    List<String> names = new ArrayList<>();
                    for (var it : in.items()) names.add(new ItemStack(it).getHoverName().getString());
                    tip.add(Component.literal("Needs " + in.count + "x " + String.join(" / ", names)).withStyle(ChatFormatting.GRAY));
                }
                tip.add(Component.literal("Up to " + menu.kind.batch + " at a time, about " + (r.ticks() / 20) + " s for a full batch").withStyle(ChatFormatting.DARK_GRAY));
                g.renderTooltip(font, tip, java.util.Optional.empty(), mx, my);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, 0xFF101216);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2F36);
        g.fill(x + 4, y + 18, x + 168, y + 122, 0xFF1D2025);
        if (!showAll) g.fill(x + LIST_X - 3, y + 18, x + imageWidth - 4, y + 122, 0xFF1D2025);
        // slots
        for (var s : menu.slots) if (s.isActive()) g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF0B0D10);
        for (var s : menu.slots) if (s.isActive()) g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, 0xFF3A3F48);
        int outX = x + OUT_X, outY = y + OUT_Y;
        if (!showAll) {
            g.fill(outX - 3, outY - 3, outX + 19, outY + 19, 0xFF6A5A22);
            g.fill(outX - 2, outY - 2, outX + 18, outY + 18, 0xFF0B0D10);
            g.fill(outX, outY, outX + 16, outY + 16, 0xFF3A3F48);
        }
        // labels
        g.drawString(font, "Put in", x + 14, y + 24, 0xFFB8C0CC, false);
        g.drawString(font, "Fuel (coal)", x + 34, y + 82, 0xFFB8C0CC, false);
        g.drawString(font, "Comes out", x + OUT_X - 14, y + 44, 0xFFB8C0CC, false);
        // arrow + progress
        int cycle = menu.data.get(3), prog = menu.data.get(2);
        int ax = x + 84, ay = y + 60;
        g.fill(ax, ay + 2, ax + 24, ay + 6, 0xFF0B0D10);
        if (cycle > 0) g.fill(ax, ay + 2, ax + 24 * Math.min(prog, cycle) / cycle, ay + 6, 0xFFFF9A30);
        g.fill(ax + 24, ay - 1, ax + 27, ay + 9, 0xFF0B0D10);
        // heat bar
        int heat = menu.data.get(0), max = Math.max(1, menu.data.get(1));
        int hx = x + 36, hy = y + 97, hw = 128;
        g.fill(hx - 1, hy - 1, hx + hw + 1, hy + 7, 0xFF0B0D10);
        int fw = hw * Math.min(heat, max) / max;
        g.fill(hx, hy, hx + fw, hy + 6, heat > 0 ? 0xFFE8661C : 0xFF3A3F48);
        g.drawString(font, "Heat", x + 10, hy - 1, 0xFFB8C0CC, false);
        // status
        String stext = status();
        int sw = font.width(stext);
        if (sw > 158) { float sc = Math.max(0.7f, 158f / sw); g.pose().pushPose(); g.pose().translate(x + 8, y + 105 + (1 - sc) * 4, 0); g.pose().scale(sc, sc, 1); g.drawString(font, font.plainSubstrByWidth(stext, (int) (158 / sc)), 0, 0, 0xFFFFD27A, false); g.pose().popPose(); }
        else g.drawString(font, stext, x + 8, y + 105, 0xFFFFD27A, false);
        if (menu.kind != Smelters.Kind.CRUCIBLE) {
            boolean grid = menu.data.get(6) > 0;
            g.drawString(font, grid ? "Power: grid connected" : "Power: none (using fuel)", x + 8, y + 114, grid ? 0xFF7CFF8A : 0xFF8FA0B4, false);
        }
        g.drawString(font, menu.kind == Smelters.Kind.CRUCIBLE ? "Runs on fuel" : "Runs on fuel or electricity", x + 8, y + 125, 0xFF7FD0FF, false);
        // recipe rows
        List<SmeltRecipe> rs = page();
        int active = menu.data.get(4) - recipes().indexOf(rs.isEmpty() ? null : rs.get(0));
        if (recipes().size() > ROWS && !showAll) g.drawString(font, "scroll", net.indcomplex.core.Lanes.on("menus") ? x + imageWidth - 74 - font.width("scroll") : x + imageWidth - 36, net.indcomplex.core.Lanes.on("menus") ? y + 6 : y + 125, 0xFF8FA0B4, false);
        if (showAll) {
            g.fill(x + 4, y + 18, x + imageWidth - 4, y + 133, 0xFF1D2025);
            int ty = y + 22;
            for (String[] row : GUIDE) {
                g.drawString(font, row[0], x + 8, ty + 4, 0xFFFFD27A, false);
                g.drawString(font, font.plainSubstrByWidth(row[1], 186), x + 62, ty, 0xFFE8EAEE, false);
                g.drawString(font, font.plainSubstrByWidth(row[2], 186), x + 62, ty + 8, 0xFFAEBED2, false);
                ty += 18;
            }
            return;
        }
        for (int i = 0; i < rs.size(); i++) {
            SmeltRecipe r = rs.get(i);
            int rx = x + LIST_X, ry = y + LIST_Y + i * ROW_H;
            g.fill(rx - 1, ry - 1, rx + 112, ry + ROW_H - 2, i == active ? 0xFF3FA34A : 0xFF14161A);
            g.fill(rx, ry, rx + 111, ry + ROW_H - 3, 0xFF2A2E35);
            int ix = rx + 2;
            for (SmeltRecipe.In in : r.inputs()) {
                ItemStack st = in.icon(tick);
                g.renderItem(st, ix, ry + 1);
                if (in.count > 1) g.drawString(font, "" + in.count, ix + 11, ry + 10, 0xFFFFFFFF, true);
                ix += 17;
            }
            g.drawString(font, "=>", 6 + rx + 55 - 6 + 0, ry + 6, 0xFFB8C0CC, false);
            ItemStack out = r.icon();
            g.renderItem(out, rx + 80, ry + 1);
            if (out.getCount() > 1) g.drawString(font, "" + out.getCount(), rx + 91, ry + 10, 0xFFFFFFFF, true);
        }
    }

    private String status() {
        if (menu.data.get(5) > 0) return "Smelting " + menu.data.get(5) + " at once... " + (menu.data.get(3) > 0 ? menu.data.get(2) * 100 / menu.data.get(3) : 0) + "%";
        boolean grid = menu.data.get(6) > 0;
        List<SmeltRecipe> rs = recipes();
        // recipe the player seems to be filling: the one with most inputs present
        SmeltRecipe best = null; int bestHave = 0;
        for (SmeltRecipe r : rs) {
            int have = 0;
            for (SmeltRecipe.In in : r.inputs()) if (sum(in) > 0) have++;
            if (have > bestHave) { bestHave = have; best = r; }
        }
        if (best == null) return "Put ore or metal in the left slots.";
        for (SmeltRecipe.In in : best.inputs()) {
            int s = sum(in);
            if (s < in.count) {
                String nm = new ItemStack(in.items().get(0)).getHoverName().getString().toLowerCase();
                return "Needs " + (in.count - s) + " more " + nm.replaceAll("\\s*\\(.*\\)", "").replace("raw ", "").replace(" ingot", "");
            }
        }
        if (!grid && menu.data.get(0) < menu.kind.heatPerUnit && SmelterBlockEntity.burnTime(menu.getSlot(3).getItem()) <= 0) return "Needs fuel (coal) in the fuel slot";
        ItemStack out = menu.getSlot(4).getItem();
        if (!out.isEmpty() && out.getCount() >= out.getMaxStackSize()) return "Output is full. Take the metal out.";
        return "Ready.";
    }

    private int sum(SmeltRecipe.In in) {
        int s = 0;
        for (int i = 0; i < 3; i++) { ItemStack st = menu.getSlot(i).getItem(); if (in.matches(st)) s += st.getCount(); }
        return s;
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, titleLabelX, titleLabelY, 0xFFFFFFFF, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFB8C0CC, false);
    }
}
