/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import net.indcomplex.client.news.Scroll;
import net.indcomplex.machine.MachineContracts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Consumer;

/**
 * The "Contracts (N)" button in a machine screen's title bar and the list it opens over the screen. Nothing is drawn until
 * the server has answered, so on a server without the packets the screen looks as before.
 */
public final class ContractsPanel {
    private static final int ROW_H = 22, EVERY = 100;   // ticks between two questions

    @EventBusSubscriber(modid = net.indcomplex.IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent e) {
            e.enqueueWork(() -> MachineContracts.clientHandler = (pos, data) -> Minecraft.getInstance().execute(() -> {
                var screen = Minecraft.getInstance().screen;
                if (screen instanceof MachineScreen m) m.contracts.apply(pos, data);
                else if (screen instanceof net.indcomplex.client.metals.SmelterScreen s) s.contracts.apply(pos, data);
            }));
        }
    }

    private final BlockPos pos;
    private final Consumer<Item> pick;   // null: this machine has no part to select
    private ListTag lines;               // null: no answer yet
    private int count, ticks;
    private boolean open, swallow;   // swallow: the release that belongs to a click the panel took
    private final Scroll scroll = new Scroll();
    private int bx, by, bh, px, py, pw, ph;

    public ContractsPanel(BlockPos pos, Consumer<Item> pick) { this.pos = pos; this.pick = pick; }

    /** Where the button ends and how high it is, and the area the list covers. */
    public void place(int buttonRight, int buttonY, int buttonH, int x, int y, int w, int h) {
        bx = buttonRight; by = buttonY; bh = buttonH; px = x; py = y; pw = w; ph = h;
        ask();
    }

    private void ask() {
        var con = Minecraft.getInstance().getConnection();
        if (con != null && con.hasChannel(MachineContracts.Ask.TYPE)) PacketDistributor.sendToServer(new MachineContracts.Ask(pos));
        ticks = 0;
    }

    public void tick() { if (++ticks >= EVERY) ask(); }

    void apply(BlockPos at, CompoundTag d) {
        if (!at.equals(pos)) return;
        count = d.getInt("n");
        lines = d.getList("l", Tag.TAG_COMPOUND);
        if (lines.isEmpty()) open = false;
    }

    public boolean open() { return open; }
    public void close() { open = false; }

    private String label(Font font) { return lines == null ? "" : lines.isEmpty() ? "No contracts here" : "Contracts (" + count + ")"; }

    /** Width the title must leave free. */
    public int width(Font font) { return lines == null ? 0 : font.width(label(font)) + 10; }

    private boolean onButton(Font font, double mx, double my) {
        return lines != null && !lines.isEmpty() && mx >= bx - width(font) && mx < bx && my >= by && my < by + bh;
    }

    /** Call after super.render, so the list lies over slots and widgets. */
    public void render(GuiGraphics g, Font font, int mx, int my) {
        if (lines == null) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, 350);
        int w = width(font), x = bx - w;
        if (lines.isEmpty()) g.drawString(font, label(font), x + 5, by + (bh - 8) / 2, 0xFF9AA4B0, false);
        else {
            g.fill(x, by, bx, by + bh, onButton(font, mx, my) || open ? 0xFF35618F : 0xFF4A515C);
            g.drawString(font, label(font), x + 5, by + (bh - 8) / 2, 0xFFFFFFFF, false);
        }
        if (open) list(g, font, mx, my);
        g.pose().popPose();
    }

    private int visible() { return (ph - 16) / ROW_H; }

    private void list(GuiGraphics g, Font font, int mx, int my) {
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF101216);
        g.fill(px, py, px + pw, py + ph, 0xFF23272D);
        g.drawString(font, fit(font, pick == null ? "Your contracts made here" : "Your contracts made here - click to select the part", pw - 8), px + 4, py + 4, 0xFFFFD27A, false);
        int off = scroll.set(lines.size(), visible());
        for (int r = 0; r < visible() && r + off < lines.size(); r++) {
            CompoundTag t = lines.getCompound(r + off);
            int ry = py + 15 + r * ROW_H;
            boolean over = pick != null && mx >= px && mx < px + pw && my >= ry && my < ry + ROW_H - 1;
            g.fill(px + 2, ry, px + pw - 5, ry + ROW_H - 1, over ? 0xFF2E343C : 0xFF1B1E23);
            boolean step = !t.getString("part").isEmpty();
            Item shown = item(t.getString(step ? "part" : "item"));
            g.renderItem(new ItemStack(shown), px + 4, ry + 2);
            String have = t.getInt("done") + "/" + t.getInt("qty");
            int hw = font.width(have), room = pw - 32 - hw - 8;
            String name = step ? name(shown) + " - part for " + name(item(t.getString("item"))) : name(shown);
            g.drawString(font, fit(font, name, room), px + 23, ry + 2, step ? 0xFFB8D4FF : 0xFFFFFFFF, false);
            g.drawString(font, have, px + pw - 9 - hw, ry + 2, 0xFFFFFFFF, false);
            int grade = t.getInt("g");
            String line = (grade < 0 ? "Any grade" : "Grade " + "ABC".charAt(Math.min(2, grade)) + (grade == 0 ? "" : " or better"))
                    + "  |  " + left(t.getLong("left")) + "  |  pays " + net.indcomplex.economy.Money.fmt(t.getLong("pay"));
            g.drawString(font, fit(font, line, pw - 32), px + 23, ry + 12, 0xFF9AA4B0, false);
        }
        scroll.bar(g, px + pw - 4, py + 15, visible() * ROW_H);
    }

    private static String left(long ticks) {
        if (ticks <= 0) return "due now";
        long s = ticks / 20;
        return String.format("%d:%02d left", s / 60, s % 60);
    }
    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    private static String name(Item i) { return new ItemStack(i).getHoverName().getString(); }
    private static String fit(Font font, String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + ".."; }

    /** True when the click was for the button or the open list; the screen then does nothing else with it. */
    public boolean click(Font font, double mx, double my) {
        return swallow = take(font, mx, my);
    }
    /** The release after such a click must not reach the slots under the list (it would put down a carried stack). */
    public boolean release() { boolean s = swallow; swallow = false; return s; }

    private boolean take(Font font, double mx, double my) {
        if (onButton(font, mx, my)) { open = !open; if (open) ask(); return true; }
        if (!open) return false;
        if (mx < px || mx >= px + pw || my < py || my >= py + ph) { open = false; return true; }
        int r = (int) Math.floor((my - py - 15) / ROW_H);
        if (pick != null && r >= 0 && r < visible() && r + scroll.off < lines.size()) {
            CompoundTag t = lines.getCompound(r + scroll.off);
            open = false;
            pick.accept(item(t.getString(t.getString("part").isEmpty() ? "item" : "part")));
        }
        return true;
    }

    public void wheel(double dy) { scroll.wheel(dy, 1); }

    /** For test scripts: "open" or "pick N". */
    String test(Font font, String what) {
        if (lines == null) return "no answer from the server";
        if (what.equals("open")) { open = !lines.isEmpty(); return label(font) + ", " + lines.size() + " lines"; }
        int n = Integer.parseInt(what.substring(5).trim());
        if (!open || n >= lines.size()) return "not shown: " + what;
        click(font, px + 30, py + 15 + (n - scroll.off) * ROW_H + 4);
        return "picked line " + n;
    }
}
