/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;
import java.util.function.Supplier;

/** Barrel kinds and the logistics helpers shared by the pumpjack, refinery and storage tank. */
public final class Barrels {
    private Barrels() {}

    public enum Kind {
        CRUDE("crude", () -> Oil.CRUDE_ITEM.get()), FUEL("fuel", () -> Oil.FUEL_ITEM.get()), JET("jet fuel", () -> Oil.JET_ITEM.get());
        public final String label; private final Supplier<Item> item;
        Kind(String l, Supplier<Item> i) { label = l; item = i; }
        public Item item() { return item.get(); }
        public static Kind of(ItemStack s) { for (Kind k : values()) if (s.is(k.item())) return k; return null; }
    }
    public static final int TANK_CAP = 64;

    /** Cells touching the machine from outside (cached by the caller). */
    public static List<BlockPos> around(BlockPos origin, Direction f, MachineType t) { return Multiblock.neighbors(origin, f, t); }

    /** Put up to n barrels into whatever touches the machine: storage tanks first, then any item handler. Returns how many went in. */
    public static int push(Level level, List<BlockPos> nb, Kind kind, int n) {
        int left = n;
        for (BlockPos p : nb) {
            if (left <= 0) break;
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof StorageTankBlockEntity tank) { left -= tank.insert(kind, left); continue; }
            if (be == null) continue;
            for (Direction d : Direction.values()) {
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, p, d);
                if (h == null) continue;
                ItemStack s = new ItemStack(kind.item(), left);
                for (int i = 0; i < h.getSlots() && !s.isEmpty(); i++) s = h.insertItem(i, s, false);
                left = s.getCount();
                break;
            }
        }
        return n - left;
    }

    /** Pull up to n barrels of a kind from neighbouring tanks / containers. */
    public static int pull(Level level, List<BlockPos> nb, Kind kind, int n) {
        int got = 0;
        for (BlockPos p : nb) {
            if (got >= n) break;
            BlockEntity be = level.getBlockEntity(p);
            if (be instanceof StorageTankBlockEntity tank) { got += tank.extract(kind, n - got); continue; }
            if (be == null) continue;
            for (Direction d : Direction.values()) {
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, p, d);
                if (h == null) continue;
                for (int i = 0; i < h.getSlots() && got < n; i++) {
                    if (!h.getStackInSlot(i).is(kind.item())) continue;
                    ItemStack ex = h.extractItem(i, n - got, false);
                    got += ex.getCount();
                }
                break;
            }
        }
        return got;
    }

    public static void give(Player p, Kind kind, int n) {
        while (n > 0) {
            int c = Math.min(n, 16);
            ItemStack s = new ItemStack(kind.item(), c);
            if (!p.getInventory().add(s)) p.drop(s, false);
            n -= c;
        }
    }
}
