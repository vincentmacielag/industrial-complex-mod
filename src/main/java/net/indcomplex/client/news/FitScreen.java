/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * An app screen with a fixed-size panel: on a window too small for it the whole screen is drawn smaller, so nothing hangs off.
 * Subclasses call {@link #fit} first (in init, or in draw when they have no init), then lay out with width/height as usual,
 * and override draw/click/wheel/drag instead of render/mouseClicked/mouseScrolled/mouseDragged.
 */
public abstract class FitScreen extends Screen {
    public float sc = 1f;
    private int fw, fh;

    protected FitScreen(Component title) { super(title); }

    /**
     * w, h = the panel's size. Sets width/height to the size of the (possibly bigger) virtual screen, for laying out in init and draw.
     * After a frame they are the real ones again, so code outside this screen (the Guide's "?" button) lands where it should.
     */
    protected void fit(int w, int h) {
        fw = w; fh = h;
        var win = minecraft.getWindow();
        int rw = win.getGuiScaledWidth(), rh = win.getGuiScaledHeight();
        sc = Math.min(1f, Math.min((rw - 6f) / w, (rh - 6f) / h));
        width = (int) Math.ceil(rw / sc); height = (int) Math.ceil(rh / sc);
    }

    @Override public final void render(GuiGraphics g, int mx, int my, float pt) {
        if (fw > 0) fit(fw, fh);
        g.pose().pushPose(); g.pose().scale(sc, sc, 1f);
        draw(g, Math.round(mx / sc), Math.round(my / sc), pt);
        g.pose().popPose();
        width = minecraft.getWindow().getGuiScaledWidth(); height = minecraft.getWindow().getGuiScaledHeight();
    }
    /** Default: background and widgets. */
    protected void draw(GuiGraphics g, int mx, int my, float pt) { super.render(g, mx, my, pt); }
    /** enableScissor does not follow the pose: use this one. */
    protected void clip(GuiGraphics g, int x1, int y1, int x2, int y2) {
        g.enableScissor((int) (x1 * sc), (int) (y1 * sc), (int) Math.ceil(x2 * sc), (int) Math.ceil(y2 * sc));
    }

    protected boolean click(double mx, double my, int b) { return super.mouseClicked(mx, my, b); }
    protected boolean wheel(double mx, double my, double dx, double dy) { return super.mouseScrolled(mx, my, dx, dy); }
    protected boolean drag(double mx, double my, int b, double dx, double dy) { return super.mouseDragged(mx, my, b, dx, dy); }

    @Override public final boolean mouseClicked(double mx, double my, int b) { return click(mx / sc, my / sc, b); }
    @Override public boolean mouseReleased(double mx, double my, int b) { return super.mouseReleased(mx / sc, my / sc, b); }
    @Override public final boolean mouseScrolled(double mx, double my, double dx, double dy) { return wheel(mx / sc, my / sc, dx, dy); }
    @Override public final boolean mouseDragged(double mx, double my, int b, double dx, double dy) { return drag(mx / sc, my / sc, b, dx / sc, dy / sc); }
}
