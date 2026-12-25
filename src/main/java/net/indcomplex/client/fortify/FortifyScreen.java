/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.fortify;

import net.indcomplex.fortify.Emplaced;
import net.indcomplex.fortify.FortifyNet;
import net.indcomplex.fortify.Gun;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

/** Ammo screen of a mounted weapon. */
public class FortifyScreen extends Screen {
    private final Emplaced gun;
    private Button auto;

    public FortifyScreen(Emplaced gun) { super(Component.literal(gun.gun().title)); this.gun = gun; }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        int x = width / 2 - 75, y = height / 2 - 8;
        add("Load from inventory", x, y, FortifyNet.LOAD, false);
        add("Man the gun", x, y + 24, FortifyNet.MAN, true);
        add("Pack up", x, y + 48, FortifyNet.PICK_UP, true);
        if (gun.gun() == Gun.SPIKE) auto = add("Auto: on", x, y + 72, FortifyNet.AUTO, false);
    }

    private Button add(String label, int x, int y, int action, boolean close) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> {
            PacketDistributor.sendToServer(new FortifyNet.Action(gun.getId(), action));
            if (close) onClose();
        }).bounds(x, y, 150, 20).build());
    }

    @Override public void tick() {
        if (gun.isRemoved() || minecraft.player == null || minecraft.player.distanceToSqr(gun) > 64) { onClose(); return; }
        if (auto != null) auto.setMessage(Component.literal(gun.auto() ? "Auto: on" : "Auto: off (manual)"));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int y = height / 2 - 62;
        g.drawCenteredString(font, title, width / 2, y, 0xFFFFFF);
        g.drawCenteredString(font, "Loaded: " + gun.ammo() + " / " + gun.gun().max, width / 2, y + 14, 0xE8D080);
        g.drawCenteredString(font, "Takes:", width / 2, y + 28, 0xA0A0A0);
        StringBuilder takes = new StringBuilder();
        for (Item it : gun.ammoTypes()) takes.append(takes.length() == 0 ? "" : ", ").append(it.getDescription().getString());
        int line = y + 40;
        for (var row : font.split(Component.literal(takes.toString()), Math.min(width - 20, 260))) {
            if (line > height / 2 - 16) break;
            g.drawCenteredString(font, row, width / 2, line, 0xD0D0D0); line += 9;
        }
    }
}
