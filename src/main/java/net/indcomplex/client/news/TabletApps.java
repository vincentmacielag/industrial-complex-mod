/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class TabletApps {
    public record App(int order, String id, String label, int color, Supplier<ItemStack> icon, Runnable open, IntSupplier badge) {}
    private static final List<App> APPS = new ArrayList<>();
    private TabletApps() {}

    public static synchronized void add(int order, String id, String label, int color, Supplier<ItemStack> icon, Runnable open, IntSupplier badge) {
        APPS.removeIf(a -> a.id().equals(id));
        APPS.add(new App(order, id, label, color, icon, open, badge));
        APPS.sort(Comparator.comparingInt(App::order));
    }
    public static synchronized List<App> all() {   // a feature the server switched off has no app
        return new ArrayList<>(APPS.stream().filter(a -> !net.indcomplex.core.Lanes.hidden("app:" + a.id())).toList());
    }
    public static App get(String id) { for (App a : all()) if (a.id().equals(id)) return a; return null; }

    /** Back to the Tablet's home screen (asks the server for fresh data, like using the Tablet item). */
    public static void home() {
        Screen s = new TabletScreen().keepScroll();
        Minecraft.getInstance().setScreen(s);
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new net.indcomplex.news.NewsNet.Act("refresh", new net.minecraft.nbt.CompoundTag()));
    }

    static void drawIcon(GuiGraphics g, App a, int x, int y, int size) {
        int c = a.color() | 0xFF000000, d = ((c >> 1) & 0x7F7F7F) | 0xFF000000;
        g.fillGradient(x + 1, y, x + size - 1, y + size, c, d);
        g.fillGradient(x, y + 1, x + 1, y + size - 1, c, d);
        g.fillGradient(x + size - 1, y + 1, x + size, y + size - 1, c, d);
        float k = size / 26f;
        g.pose().pushPose();
        g.pose().translate(x + size / 2f - 8 * k, y + size / 2f - 8 * k, 0);
        g.pose().scale(k, k, 1f);
        g.renderItem(a.icon().get(), 0, 0);
        g.pose().popPose();
    }
}
