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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class LauncherMenu extends AbstractContainerMenu {
    public static final int W = 200, H = 196;
    public final BlockPos pos;
    private final ContainerData data;
    private final MissileLauncherBlockEntity be;

    public LauncherMenu(int id, Inventory inv, net.minecraft.network.RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), null, new SimpleContainerData(7), new ItemStackHandler(1));
    }
    public LauncherMenu(int id, Inventory inv, MissileLauncherBlockEntity be) {
        this(id, inv, be.getBlockPos(), be, be.data, be.inv);
    }
    private LauncherMenu(int id, Inventory inv, BlockPos pos, MissileLauncherBlockEntity be, ContainerData data, IItemHandler h) {
        super(Defense.LAUNCHER_MENU.get(), id);
        this.pos = pos; this.be = be; this.data = data;
        addSlot(new SlotItemHandler(h, 0, 20, 46));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 20 + c * 18, 114 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 20 + c * 18, 172));
        addDataSlots(data);
    }

    private static int unpack(int lo, int hi) { return ((hi & 0xFFFF) << 16) | (lo & 0xFFFF); }
    public int targetX() { return unpack(data.get(0), data.get(1)); }
    public int targetZ() { return unpack(data.get(2), data.get(3)); }
    public int phase() { return data.get(4); }
    public boolean hasTarget() { return data.get(5) != 0; }
    public int distance() { return data.get(6); }

    @Override public ItemStack quickMoveStack(Player p, int idx) {
        Slot s = slots.get(idx);
        if (s == null || !s.hasItem()) return ItemStack.EMPTY;
        ItemStack st = s.getItem(), copy = st.copy();
        if (idx == 0) { if (!moveItemStackTo(st, 1, slots.size(), true)) return ItemStack.EMPTY; }
        else if (!moveItemStackTo(st, 0, 1, false)) return ItemStack.EMPTY;
        if (st.isEmpty()) s.setByPlayer(ItemStack.EMPTY); else s.setChanged();
        return copy;
    }
    @Override public boolean stillValid(Player p) { return p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 100; }
}
