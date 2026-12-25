/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 54-slot storage bin. Shows its most common item on the front label and how full it is. */
public class PartBinBE extends RandomizableContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(54, ItemStack.EMPTY);
    public ItemStack display = ItemStack.EMPTY;
    public float fill;

    public PartBinBE(BlockPos pos, BlockState state) { super(Automation.PART_BIN_BE.get(), pos, state); }

    @Override protected Component getDefaultName() { return Component.translatable("container.indcomplex.part_bin"); }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> l) { items = l; }
    @Override public int getContainerSize() { return 54; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return ChestMenu.sixRows(id, inv, this); }

    private void recompute() {
        ItemStack best = ItemStack.EMPTY; int bestN = 0; float total = 0;
        for (ItemStack s : items) {
            if (s.isEmpty()) continue;
            total += (float) s.getCount() / s.getMaxStackSize();
            int n = 0;
            for (ItemStack o : items) if (ItemStack.isSameItem(o, s)) n += o.getCount();
            if (n > bestN) { bestN = n; best = s; }
        }
        display = best.isEmpty() ? ItemStack.EMPTY : best.copyWithCount(1);
        fill = Math.min(1f, total / 54f * 1.0f);
    }

    @Override public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) {
            ItemStack od = display; float of = fill;
            recompute();
            if (!ItemStack.isSameItem(od, display) || Math.abs(of - fill) > 0.02f)
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, items, reg);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items = NonNullList.withSize(54, ItemStack.EMPTY);
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, items, reg);
        if (tag.contains("disp")) display = ItemStack.parse(reg, tag.getCompound("disp")).orElse(ItemStack.EMPTY);
        else recompute();
        if (tag.contains("fill")) fill = tag.getFloat("fill");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        if (!display.isEmpty()) t.put("disp", display.save(reg));
        t.putFloat("fill", fill);
        return t;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
