/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.economy.Bank;
import net.indcomplex.space.OwnerKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

final class Soil {
    private Soil() {}
    static final int STEP = 4;
    static final int[] NEED = {4, 8, 16};
    static final String DONE = "Loose rock and dust have told all they can today. Ice cores, basalt cores and meteorite still count.";

    static boolean loose(ItemStack st) { return Lab.needs(st) > 1; }
    /** who is counted: the person behind an owner key; on free ground whoever set the machine down */
    static String who(MinecraftServer s, String owner, String by) { return !owner.isEmpty() ? OwnerKey.person(s, owner) : by.isEmpty() ? "wild" : "p:" + by; }
    static int today(MinecraftServer s, String who) {
        CompoundTag t = LabData.get(s).bag("soil").getCompound(who);
        return t.getLong("day") == Bank.day(s) ? t.getInt("n") : 0;
    }
    /** how many of this it takes for one result now; 0 = none today */
    static int need(MinecraftServer s, String who, ItemStack st) {
        if (!loose(st)) return Lab.needs(st);
        int k = today(s, who) / STEP;
        return k >= NEED.length ? 0 : NEED[k];
    }
    static void count(MinecraftServer s, String who) {
        LabData d = LabData.get(s);
        CompoundTag t = new CompoundTag();
        t.putInt("n", today(s, who) + 1);
        t.putLong("day", Bank.day(s));
        d.bag("soil").put(who, t);
        d.setDirty();
    }
}
