/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metals;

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

/** Smelter screen layout (GUI 256 x 216): slots on the left, recipe list on the right, inventory at the bottom. */
public class SmelterMenu extends AbstractContainerMenu {
    /** client only: the "All metals" page hides the furnace slots */
    public boolean guide;
    public static final int GUI_W = 296, GUI_H = 232;
    public static final int IN_X = 14, IN_Y = 36, FUEL_X = 14, FUEL_Y = 78, OUT_X = 124, OUT_Y = 56, INV_X = 68, INV_Y = 150;
    public final SmelterBlockEntity be;
    public final BlockPos pos;
    public final Smelters.Kind kind;
    public final ContainerData data;

    public SmelterMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) { this(id, inv, buf.readBlockPos()); }
    private SmelterMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, inv.player.level().getBlockEntity(pos) instanceof SmelterBlockEntity m ? m : null, pos, new SimpleContainerData(7));
    }
    public SmelterMenu(int id, Inventory inv, SmelterBlockEntity be) { this(id, inv, be, be.getBlockPos(), be.data); }
    private SmelterMenu(int id, Inventory inv, SmelterBlockEntity be, BlockPos pos, ContainerData data) {
        super(Metals.MENU.get(), id);
        this.be = be; this.pos = pos; this.data = data;
        this.kind = be != null ? be.kind() : Smelters.Kind.CRUCIBLE;
        IItemHandler h = be != null ? be.items : new ItemStackHandler(SmelterBlockEntity.SLOTS);
        for (int i = 0; i < 3; i++) addSlot(new SlotItemHandler(h, i, IN_X + i * 20, IN_Y) { @Override public boolean isActive() { return !guide; } });
        addSlot(new SlotItemHandler(h, SmelterBlockEntity.FUEL, FUEL_X, FUEL_Y) { @Override public boolean isActive() { return !guide; } });
        addSlot(new SlotItemHandler(h, SmelterBlockEntity.OUT, OUT_X, OUT_Y) { @Override public boolean mayPlace(ItemStack s) { return false; } @Override public boolean isActive() { return !guide; } });
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, INV_X + c * 18, INV_Y + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, INV_X + c * 18, INV_Y + 58));
        addDataSlots(data);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack ret = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack s = slot.getItem(); ret = s.copy();
            if (index < SmelterBlockEntity.SLOTS) {
                if (!moveItemStackTo(s, SmelterBlockEntity.SLOTS, slots.size(), true)) return ItemStack.EMPTY;
            } else {
                boolean fuel = SmelterBlockEntity.burnTime(s) > 0;
                int a = fuel ? SmelterBlockEntity.FUEL : 0, b = fuel ? SmelterBlockEntity.FUEL + 1 : 3;
                if (!moveItemStackTo(s, a, b, false)) return ItemStack.EMPTY;
            }
            if (s.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        }
        return ret;
    }

    @Override public boolean stillValid(Player p) { return be != null && !be.isRemoved() && p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 100; }
}
