/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/** Bulk storage for barrels of one kind (crude, fuel or jet fuel), up to 64. Exposes an item handler so pumps and conveyors can use it. */
public class StorageTankBlockEntity extends BlockEntity {
    public Barrels.Kind kind;   // null = empty
    public int amount;

    public StorageTankBlockEntity(BlockPos pos, BlockState state) { super(Oil.TANK_BE.get(), pos, state); }

    public int insert(Barrels.Kind k, int n) {
        if (n <= 0 || (kind != null && kind != k && amount > 0)) return 0;
        int put = Math.min(n, Barrels.TANK_CAP - amount);
        if (put <= 0) return 0;
        kind = k; amount += put; sync();
        return put;
    }
    public int extract(Barrels.Kind k, int n) {
        if (kind != k || amount <= 0) return 0;
        int take = Math.min(n, amount);
        amount -= take; if (amount == 0) kind = null; sync();
        return take;
    }
    void sync() { setChanged(); if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    public final IItemHandler handler = new IItemHandler() {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int s) { return kind == null || amount <= 0 ? ItemStack.EMPTY : new ItemStack(kind.item(), Math.min(amount, 64)); }
        @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) {
            Barrels.Kind k = Barrels.Kind.of(st);
            if (k == null || (kind != null && kind != k && amount > 0)) return st;
            int put = Math.min(st.getCount(), Barrels.TANK_CAP - amount);
            if (put <= 0) return st;
            if (!sim) { kind = k; amount += put; sync(); }
            ItemStack r = st.copy(); r.shrink(put); return r;
        }
        @Override public ItemStack extractItem(int s, int n, boolean sim) {
            if (kind == null || amount <= 0) return ItemStack.EMPTY;
            int take = Math.min(Math.min(n, amount), 64);
            ItemStack out = new ItemStack(kind.item(), take);
            if (!sim) { amount -= take; if (amount == 0) kind = null; sync(); }
            return out;
        }
        @Override public int getSlotLimit(int s) { return Barrels.TANK_CAP; }
        @Override public boolean isItemValid(int s, ItemStack st) { Barrels.Kind k = Barrels.Kind.of(st); return k != null && (kind == null || amount == 0 || kind == k); }
    };

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("kind", kind == null ? -1 : kind.ordinal()); tag.putInt("amount", amount);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        int k = tag.getInt("kind"); kind = k < 0 || k >= Barrels.Kind.values().length ? null : Barrels.Kind.values()[k];
        amount = tag.getInt("amount");
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
