/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.minecraft.nbt.CompoundTag;

public record Action(String id, String label, CompoundTag args, boolean confirm) {
    public static Action of(String id, String label) { return new Action(id, label, new CompoundTag(), false); }
    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id); t.putString("label", label); t.put("args", args); t.putBoolean("confirm", confirm);
        return t;
    }
    public static Action fromTag(CompoundTag t) { return new Action(t.getString("id"), t.getString("label"), t.getCompound("args"), t.getBoolean("confirm")); }
}
