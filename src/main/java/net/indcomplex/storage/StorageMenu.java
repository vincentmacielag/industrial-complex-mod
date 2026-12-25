/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Slot order: storage (0..n-1), player inventory (27), hotbar (9), then on the workbench the crafting result and the 3x3 grid.
 * All storage slots exist on both sides; the screen only moves them around (scrolling and search are client side).
 * A workbench slot that a craft empties is refilled from the bench's own storage.
 */
public class StorageMenu extends AbstractContainerMenu {
    public static final int COLS = 9, MAX_ROWS = 6, PANEL = 194, SIDE = 76;

    public final Container storage;
    public final int size;
    public final boolean bench;
    /** Visible storage rows and the x of the main panel (the workbench has the crafting grid on the left). */
    public final int rows, left;
    private final Player player;
    private final CraftingContainer grid;
    private final ResultContainer result;

    public StorageMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new SimpleContainer(buf.readVarInt()), buf.readBoolean());
    }

    public StorageMenu(int id, Inventory inv, Container storage, boolean bench) {
        super(Storage.MENU.get(), id);
        this.storage = storage;
        this.size = storage.getContainerSize();
        this.bench = bench;
        this.player = inv.player;
        this.rows = Math.min(MAX_ROWS, (size + COLS - 1) / COLS);
        this.left = bench ? SIDE : 0;
        this.grid = bench ? new TransientCraftingContainer(this, 3, 3) : null;
        this.result = bench ? new ResultContainer() : null;
        for (int i = 0; i < size; i++) {
            boolean shown = i < rows * COLS;
            addSlot(new StorageSlot(storage, i, shown ? left + 8 + (i % COLS) * 18 : -2000, shown ? 18 + (i / COLS) * 18 : -2000, shown));
        }
        int invY = 18 + rows * 18 + 13;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, 9 + r * 9 + c, left + 8 + c * 18, invY + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, left + 8 + c * 18, invY + 58));
        if (bench) {
            addSlot(new BenchResult(inv.player, grid, result, 0, 30, 96));
            for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) addSlot(new Slot(grid, c + r * 3, 12 + c * 18, 18 + r * 18));
        }
    }

    /** A storage slot the screen can hide (scrolled away or filtered out). */
    public static final class StorageSlot extends Slot {
        private final boolean shown;
        public StorageSlot(Container c, int i, int x, int y, boolean shown) { super(c, i, x, y); this.shown = shown; }
        @Override public boolean isActive() { return shown; }
    }

    private int invStart() { return size; }
    private int resultSlot() { return size + 36; }

    @Override
    public boolean stillValid(Player p) { return storage.stillValid(p); }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int inv = invStart(), end = inv + 36;
        if (bench && index == resultSlot()) {
            stack.getItem().onCraftedBy(stack, p.level(), p);
            if (!moveItemStackTo(stack, inv, end, true)) return ItemStack.EMPTY;
            slot.onQuickCraft(stack, copy);
        } else if (index < size || index >= end) {
            if (!moveItemStackTo(stack, inv, end, index < size)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, size, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
        slot.onTake(p, stack);
        if (bench && index == resultSlot()) p.drop(stack, false);
        return copy;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) { return slot.container != result && super.canTakeItemForPickAll(stack, slot); }

    // ------------------------------------------------------------------ crafting
    @Override
    public void slotsChanged(Container c) {
        if (!bench || c != grid) return;
        Level level = player.level();
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return;
        CraftingInput in = grid.asCraftInput();
        ItemStack out = ItemStack.EMPTY;
        var found = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, level);
        if (found.isPresent()) {
            RecipeHolder<CraftingRecipe> h = found.get();
            if (result.setRecipeUsed(level, sp, h)) {
                ItemStack made = h.value().assemble(in, level.registryAccess());
                if (made.isItemEnabled(level.enabledFeatures())) out = made;
            }
        }
        result.setItem(0, out);
        setRemoteSlot(resultSlot(), out);
        sp.connection.send(new ClientboundContainerSetSlotPacket(containerId, incrementStateId(), resultSlot(), out));
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        if (bench) clearContainer(p, grid);
    }

    private ItemStack pull(ItemStack wanted) {
        for (int i = size - 1; i >= 0; i--)
            if (ItemStack.isSameItemSameComponents(storage.getItem(i), wanted)) return storage.removeItem(i, 1);
        return ItemStack.EMPTY;
    }

    private final class BenchResult extends ResultSlot {
        BenchResult(Player p, CraftingContainer grid, Container result, int i, int x, int y) { super(p, grid, result, i, x, y); }

        @Override
        public void onTake(Player p, ItemStack stack) {
            ItemStack[] before = new ItemStack[9];
            for (int i = 0; i < 9; i++) before[i] = grid.getItem(i).copy();
            super.onTake(p, stack);
            if (p.level().isClientSide) return;
            for (int i = 0; i < 9; i++) {
                if (before[i].isEmpty() || !grid.getItem(i).isEmpty()) continue;
                ItemStack next = pull(before[i]);
                if (!next.isEmpty()) grid.setItem(i, next);
            }
        }
    }
}
