/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.world.item.ItemStack;

public interface KeepsMaterial {
    /** Everything it holds, the material of the work in hand included. It gives none of it a second time. */
    java.util.List<ItemStack> takeContents();
}
