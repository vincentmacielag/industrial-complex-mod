/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.law;

import net.indcomplex.law.LawNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Simple button menu used by the front desk officer and the cell intercom. */
public class LawScreen extends Screen {
    private final LawNet.OpenMenu m;
    public LawScreen(LawNet.OpenMenu m) { super(Component.literal(m.title())); this.m = m; }
    @Override protected void init() {
        int w = 220, y = height / 2 - (m.entries().size() * 24) / 2 + 10;
        for (LawNet.Entry e : m.entries()) {
            Button b = Button.builder(Component.literal(e.label()), bt -> { PacketDistributor.sendToServer(new LawNet.MenuAct(e.id(), m.ctx())); onClose(); })
                    .bounds(width / 2 - w / 2, y, w, 20).build();
            b.active = e.enabled();
            addRenderableWidget(b);
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), bt -> onClose()).bounds(width / 2 - 40, y + 6, 80, 20).build());
    }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int h = m.entries().size() * 24 + 80, top = height / 2 - h / 2 - 6;
        g.fill(width / 2 - 130, top, width / 2 + 130, top + h + 36, 0xD0101828);
        g.fill(width / 2 - 130, top, width / 2 + 130, top + 2, 0xFF3060E0);
        g.drawCenteredString(font, title, width / 2, top + 8, 0xFFFFFF);
        g.drawCenteredString(font, m.subtitle(), width / 2, top + 20, 0xC0C8D8);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
    @Override public boolean isPauseScreen() { return false; }
}
