/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.sentry;

import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryMenu;
import net.indcomplex.sentry.SentryNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Sentry control panel: ammo slots, four mode buttons, police toggle, range, friends. */
public class SentryScreen extends AbstractContainerScreen<SentryMenu> {
    private List<String> friends = new ArrayList<>();
    /** left edge and width of the four mode buttons: the long names need more room */
    private static final int[] MODE_X = {10, 42, 94, 155}, MODE_W = {30, 50, 59, 58};
    private EditBox nameBox;
    private final Button[] modeBtns = new Button[4];
    private int lastPolice;

    public SentryScreen(SentryMenu m, Inventory inv, Component title) {
        super(m, inv, title);
        imageWidth = SentryMenu.W; imageHeight = SentryMenu.H;
        inventoryLabelX = 29; inventoryLabelY = 140; titleLabelX = 900; titleLabelY = 900;
        List<String> f = SentryClient.FRIENDS.get(m.pos);
        if (f != null) friends = new ArrayList<>(f);
    }
    public void setFriends(List<String> f) { friends = new ArrayList<>(f); rebuildWidgets(); }

    private void cmd(int action, int arg, String text) { PacketDistributor.sendToServer(new SentryNet.Cmd(menu.pos, action, arg, text)); }

    @Override protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        String[] names = {"Off", "Hostile", "Trespass", "Everyone"};
        for (int i = 0; i < 4; i++) {
            final int m = i;
            modeBtns[i] = addRenderableWidget(Button.builder(Component.literal(names[i]), b -> cmd(0, m, "")).bounds(x + MODE_X[i], y + 62, MODE_W[i], 16).build());
            modeBtns[i].active = menu.owner;
        }
        Button pol = menu.kind.isCram()
                ? addRenderableWidget(Button.builder(Component.literal(menu.ground() ? "Ground too: ON" : "Ground too: OFF"), b -> cmd(5, 0, "")).bounds(x + 10, y + 82, 96, 16).build())
                : addRenderableWidget(Button.builder(Component.literal(menu.police() ? "Police too: ON" : "Police too: OFF"), b -> cmd(1, 0, "")).bounds(x + 10, y + 82, 96, 16).build());
        pol.active = menu.owner;
        Button minus = addRenderableWidget(Button.builder(Component.literal("-"), b -> cmd(2, -4, "")).bounds(x + 172, y + 82, 18, 16).build());
        Button plus = addRenderableWidget(Button.builder(Component.literal("+"), b -> cmd(2, 4, "")).bounds(x + 192, y + 82, 18, 16).build());
        minus.active = plus.active = menu.owner;
        nameBox = addRenderableWidget(new EditBox(font, x + 10, y + 124, 70, 14, Component.literal("name")));
        nameBox.setMaxLength(16); nameBox.setHint(Component.literal("player name"));
        Button add = addRenderableWidget(Button.builder(Component.literal("Add"), b -> { if (!nameBox.getValue().isBlank()) { cmd(3, 0, nameBox.getValue()); nameBox.setValue(""); } }).bounds(x + 82, y + 124, 34, 14).build());
        nameBox.visible = add.visible = nameBox.active = add.active = menu.owner;
        for (int i = 0; i < Math.min(6, friends.size()); i++) {
            final int idx = i;
            String n = friends.get(i); if (n.length() > 8) n = n.substring(0, 8);
            Button fb = addRenderableWidget(Button.builder(Component.literal(n + " x"), b -> cmd(4, idx, "")).bounds(x + 122 + (i % 2) * 48, y + 110 + (i / 2) * 13, 47, 12).build());
            fb.active = menu.owner;
        }
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (((menu.police() ? 1 : 0) | (menu.ground() ? 2 : 0)) != lastPolice) { lastPolice = (menu.police() ? 1 : 0) | (menu.ground() ? 2 : 0); rebuildWidgets(); }
    }

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, 0xFF0E1410);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2D3A2F);
        g.fill(x + 4, y + 4, x + imageWidth - 4, y + 5, 0xFFB8A030);
        for (Slot s : menu.slots) g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF111611);
        g.drawString(font, menu.kind.title, x + 10, y + 7, 0xFFFFD060, false);
        g.drawString(font, menu.kind.range + " m  |  " + menu.kind.ammoShort(), x + 10, y + 18, 0xFF8FA090, false);
        g.drawString(font, menu.kind.stores() ? "1 = " + menu.kind.per + " rounds" : "1 item = 1 shot", x + 12, y + 50, 0xFFB0B8B0, false);
        int st = menu.state();
        String t = switch (st) { case 0 -> "OFF"; case 1 -> "NO AMMO"; case 3 -> "ENGAGING"; default -> "READY"; };
        int col = switch (st) { case 0 -> 0xFF909090; case 1 -> 0xFFFF5050; case 3 -> 0xFFFFB040; default -> 0xFF60E080; };
        g.drawString(font, t, x + 98, y + 32, col, false);
        g.drawString(font, "Rounds: " + menu.rounds(), x + 98, y + 44, 0xFFE0E0E0, false);
        g.drawString(font, "Range " + menu.range() + " m", x + 112, y + 86, 0xFFE0E0E0, false);
        int mode = menu.mode();
        if (modeBtns[0] != null) g.renderOutline(x + MODE_X[mode] - 1, y + 61, MODE_W[mode] + 2, 18, 0xFFFFD060);
        boolean prop = menu.onProperty();
        g.drawString(font, prop ? "On your property: all modes work." : "Not on your property: Hostile mobs only.", x + 10, y + 101, prop ? 0xFF60E080 : 0xFFFFB040, false);
        g.drawString(font, "Friends (never shot)", x + 10, y + 111, 0xFFB0B8B0, false);
        if (!menu.owner) { g.drawString(font, "Only the owner can", x + 10, y + 121, 0xFFFF8080, false); g.drawString(font, "change settings.", x + 10, y + 130, 0xFFFF8080, false); }
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) { g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFB0B8B0, false); }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
    }
}
