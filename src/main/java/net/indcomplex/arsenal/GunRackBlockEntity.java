/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class GunRackBlockEntity extends BlockEntity {
    public final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    public GunRackBlockEntity(BlockPos pos, BlockState st) { super(Arsenal.RACK_BE.get(), pos, st); }

    /** Fills the first free cradle. */
    public boolean hang(ItemStack s) {
        for (int i = 0; i < 2; i++) if (items.get(i).isEmpty()) { items.set(i, s); changed(); return true; }
        return false;
    }
    public ItemStack takeLast() {
        for (int i = 1; i >= 0; i--) if (!items.get(i).isEmpty()) { ItemStack s = items.get(i); items.set(i, ItemStack.EMPTY); changed(); return s; }
        return ItemStack.EMPTY;
    }
    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider p) { super.saveAdditional(t, p); ContainerHelper.saveAllItems(t, items, p); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider p) { super.loadAdditional(t, p); items.clear(); for (int i = 0; i < 2; i++) items.set(i, ItemStack.EMPTY); ContainerHelper.loadAllItems(t, items, p); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider p) { CompoundTag t = new CompoundTag(); saveAdditional(t, p); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
