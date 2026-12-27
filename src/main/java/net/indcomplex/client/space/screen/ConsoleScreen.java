/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.screen;

import net.indcomplex.client.space.ConsoleViews;
import net.indcomplex.space.SpaceNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class ConsoleScreen extends Screen {
    final BlockPos pos;
    private String tab = "fleet", owner = "", note = "";
    private CompoundTag state = new CompoundTag();
    private boolean loaded;
    private int age;

    ConsoleScreen(BlockPos pos) {
        super(Component.literal("Flight Console"));
        this.pos = pos;
        ConsoleViews.all().values().forEach(ConsoleViews.View::opened);
    }

    void apply(CompoundTag t) {
        owner = t.getString("owner");
        if (!t.getString("tab").equals(tab)) return;                  // an answer for a tab already left
        state = t.getCompound("state");
        loaded = true;
        if (!t.getString("note").isEmpty()) note = t.getString("note");
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x90000000); }

    private void ask() { PacketDistributor.sendToServer(new SpaceNet.ConsoleReq(pos, tab)); }
    @Override public void tick() {
        if (++age % 20 == 0) ask();
        if (minecraft.player != null && minecraft.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 81) onClose();
    }

    private int pw() { return Math.min(390, width - 16); }
    private int ph() { return Math.min(226, height - 12); }
    private int left() { return (width - pw()) / 2; }
    private int top() { return (height - ph()) / 2; }

    private List<String> tabs() {
        List<String> out = new ArrayList<>(List.of("fleet", "contracts", "countdown", "map", "reports"));
        for (String id : ConsoleViews.all().keySet()) if (!out.contains(id)) out.add(id);
        out.removeIf(id -> !ConsoleViews.all().containsKey(id));
        return out;
    }
    private int[] tabBox(List<String> ids, int i) {
        int w = (pw() - 8) / Math.max(1, ids.size());
        return new int[] {left() + 4 + i * w, top() + 18, w - 2};
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = left(), y = top(), w = pw(), h = ph();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF2A7AB8);
        g.fill(x, y, x + w, y + h, 0xF40A131D);
        Ui.line(g, font, "FLIGHT CONSOLE" + (owner.isEmpty() ? "" : "  -  " + owner), x + 6, y + 6, w - 60, 0xFFFFFFFF);
        Ui.button(g, font, x + w - 46, y + 3, 42, "Close", false, mx, my);
        List<String> ids = tabs();
        for (int i = 0; i < ids.size(); i++) {
            int[] b = tabBox(ids, i);
            Ui.button(g, font, b[0], b[1], b[2], ConsoleViews.all().get(ids.get(i)).title(), ids.get(i).equals(tab), mx, my);
        }
        ConsoleViews.View view = ConsoleViews.all().get(tab);
        if (!loaded) g.drawString(font, "Loading...", x + 8, y + 40, 0xFF9FB0C0, false);
        else if (view != null) view.draw(g, font, state, x + 6, y + 36, w - 12, h - 54, mx, my);
        int ny = y + h - 14;
        for (var line : font.split(Component.literal(note), w - 12).stream().limit(1).toList()) g.drawString(font, line, x + 6, ny + 2, 0xFFFFD873, false);
        if (font.width(note) > w - 12 && my >= ny && my < y + h) g.renderTooltip(font, font.split(Component.literal(note), 260), mx, my);
    }

    /** For the test client: opens the tab with this title. */
    public boolean press(String title) {
        for (String id : ConsoleViews.all().keySet()) if (ConsoleViews.all().get(id).title().contains(title)) { tab = id; note = ""; ask(); return true; }
        return false;
    }
    @Override public boolean mouseClicked(double mx, double my, int button) {
        int x = left(), y = top(), w = pw(), h = ph();
        if (Ui.over(mx, my, x + w - 46, y + 3, 42)) { onClose(); return true; }
        List<String> ids = tabs();
        for (int i = 0; i < ids.size(); i++) {
            int[] b = tabBox(ids, i);
            if (Ui.over(mx, my, b[0], b[1], b[2])) {
                tab = ids.get(i);
                state = new CompoundTag(); loaded = false; note = "";
                ask();
                return true;
            }
        }
        ConsoleViews.View view = ConsoleViews.all().get(tab);
        return loaded && view != null && view.click(state, mx, my, x + 6, y + 36, w - 12, h - 54,
                (act, data) -> PacketDistributor.sendToServer(new SpaceNet.ConsoleAct(pos, tab + "/" + act, data)));
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        ConsoleViews.View view = ConsoleViews.all().get(tab);
        return view != null && view.scroll(sy);
    }
}
