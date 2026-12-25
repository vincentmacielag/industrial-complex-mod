/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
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

/** GUI 176x196: Stock / Card / Book slots on the left, Output on the right, status in the middle. */
public class CncMenu extends AbstractContainerMenu {
    public static final int W = 176, H = 196;
    public static final int STOCK_X = 14, STOCK_Y = 24, CARD_X = 14, CARD_Y = 52, BOOK_X = 14, BOOK_Y = 80, OUT_X = 146, OUT_Y = 52;
    public final DesktopCncBlockEntity be;
    public final BlockPos pos;
    private final ContainerData data;

    public CncMenu(int id, Inventory inv, FriendlyByteBuf buf) { this(id, inv, buf.readBlockPos()); }
    private CncMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, inv.player.level().getBlockEntity(pos) instanceof DesktopCncBlockEntity m ? m : null, pos, new SimpleContainerData(3));
    }
    public CncMenu(int id, Inventory inv, DesktopCncBlockEntity be) { this(id, inv, be, be.getBlockPos(), be.data); }
    private CncMenu(int id, Inventory inv, DesktopCncBlockEntity be, BlockPos pos, ContainerData data) {
        super(Cnc.MENU.get(), id);
        this.be = be; this.pos = pos; this.data = data;
        IItemHandler h = be != null ? be.inv : new ItemStackHandler(4);
        addSlot(new SlotItemHandler(h, DesktopCncBlockEntity.STOCK, STOCK_X, STOCK_Y));
        addSlot(new SlotItemHandler(h, DesktopCncBlockEntity.CARD, CARD_X, CARD_Y));
        addSlot(new SlotItemHandler(h, DesktopCncBlockEntity.BOOK, BOOK_X, BOOK_Y));
        addSlot(new SlotItemHandler(h, DesktopCncBlockEntity.OUT, OUT_X, OUT_Y) {
            @Override public boolean mayPlace(ItemStack s) { return false; }
        });
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 114 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, 172));
        addDataSlots(data);
    }

    public float progress() { return data.get(0) / 1000f; }
    public DesktopCncBlockEntity.State state() { return DesktopCncBlockEntity.State.values()[Math.max(0, Math.min(2, data.get(1)))]; }
    public int line() { return data.get(2); }

    /** 0 run (auto source), 1 stop, 10 run card, 11 run book, 12 run stored program. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be == null || be.getLevel() == null || be.getLevel().isClientSide) return true;
        if (id == 1) { be.stop(); return true; }
        int src = id == 0 ? 0 : id == 10 ? 1 : id == 11 ? 2 : id == 12 ? 3 : -1;
        if (src < 0) return false;
        String err = be.startFromSource(src);
        if (err != null) be.report(err);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        if (index < 4) {
            if (!moveItemStackTo(stack, 4, 40, true)) return ItemStack.EMPTY;
        } else {
            boolean moved;
            if (stack.getItem() instanceof ProgramCardItem) moved = moveItemStackTo(stack, 1, 2, false);
            else if (Cnc.bookText(stack) != null) moved = moveItemStackTo(stack, 2, 3, false);
            else if (Cnc.materialOf(stack) != null) moved = moveItemStackTo(stack, 0, 1, false);
            else moved = false;
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player p) {
        return be != null && !be.isRemoved() && p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 100;
    }
}
