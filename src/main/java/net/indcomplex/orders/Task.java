/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * One machine, one job, {@code sets} cycles.
 * {@code machine} is the controller block. {@code inputs} are example stacks of everything the run needs (never over a stack size each;
 * any item the job's ingredient accepts will do), {@code insertLevel} 0 = no cutting insert, {@code output} is one cycle's result.
 */
public record Task(String key, int order, String jobId, BlockPos machine, int sets, List<ItemStack> inputs, int insertLevel, ItemStack output) {

    CompoundTag save(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putString("key", key); t.putInt("order", order); t.putString("job", jobId); t.putLong("pos", machine.asLong());
        t.putInt("sets", sets); t.putInt("insert", insertLevel);
        ListTag l = new ListTag();
        for (ItemStack s : inputs) if (!s.isEmpty()) l.add(s.save(reg));
        t.put("in", l);
        if (!output.isEmpty()) t.put("out", output.save(reg));
        return t;
    }

    static Task load(CompoundTag t, HolderLookup.Provider reg) {
        List<ItemStack> in = new ArrayList<>();
        for (Tag x : t.getList("in", Tag.TAG_COMPOUND)) { ItemStack s = ItemStack.parseOptional(reg, (CompoundTag) x); if (!s.isEmpty()) in.add(s); }
        return new Task(t.getString("key"), t.getInt("order"), t.getString("job"), BlockPos.of(t.getLong("pos")), t.getInt("sets"), in,
                t.getInt("insert"), ItemStack.parseOptional(reg, t.getCompound("out")));
    }
}
