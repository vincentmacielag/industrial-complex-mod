/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.indcomplex.milbase.Weapon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** "What shall be installed?" while a building is being ordered: its spots on the left, the weapons for the marked one on the right. */
public final class ArmsPick extends FitScreen {
    private static final int W = 340, H = 214;
    private final Screen parent;
    private final Arms arms;
    private final String building, title;
    private final List<Arms.Spot> spots;
    private int sel, px, py, ticks;

    public ArmsPick(Screen parent, Arms arms, String building, String title, List<Arms.Spot> spots) {
        super(Component.translatable("screen.indcomplex.base_arms"));
        this.parent = parent; this.arms = arms; this.building = building; this.title = title; this.spots = spots;
        if (!known()) BaseClient.prices();
    }
    private static boolean known() { return BaseClient.price(Weapon.MG50, false) >= 0; }
    private static String cost(long v) { return v < 0 ? "..." : Money.fmt(v); }

    @Override protected void init() {
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        for (int i = 0; i < spots.size() && i < 7; i++) {
            int k = i;
            Weapon w = arms.get(building, spots.get(i).id());
            button((i == sel ? "> " : "") + spots.get(i).label() + (w == Weapon.NONE ? "" : " *"), px + 8, py + 34 + i * 20, 130, () -> { sel = k; rebuildWidgets(); });
        }
        Arms.Spot at = spots.get(Math.min(sel, spots.size() - 1));
        int y = py + 34;
        for (Weapon w : Weapon.values()) {
            if (w != Weapon.NONE && w.spot != at.kind() || w == Weapon.SENTRY_5IN) continue;   // needs a standing roof or ground of its size
            boolean on = arms.get(building, at.id()) == w;
            button((on ? "[x] " : "[ ] ") + w.label + (w == Weapon.NONE ? "" : "  " + cost(BaseClient.price(w, false))), px + 144, y, W - 152, () -> { arms.set(building, at.id(), w); rebuildWidgets(); }).active = w == Weapon.NONE || known();
            y += 18;
        }
        button((arms.load ? "[x] " : "[ ] ") + "With first ammo load", px + 8, py + H - 40, 130, () -> { arms.load = !arms.load; rebuildWidgets(); });
        button("Done", px + W - 78, py + H - 22, 70, this::onClose);
    }
    private Button button(String label, int x, int y, int w, Runnable r) { return addRenderableWidget(Button.builder(Component.literal(label), b -> r.run()).bounds(x, y, w, 16).build()); }

    @Override public void tick() { if (++ticks % 10 == 0 && ticks < 200 && known()) { ticks = 200; rebuildWidgets(); } }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(px, py, px + W, py + H, 0xF0151A20); g.renderOutline(px, py, W, H, 0xFF3A4652);
        g.fill(px, py, px + W, py + 18, 0xFF0E1216);
        g.drawString(font, font.plainSubstrByWidth("Install with it: " + title, W - 14), px + 7, py + 5, 0xFFE8A428, false);
        g.drawString(font, "Pick a spot, then what stands there.", px + 8, py + 22, 0xFFB8C4D0, false);
        Weapon w = arms.get(building, spots.get(Math.min(sel, spots.size() - 1)).id());
        long load = w == Weapon.NONE ? 0 : BaseClient.price(w, true) - BaseClient.price(w, false);
        String ammo = w == Weapon.NONE || !known() ? "" : "First load " + Money.fmt(load) + ": " + w.load + " x " + Component.translatable("item.indcomplex." + w.ammo).getString();
        g.drawString(font, font.plainSubstrByWidth(ammo, W - 152), px + 144, py + H - 36, 0xFFB8C4D0, false);
        long all = arms.total();
        g.drawString(font, !known() ? ticks < 200 ? "Asking for today's prices..." : "No prices came. Close this and open it again." : "Weapons in all: " + Money.fmt(all) + ", installed", px + 8, py + H - 18, 0xFFF2F6FA, false);
        for (var wd : renderables) wd.render(g, mx, my, pt);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
