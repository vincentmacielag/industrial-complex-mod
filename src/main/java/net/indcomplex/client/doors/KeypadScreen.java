/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.doors;

import net.indcomplex.doors.DoorNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Twelve keys and a display; the keyboard works too. */
final class KeypadScreen extends Screen {
    private final DoorNet.Keypad k;
    private EditBox box;

    KeypadScreen(DoorNet.Keypad k) {
        super(Component.literal(k.set() ? "Set the door code" : "Enter the door code"));
        this.k = k;
    }

    @Override protected void init() {
        int cx = width / 2, top = height / 2 - 70;
        box = new EditBox(font, cx - 49, top, 98, 18, title);
        box.setMaxLength(8);
        box.setFilter(s -> s.matches("[0-9]*"));
        addRenderableWidget(box);
        setInitialFocus(box);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "OK"};
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            addRenderableWidget(Button.builder(Component.literal(key), b -> {
                if (key.equals("C")) box.setValue("");
                else if (key.equals("OK")) ok();
                else box.insertText(key);
            }).bounds(cx - 49 + (i % 3) * 34, top + 26 + (i / 3) * 24, 30, 20).build());
        }
    }

    private void ok() {
        if (box.getValue().length() < 3) return;
        PacketDistributor.sendToServer(new DoorNet.Code(k.pos(), k.set(), box.getValue()));
        onClose();
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 || key == 335) { ok(); return true; }   // enter
        return super.keyPressed(key, scan, mods);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int cx = width / 2, top = height / 2 - 70;
        g.drawCenteredString(font, title, cx, top - 24, 0xFFFFFF);
        g.drawCenteredString(font, k.set() && !k.code().isEmpty() ? "Now: " + k.code() : "3 to 8 digits", cx, top - 12, 0xA0A0A0);
    }

    @Override public boolean isPauseScreen() { return false; }
}
