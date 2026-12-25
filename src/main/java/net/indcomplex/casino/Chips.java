/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;

/** Casino chips: five denominations as items; helpers count, take (with change) and give. */
public final class Chips {
    private Chips() {}
    public static final int[] DENOMS = {1000, 100, 25, 5, 1};

    public static final class ChipItem extends Item {
        public final int value;
        public ChipItem(int value, Properties p) { super(p); this.value = value; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal("Golden Spindle Casino chip: $" + value).withStyle(ChatFormatting.GOLD));
            t.add(Component.literal("Cash out at the cashier cage").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static int valueOf(ItemStack s) { return s.getItem() instanceof ChipItem c ? c.value : 0; }

    public static long total(Player p) {
        long n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) { ItemStack s = inv.getItem(i); n += (long) valueOf(s) * s.getCount(); }
        return n;
    }

    /** Remove `amt` worth of chips (smallest first), returning any overshoot as change. False (and nothing removed) if short. */
    public static boolean take(ServerPlayer p, long amt) {
        if (amt <= 0) return true;
        if (total(p) < amt) return false;
        Inventory inv = p.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) if (valueOf(inv.getItem(i)) > 0) slots.add(i);
        slots.sort((a, b) -> Integer.compare(valueOf(inv.getItem(a)), valueOf(inv.getItem(b))));
        long removed = 0;
        for (int i : slots) {
            ItemStack s = inv.getItem(i);
            int v = valueOf(s);
            while (!s.isEmpty() && removed < amt) { s.shrink(1); removed += v; }
            if (removed >= amt) break;
        }
        if (removed > amt) give(p, removed - amt);
        return true;
    }

    public static void give(ServerPlayer p, long amt) {
        for (int d : DENOMS) {
            long n = amt / d;
            amt -= n * d;
            var item = Casino.CHIPS.get(d).get();
            while (n > 0) {
                int c = (int) Math.min(n, 64);
                ItemStack s = new ItemStack(item, c);
                if (!p.getInventory().add(s)) p.drop(s, false);
                n -= c;
            }
        }
    }

    public static String fmt(long v) { return String.format("%,d", v); }
}
