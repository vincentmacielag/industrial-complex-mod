/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Client side of the console tabs (FEED owns the screen; the data comes from space/ConsoleTabs with the same id). */
public final class ConsoleViews {
    private ConsoleViews() {}
    public interface View {
        String title();
        void draw(GuiGraphics g, Font font, CompoundTag state, int x, int y, int w, int h, int mouseX, int mouseY);
        /** send.accept(act, data) sends "tab/act" to the server. Return true if the click was used. */
        default boolean click(CompoundTag state, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) { return false; }
        /** The console screen was opened (again): forget what was picked before. */
        default void opened() {}
        default boolean scroll(double delta) { return false; }
    }
    private static final Map<String, View> ALL = new LinkedHashMap<>();
    public static synchronized void register(String id, View v) { ALL.put(id, v); }
    public static Map<String, View> all() { return ALL; }
}
