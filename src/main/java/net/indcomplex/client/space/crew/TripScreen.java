/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.crew;

import net.indcomplex.space.crew.TripNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The crew gantry, cabin panel and lander: a few lines and a column of buttons. */
public final class TripScreen extends Screen {
    private static final int W = 300;
    private final BlockPos pos;
    private final CompoundTag data;
    private final List<FormattedCharSequence> text = new ArrayList<>();

    TripScreen(BlockPos pos, CompoundTag data) {
        super(Component.literal(data.getString("title")));
        this.pos = pos;
        this.data = data;
    }

    /** One column of buttons, or two when one would run off the screen. */
    private int cols() {
        return text.size() * 10 + data.getList("acts", Tag.TAG_STRING).size() * 21 + 38 > height ? 2 : 1;
    }

    private int rows() { return (data.getList("acts", Tag.TAG_STRING).size() + cols() - 1) / cols(); }

    /** Lines of text that leave room for every button. */
    private int shown() { return Math.max(0, Math.min(text.size(), (height - 12 - 26 - rows() * 21) / 10)); }

    private int top() {
        return Math.max(6, (height - (20 + shown() * 10 + 6 + rows() * 21)) / 2);
    }

    @Override protected void init() {
        text.clear();
        ListTag lines = data.getList("lines", Tag.TAG_STRING);
        for (int i = 0; i < lines.size(); i++) text.addAll(font.split(Component.literal(lines.getString(i)), Math.min(W, width - 20)));
        ListTag acts = data.getList("acts", Tag.TAG_STRING), labels = data.getList("labels", Tag.TAG_STRING);
        int y = top() + 20 + shown() * 10 + 6, cols = cols();
        for (int i = 0; i < acts.size(); i++) {
            String act = acts.getString(i);
            addRenderableWidget(Button.builder(Component.literal(labels.getString(i)), b -> {
                PacketDistributor.sendToServer(new TripNet.Act(pos, act));
                if (act.equals("home") || act.equals("moon")) onClose();
            }).bounds(cols == 1 ? width / 2 - 80 : width / 2 - 162 + (i % 2) * 164, y + i / cols * 21, 160, 20).build());
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int y = top();
        g.drawCenteredString(font, title, width / 2, y, 0xFFFFD24A);
        y += 20;
        for (FormattedCharSequence line : text.subList(0, shown())) {
            g.drawString(font, line, width / 2 - Math.min(W, width - 20) / 2, y, 0xFFE8EEF4);
            y += 10;
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
