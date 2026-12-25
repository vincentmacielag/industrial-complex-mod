/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.sentry;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

/** 4 ammo slots + the player's inventory; the mode, range and state numbers ride along as container data. */
public class SentryMenu extends AbstractContainerMenu {
    public static final int W = 220, H = 232;
    public final BlockPos pos; public final Sentry.Kind kind; public final boolean owner;
    private final ContainerData data;

    public SentryMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), Sentry.Kind.values()[buf.readInt()], buf.readBoolean(), new SimpleContainerData(9), new ItemStackHandler(4));
    }
    public SentryMenu(int id, Inventory inv, SentryBE be) {
        this(id, inv, be.getBlockPos(), be.type(), be.isOwner(inv.player), be.data, be.inv);
    }
    private SentryMenu(int id, Inventory inv, BlockPos pos, Sentry.Kind kind, boolean owner, ContainerData data, IItemHandler h) {
        super(Sentry.MENU.get(), id);
        this.pos = pos; this.kind = kind; this.owner = owner; this.data = data;
        for (int i = 0; i < 4; i++) addSlot(new SlotItemHandler(h, i, 12 + i * 20, 30));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 29 + c * 18, 150 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 29 + c * 18, 208));
        addDataSlots(data);
    }
    public int mode() { return data.get(0); }
    public boolean police() { return data.get(1) != 0; }
    public int range() { return data.get(2); }
    public int rounds() { return data.get(3); }
    public boolean onProperty() { return data.get(5) != 0; }
    /** 0 off, 1 no ammo, 2 ready, 3 engaging */
    public int state() { return data.get(6); }
    public int maxRange() { return data.get(7); }
    public boolean ground() { return data.get(8) != 0; }

    @Override public ItemStack quickMoveStack(Player p, int idx) {
        Slot s = slots.get(idx);
        if (s == null || !s.hasItem()) return ItemStack.EMPTY;
        ItemStack st = s.getItem(), copy = st.copy();
        if (idx < 4) { if (!moveItemStackTo(st, 4, slots.size(), true)) return ItemStack.EMPTY; }
        else if (!moveItemStackTo(st, 0, 4, false)) return ItemStack.EMPTY;
        if (st.isEmpty()) s.setByPlayer(ItemStack.EMPTY); else s.setChanged();
        return copy;
    }
    @Override public boolean stillValid(Player p) { return p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 100; }
}
