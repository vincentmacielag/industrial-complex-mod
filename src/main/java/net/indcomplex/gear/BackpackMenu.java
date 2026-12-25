/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gear;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.ArrayList;
import java.util.List;

/** A chest screen backed by the bag's CONTAINER component. The open bag itself can't be moved, and no bag goes inside a bag. */
public class BackpackMenu extends ChestMenu {
    private final SimpleContainer box;
    private final ItemStack bag;
    private final int invSlot, size;
    private final Player owner;

    static BackpackMenu create(int id, Inventory inv, ItemStack bag, int rows, int invSlot) {
        int n = rows * 9;
        SimpleContainer box = new SimpleContainer(n);
        NonNullList<ItemStack> list = NonNullList.withSize(n, ItemStack.EMPTY);
        bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(list);
        for (int i = 0; i < n; i++) box.setItem(i, list.get(i));
        return new BackpackMenu(id, inv, box, bag, rows, invSlot);
    }

    private BackpackMenu(int id, Inventory inv, SimpleContainer box, ItemStack bag, int rows, int invSlot) {
        super(rows == 6 ? MenuType.GENERIC_9x6 : MenuType.GENERIC_9x3, id, inv, box, rows);
        this.box = box; this.bag = bag; this.invSlot = invSlot; this.size = rows * 9; this.owner = inv.player;
        box.addListener(c -> save());
    }

    private void save() {
        if (bag.isEmpty()) return;
        List<ItemStack> l = new ArrayList<>(size);
        for (int i = 0; i < size; i++) l.add(box.getItem(i).copy());
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(l));
    }

    @Override public boolean stillValid(Player p) { return !bag.isEmpty() && p.getInventory().getItem(invSlot) == bag; }

    @Override public void clicked(int slotId, int button, ClickType type, Player p) {
        if (slotId >= 0 && slotId < slots.size() && slots.get(slotId).getItem() == bag) return;          // the open bag stays put
        if (type == ClickType.SWAP && p.getInventory().getItem(button) == bag) return;                       // number-key / F swaps onto it
        super.clicked(slotId, button, type, p);
        // no bag inside a bag: hand any back
        for (int i = 0; i < size; i++) {
            ItemStack s = box.getItem(i);
            if (s.getItem() instanceof BackpackItem) { box.setItem(i, ItemStack.EMPTY); if (!p.level().isClientSide) p.getInventory().placeItemBackInInventory(s); }
        }
    }

    @Override public void removed(Player p) { super.removed(p); save(); }
}
