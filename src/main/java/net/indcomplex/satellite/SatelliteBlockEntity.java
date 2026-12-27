/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import net.indcomplex.defense.DefItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Clearable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The item a standing satellite was. Taken out exactly once: by hand, by the forks, or by breaking it. */
public class SatelliteBlockEntity extends BlockEntity implements Clearable {
    private ItemStack stack = ItemStack.EMPTY;
    private boolean taken;

    public SatelliteBlockEntity(BlockPos pos, BlockState state) { super(DefItems.SATELLITE_BE.get(), pos, state); }

    void set(ItemStack s) { stack = s; taken = false; setChanged(); }
    /** A copy, for looking. A block set by a command has no item of its own: it counts as a new one. */
    ItemStack shown() { return stack.isEmpty() ? new ItemStack(getBlockState().getBlock()) : stack.copy(); }
    ItemStack take() {
        ItemStack s = taken ? ItemStack.EMPTY : shown();
        clearContent();
        return s;
    }
    @Override public void clearContent() { stack = ItemStack.EMPTY; taken = true; setChanged(); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.saveAdditional(t, reg);
        if (!stack.isEmpty()) t.put("item", stack.save(reg));
        if (taken) t.putBoolean("taken", true);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.loadAdditional(t, reg);
        stack = ItemStack.parseOptional(reg, t.getCompound("item"));
        taken = t.getBoolean("taken");
    }
}
