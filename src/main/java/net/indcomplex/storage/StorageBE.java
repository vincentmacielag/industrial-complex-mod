/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** The inventory of a whole storage unit, at part 0. A vanilla Container, so everything that works with chests works with it. No ticking. */
public class StorageBE extends BaseContainerBlockEntity {
    private NonNullList<ItemStack> items;
    private IItemHandler handler;
    private int signal = -1;

    public StorageBE(BlockPos pos, BlockState state) {
        super(Storage.BE.get(), pos, state);
        items = NonNullList.withSize(state.getBlock() instanceof StorageBlock b ? b.slots : 27, ItemStack.EMPTY);
    }

    public IItemHandler handler() {
        if (handler == null) handler = new InvWrapper(this) {
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return isRemoved() ? stack : super.insertItem(slot, stack, simulate); }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return isRemoved() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate); }
        };
        return handler;
    }

    public void open(ServerPlayer p) {
        if (!canOpen(p)) return;
        boolean bench = getBlockState().getBlock() instanceof StorageBlock.Workbench;
        p.openMenu(this, buf -> { buf.writeVarInt(getContainerSize()); buf.writeBoolean(bench); });
    }

    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> l) { items = l; }
    @Override public int getContainerSize() { return items.size(); }
    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return new StorageMenu(id, inv, this, getBlockState().getBlock() instanceof StorageBlock.Workbench);
    }

    /** In reach of any of its cells (a pallet rack is 3 wide and 4 high). */
    @Override
    public boolean stillValid(Player p) {
        if (level == null || level.getBlockEntity(worldPosition) != this || !(getBlockState().getBlock() instanceof StorageBlock b)) return false;
        for (int k = 0; k < b.cells(); k++) if (p.canInteractWithBlock(b.cell(worldPosition, getBlockState().getValue(StorageBlock.FACING), k), 4.0)) return true;
        return false;
    }

    public int usedSlots() {
        int n = 0;
        for (ItemStack s : items) if (!s.isEmpty()) n++;
        return n;
    }

    /** 0 = empty, 1 = up to a third of the slots, 2 = up to two thirds, 3 = more. */
    public static int fillOf(int used, int size) { return used == 0 ? 0 : used * 3 <= size ? 1 : used * 3 <= size * 2 ? 2 : 3; }

    @Override
    public void setChanged() {
        super.setChanged();
        if (level == null || level.isClientSide || isRemoved() || !(getBlockState().getBlock() instanceof StorageBlock b)) return;
        int fill = fillOf(usedSlots(), items.size());
        var facing = getBlockState().getValue(StorageBlock.FACING);
        if (getBlockState().getValue(StorageBlock.FILL) != fill) {
            for (int k = 0; k < b.cells(); k++) {
                BlockPos c = b.cell(worldPosition, facing, k);
                if (!level.isLoaded(c)) continue;
                BlockState s = level.getBlockState(c);
                if (s.is(b) && b.partOf(s) == k) level.setBlock(c, s.setValue(StorageBlock.FILL, fill), 2);
            }
        }
        int sig = AbstractContainerMenu.getRedstoneSignalFromContainer(this);
        if (sig != signal) {   // comparators next to the other cells
            signal = sig;
            for (int k = 1; k < b.cells(); k++) level.updateNeighbourForOutputSignal(b.cell(worldPosition, facing, k), b);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, reg);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        ContainerHelper.saveAllItems(tag, items, reg);
    }
}
