/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.economy;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/** Client entry point: receives state snapshots from the server and opens/updates the market screen. */
public final class EconClient {
    private EconClient() {}

    public static void state(CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof EconScreen s) { s.apply(tag); return; }
        if (tag.getBoolean("open")) {
            EconScreen s = new EconScreen();
            mc.setScreen(s);
            s.apply(tag);
        }
    }
}
