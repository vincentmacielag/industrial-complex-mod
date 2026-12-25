/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;

final class BayStore implements IItemHandler {
    private final CargoData data;
    private final String account;

    private final String bay;

    BayStore(CargoData data, String account, String bay) { this.data = data; this.account = account; this.bay = bay; }

    private List<ItemStack> list() { return data.store(account, bay); }

    /** A closed business may leave more stacks than the bay holds: they all stay reachable. */
    @Override public int getSlots() { return Math.max(CargoEngine.BAY_STACKS, list().size()); }

    @Override public ItemStack getStackInSlot(int slot) {
        List<ItemStack> l = list();
        return slot >= 0 && slot < l.size() ? l.get(slot) : ItemStack.EMPTY;
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || slot < 0 || slot >= getSlots() || !isItemValid(slot, stack)) return stack;
        ItemStack there = getStackInSlot(slot);
        if (there.isEmpty() && slot >= CargoEngine.BAY_STACKS) return stack;
        if (!there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) return stack;
        int n = Math.min(stack.getCount(), stack.getMaxStackSize() - there.getCount());
        if (n <= 0) return stack;
        if (!simulate) {
            List<ItemStack> l = list();
            while (l.size() <= slot) l.add(ItemStack.EMPTY);
            if (l.get(slot).isEmpty()) l.set(slot, stack.copyWithCount(n));
            else l.get(slot).grow(n);
            data.setDirty();
        }
        return n == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - n);
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack there = getStackInSlot(slot);
        if (amount <= 0 || there.isEmpty()) return ItemStack.EMPTY;
        int n = Math.min(amount, Math.min(there.getCount(), there.getMaxStackSize()));
        ItemStack out = there.copyWithCount(n);
        if (!simulate) {
            there.shrink(n);
            if (there.isEmpty()) list().set(slot, ItemStack.EMPTY);
            data.setDirty();
        }
        return out;
    }

    @Override public int getSlotLimit(int slot) { return 64; }
    @Override public boolean isItemValid(int slot, ItemStack stack) { return stack.getItem().canFitInsideContainerItems(); }
}
