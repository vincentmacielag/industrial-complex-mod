/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.moonbase;

import net.indcomplex.moonbase.BaseNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The base console: lines from the server, each with its buttons; the mouse wheel scrolls. */
final class MoonScreen extends Screen {
    private BlockPos pos;
    private CompoundTag data;
    private int scroll;
    private boolean more;
    private record Text(FormattedCharSequence s, int x, int y) {}
    private final List<Text> texts = new ArrayList<>();

    MoonScreen(BlockPos pos, CompoundTag data) {
        super(Component.literal(data.getString("title")));
        this.pos = pos;
        this.data = data;
    }
    void apply(BlockPos p, CompoundTag d) {
        pos = p;
        data = d;
        rebuildWidgets();
    }
    private int panel() { return Math.min(380, width - 16); }
    @Override protected void init() {
        texts.clear();
        more = false;
        int w = panel(), x = (width - w) / 2, y = 34, bottom = height - 30;
        ListTag lines = data.getList("lines", 10);
        scroll = Math.max(0, Math.min(scroll, lines.size() - 1));
        for (int i = scroll; i < lines.size(); i++) {
            CompoundTag l = lines.getCompound(i);
            ListTag bs = l.getList("b", 10);
            int bw = 0;
            for (int k = 0; k < bs.size(); k++) bw += font.width(bs.getCompound(k).getString("l")) + 12;
            List<FormattedCharSequence> wrapped = font.split(Component.literal(l.getString("t")), Math.max(80, w - bw - 6));
            int h = Math.max(wrapped.size() * 10, bs.isEmpty() ? 10 : 16) + 3;
            if (y + h > bottom) { more = true; break; }
            for (int k = 0; k < wrapped.size(); k++) texts.add(new Text(wrapped.get(k), x, y + 3 + k * 10));
            int bx = x + w - bw;
            for (int k = 0; k < bs.size(); k++) {
                CompoundTag b = bs.getCompound(k);
                int one = font.width(b.getString("l")) + 10;
                addRenderableWidget(Button.builder(Component.literal(b.getString("l")),
                                q -> PacketDistributor.sendToServer(new BaseNet.Act(pos, b.getString("a"), b.getString("g"))))
                        .bounds(bx, y, one, 15).build());
                bx += one + 2;
            }
            y += h;
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), q -> onClose()).bounds(width / 2 - 40, height - 24, 80, 18).build());
    }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy < 0 && more) scroll += 2;
        else if (dy > 0) scroll = Math.max(0, scroll - 2);
        else return true;
        rebuildWidgets();
        return true;
    }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, data.getString("title"), width / 2, 8, 0xFFFFFFFF);
        g.drawCenteredString(font, data.getString("said"), width / 2, 20, 0xFFFFD166);
        for (Text t : texts) g.drawString(font, t.s, t.x, t.y, 0xFFE4E8EC);
        if (more || scroll > 0) g.drawString(font, "Scroll for more", 6, height - 18, 0xFF8A949E);
    }
    @Override public boolean isPauseScreen() { return false; }
}
