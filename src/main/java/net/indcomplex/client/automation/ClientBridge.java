/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.automation;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

public final class ClientBridge {
    private ClientBridge() {}
    public static void open(CompoundTag d) {
        Minecraft.getInstance().setScreen(new TaskScreen(d));
    }
}
