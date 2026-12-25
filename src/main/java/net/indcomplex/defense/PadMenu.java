/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class PadMenu extends AbstractContainerMenu {
    public static final int W = 200, H = 188;
    public final BlockPos pos;
    private final ContainerData data;

    public PadMenu(int id, Inventory inv, net.minecraft.network.RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), new SimpleContainerData(2), new ItemStackHandler(2));
    }
    public PadMenu(int id, Inventory inv, LaunchPadBlockEntity be) { this(id, inv, be.getBlockPos(), be.data, be.inv); }
    private PadMenu(int id, Inventory inv, BlockPos pos, ContainerData data, IItemHandler h) {
        super(Defense.PAD_MENU.get(), id);
        this.pos = pos; this.data = data;
        addSlot(new SlotItemHandler(h, 0, 30, 40));
        addSlot(new SlotItemHandler(h, 1, 30, 70));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 20 + c * 18, 106 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 20 + c * 18, 164));
        addDataSlots(data);
    }
    public int phase() { return data.get(0); }
    public int countdown() { return data.get(1); }

    @Override public ItemStack quickMoveStack(Player p, int idx) {
        Slot s = slots.get(idx);
        if (s == null || !s.hasItem()) return ItemStack.EMPTY;
        ItemStack st = s.getItem(), copy = st.copy();
        if (idx < 2) { if (!moveItemStackTo(st, 2, slots.size(), true)) return ItemStack.EMPTY; }
        else if (!moveItemStackTo(st, 0, 2, false)) return ItemStack.EMPTY;
        if (st.isEmpty()) s.setByPlayer(ItemStack.EMPTY); else s.setChanged();
        return copy;
    }
    @Override public boolean stillValid(Player p) { return p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 144; }
}
