/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import net.indcomplex.economy.ExportDockBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.UUID;

/**
 * Remembers who placed and who last used an export dock, and offers an insert-only item handler. It holds no items: what goes in is on the contract
 * at once (same as loading by hand). Not a Container, so nothing treats it as a chest. Docks from older saves get one on first access.
 */
public class ExportDockBE extends BlockEntity {
    private UUID placer, lastUser;

    public ExportDockBE(BlockPos pos, BlockState state) { super(Storage.DOCK_BE.get(), pos, state); }

    public void placedBy(UUID who) { placer = who; setChanged(); }
    public UUID placer() { return placer; }
    public void usedBy(UUID who) { if (!who.equals(lastUser)) { lastUser = who; setChanged(); } }

    private final IItemHandler handler = new IItemHandler() {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return insertItem(slot, stack, true).getCount() < stack.getCount(); }
        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (isRemoved() || !(level instanceof ServerLevel sl)) return stack;
            return ExportDockBlock.feed(sl.getServer(), worldPosition, stack, simulate, placer, lastUser);
        }
    };

    public IItemHandler handler() { return handler; }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        placer = tag.hasUUID("placer") ? tag.getUUID("placer") : null;
        lastUser = tag.hasUUID("lastUser") ? tag.getUUID("lastUser") : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (placer != null) tag.putUUID("placer", placer);
        if (lastUser != null) tag.putUUID("lastUser", lastUser);
    }
}
