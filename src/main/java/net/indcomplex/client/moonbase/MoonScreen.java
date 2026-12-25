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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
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
    // 040 moonsci: heading bars, goods pictures and progress bars
    private record Icon(ItemStack stack, int x, int y) {}
    private record Bar(int x, int y, int w, int done) {}
    private final List<Icon> icons = new ArrayList<>();
    private final List<Bar> bars = new ArrayList<>();
    private final List<Text> heads = new ArrayList<>();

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
        icons.clear();
        bars.clear();
        heads.clear();
        more = false;
        int w = panel(), x = (width - w) / 2, y = 34, bottom = height - 30;
        ListTag lines = data.getList("lines", 10);
        scroll = Math.max(0, Math.min(scroll, lines.size() - 1));
        for (int i = scroll; i < lines.size(); i++) {
            CompoundTag l = lines.getCompound(i);
            if (l.getBoolean("h")) {
                if (y + 34 > bottom) { more = true; break; }
                heads.add(new Text(Component.literal(l.getString("t")).getVisualOrderText(), x, y + 3));
                y += 20;
                continue;
            }
            ResourceLocation item = ResourceLocation.tryParse(l.getString("i"));
            boolean icon = l.contains("i") && item != null, bar = l.contains("bar");
            int in = icon ? 20 : 0;
            ListTag bs = l.getList("b", 10);
            int bw = 0;
            for (int k = 0; k < bs.size(); k++) bw += font.width(bs.getCompound(k).getString("l")) + 12;
            List<FormattedCharSequence> wrapped = font.split(Component.literal(l.getString("t")), Math.max(80, w - bw - 6 - in));
            int h = Math.max(wrapped.size() * 10, icon ? 16 : bs.isEmpty() ? 10 : 16) + 3 + (bar ? 8 : 0);
            if (y + h > bottom) { more = true; break; }
            for (int k = 0; k < wrapped.size(); k++) texts.add(new Text(wrapped.get(k), x + in, y + 3 + k * 10 + (icon ? 2 : 0)));
            if (icon) icons.add(new Icon(new ItemStack(BuiltInRegistries.ITEM.get(item)), x, y));
            if (bar) bars.add(new Bar(x, y + h - 9, w, l.getInt("bar")));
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
        for (Text t : heads) {
            g.fill(t.x - 4, t.y - 3, t.x + panel() + 4, t.y + 11, 0xFF26313D);
            g.fill(t.x - 4, t.y - 3, t.x - 2, t.y + 11, 0xFFE27828);
            g.drawString(font, t.s, t.x + 2, t.y, 0xFFFFFFFF);
        }
        for (Bar b : bars) {
            g.fill(b.x, b.y, b.x + b.w, b.y + 5, 0xFF11161C);
            g.fill(b.x, b.y, b.x + b.w * Math.max(0, Math.min(100, b.done)) / 100, b.y + 5, 0xFF58B8D8);
        }
        for (Icon i : icons) g.renderItem(i.stack, i.x, i.y);
        g.drawCenteredString(font, data.getString("title"), width / 2, 8, 0xFFFFFFFF);
        g.drawCenteredString(font, data.getString("said"), width / 2, 20, 0xFFFFD166);
        for (Text t : texts) g.drawString(font, t.s, t.x, t.y, 0xFFE4E8EC);
        if (more || scroll > 0) g.drawString(font, "Scroll for more", 6, height - 18, 0xFF8A949E);
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        int w = panel(), x = (width - w) / 2;
        g.fill(x - 8, 3, x + w + 8, height - 3, 0xF0161C23);
        g.renderOutline(x - 8, 3, w + 16, height - 6, 0xFF46525F);
        g.fill(x - 7, 4, x + w + 7, 31, 0xFF1F2933);
        g.fill(x - 7, 31, x + w + 7, 32, 0xFFE27828);
    }
    @Override public boolean isPauseScreen() { return false; }
}
