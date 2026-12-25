/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.moonbase.Rover;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A Rover Science Rig in the rover's locker: every new patch of Moon you drive over counts; so many patches fill one Data Cartridge from the locker. */
public final class Survey {
    private Survey() {}
    static final int CELL = 32, PATCHES = 24;

    public static boolean fitted(Rover r) { return Lab.on() && r.hold.countItem(Lab.RIG.get()) > 0; }

    /** what the driver reads beside the battery; "" = nothing new */
    public static String drive(Rover r, ServerPlayer p) {
        if (r.level().dimension() != Moonbase.MOON) return "";
        String said = "";
        LabData d = LabData.get(p.server);
        String cell = LabData.cell(r.getBlockX(), r.getBlockZ(), CELL);
        CompoundTag seen = d.bag("surveyed"), count = d.bag("patches");
        String me = p.getStringUUID();
        if (!seen.contains(cell)) {
            if (count.getInt(me) >= PATCHES && !fill(r, count, me)) return "Survey full: put a blank Data Cartridge in the locker";
            seen.putBoolean(cell, true);
            count.putInt(me, count.getInt(me) + 1);
            d.setDirty();
        }
        said = "Survey: " + count.getInt(me) + " of " + PATCHES + " patches";
        if (count.getInt(me) >= PATCHES && fill(r, count, me)) {
            d.setDirty();
            p.sendSystemMessage(Component.literal("Survey done: 1 Moon Data is in the rover's locker."));
        }
        return said;
    }
    /** one cartridge out, one data in */
    private static boolean fill(Rover r, CompoundTag count, String me) {
        for (int i = 0; i < r.hold.getContainerSize(); i++) {
            ItemStack st = r.hold.getItem(i);
            if (!st.is(Lab.CARTRIDGE.get())) continue;
            for (int k = 0; k < r.hold.getContainerSize(); k++) {
                ItemStack to = r.hold.getItem(k);
                boolean same = to.is(Lab.DATA.get()) && to.getCount() < to.getMaxStackSize(), last = k == i && st.getCount() == 1;
                if (!same && !to.isEmpty() && !last) continue;
                st.shrink(1);
                if (same) to.grow(1); else r.hold.setItem(k, new ItemStack(Lab.DATA.get()));
                r.hold.setChanged();
                count.putInt(me, count.getInt(me) - PATCHES);
                return true;
            }
        }
        return false;
    }
}
