/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** The "Graphics" page: is the shader loader there, which pack runs, and three recommended packs to switch between. Never downloads anything. */
final class GraphicsScreen extends FitScreen {
    private static final int W = 400, H = 244, CARD = 126;
    private static final String[] LOOK = {
            "The most real light, shadows and water.",
            "Clear and bright, a good middle way.",
            "Soft light and shadows, easy on the PC."};
    private static final String[] NEEDS = {
            "Needs a strong gaming PC: like an RTX 3070 or RX 6800, or newer.",
            "For most gaming PCs: like an RTX 2060 or RX 6600, or newer.",
            "For weaker PCs and laptops: like a GTX 1060 or RX 580."};

    private record Button(int x, int y, int w, String label, boolean on, Runnable run) {}
    private final List<Button> buttons = new ArrayList<>();
    private final String[] files = new String[3];
    private String running = "", say = "";
    private Packs.Pack switching;
    private int look;

    GraphicsScreen() { super(Component.literal("Graphics")); }

    @Override protected void init() { fit(W, H); check(); }
    @Override public boolean isPauseScreen() { return false; }
    /** A pack put into the folder while the page is open shows up by itself. */
    @Override public void tick() { if (++look % 20 == 0) check(); }

    private void check() {
        running = Packs.running();
        for (Packs.Pack k : Packs.Pack.values()) files[k.ordinal()] = Packs.installed(k);
        if (switching != null && !running.isEmpty() && switching.is(running)) {
            say = "Now running " + switching.title + ".";
            switching = null;
        }
    }

    private void link(String url) { ConfirmLinkScreen.confirmLinkNow(this, url, false); }
    private void use(Packs.Pack k) {
        say = Packs.use(k);
        if (say.isEmpty()) { switching = k; say = "Switching to " + k.title + ". The picture stands still for a few seconds."; }
        else switching = null;
    }

    static void button(GuiGraphics g, Font font, int x, int y, int w, String label, boolean on, boolean lit, int mx, int my) {
        boolean over = on && mx >= x && mx < x + w && my >= y && my < y + 13;
        g.fill(x, y, x + w, y + 13, lit ? 0xFF2E7D4F : !on ? 0xFF2A2F36 : over ? 0xFF4C6E94 : 0xFF33475E);
        g.drawCenteredString(font, label, x + w / 2, y + 3, on || lit ? 0xFFFFFF : 0x8A949E);
    }
    private int text(GuiGraphics g, String s, int x, int y, int w, int color) {
        for (var l : font.split(Component.literal(s), w)) { g.drawString(font, l, x, y, color, false); y += 9; }
        return y;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0161B22);
        g.fill(x, y, x + W, y + 16, 0xFF26313F);
        g.drawString(font, "Graphics", x + 6, y + 4, 0xFFFFFF, false);
        buttons.clear();
        buttons.add(minecraft.level != null ? new Button(x + W - 46, y + 2, 42, "Home", true, TabletApps::home) : new Button(x + W - 46, y + 2, 42, "Close", true, this::onClose));
        boolean loader = Packs.loader();
        String state = !loader ? "Shader loader: not installed. Shader packs need the two free mods Iris and Sodium."
                : running.isEmpty() ? "Shader loader: installed. No shader pack is running." : "Shader loader: installed. Running: " + running.replaceAll("(?i)\\.zip$", "");
        g.drawString(font, font.plainSubstrByWidth(state, W - 14), x + 7, y + 21, loader ? 0xA8E6B8 : 0xFFD27F, false);
        for (Packs.Pack k : Packs.Pack.values()) card(g, k, x + 6 + k.ordinal() * (CARD + 5), y + 33, loader);
        int by = y + H - 38;
        if (!loader) {
            buttons.add(new Button(x + 6, by, 88, "Get Iris", true, () -> link(Packs.LOADER_PAGE)));
            buttons.add(new Button(x + 98, by, 88, "Get Sodium", true, () -> link(Packs.ENGINE_PAGE)));
        } else buttons.add(new Button(x + 6, by, 126, "Play without shaders", !running.isEmpty(), () -> { switching = null; String r = Packs.off(); say = r.isEmpty() ? "Shaders turned off." : r; check(); }));
        text(g, !say.isEmpty() ? say : loader ? "A downloaded pack goes into the folder \"shaderpacks\" as it is, without unpacking it."
                        : "Put both files into the \"mods\" folder and start the game again. The mod works without them too.",
                x + (loader ? 138 : 192), by - 2, W - (loader ? 144 : 198), !say.isEmpty() ? 0xFFD27F : 0x9FB3C8);
        for (Button b : buttons) button(g, font, b.x, b.y, b.w, b.label, b.on, b.label.equals("Running"), mx, my);
    }

    private void card(GuiGraphics g, Packs.Pack k, int x, int y, boolean loader) {
        int i = k.ordinal();
        boolean here = files[i] != null, runs = !running.isEmpty() && k.is(running);
        g.fill(x, y, x + CARD, y + 168, runs ? 0xFF24412F : 0xFF1F2732);
        g.blit(ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/graphics/" + k.file + ".png"), x + 3, y + 3, 120, 60, 0, 0, 480, 240, 480, 240);
        g.drawString(font, k.card, x + 4, y + 66, 0xFFFFFF, false);
        g.drawString(font, k.title, x + 4, y + 76, 0x7FC4FF, false);
        int ty = text(g, LOOK[i], x + 4, y + 88, CARD - 8, 0xC0C8D0);
        text(g, NEEDS[i], x + 4, ty + 2, CARD - 8, 0x9FB3C8);
        if (!here) buttons.add(new Button(x + 4, y + 151, CARD - 8, "Open its page", true, () -> link(k.page)));
        else if (runs) buttons.add(new Button(x + 4, y + 151, CARD - 8, "Running", false, () -> {}));
        else buttons.add(new Button(x + 4, y + 151, CARD - 8, loader ? "Use this" : "Installed, needs Iris", loader, () -> use(k)));
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b != 0) return false;
        for (Button t : List.copyOf(buttons)) if (t.on && mx >= t.x && mx < t.x + t.w && my >= t.y && my < t.y + 13) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
            t.run.run();
            return true;
        }
        return false;
    }
}
