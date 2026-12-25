/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client;

import net.indcomplex.core.Lanes;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

public final class MenuUi {
    private MenuUi() {}
    private static final long ASK_MS = 400;

    /** Sets the button grey or not; grey shows the reason when the mouse is on it. */
    public static <B extends Button> B why(B b, boolean on, String reason) {
        b.active = on;
        if (!on && reason != null && !reason.isEmpty() && Lanes.on("menus")) b.setTooltip(Tooltip.create(Component.literal(reason)));
        return b;
    }

    /** The first press turns the label into the question, a second press (not a double click) runs it. Moving away is not needed to cancel: a rebuild forgets. */
    public static Button sure(String label, String ask, int x, int y, int w, int h, Runnable run) {
        long[] asked = {0};
        return Button.builder(Component.literal(label), b -> {
            long now = System.currentTimeMillis();
            if (!Lanes.on("menus")) { run.run(); return; }
            if (asked[0] == 0) { asked[0] = now; b.setMessage(Component.literal(ask)); }
            else if (now - asked[0] >= ASK_MS) { asked[0] = 0; b.setMessage(Component.literal(label)); run.run(); }
        }).bounds(x, y, w, h).build();
    }
}
