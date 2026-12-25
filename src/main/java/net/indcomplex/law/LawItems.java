/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

public final class LawItems {
    private LawItems() {}
    public static DeferredItem<Item> LOCKPICK, TASER, BATON;

    static void init() {
        LOCKPICK = Reg.item("lockpick", p -> new Item(p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
                tip.add(Component.literal("Use on a locked cell door: set all five pins.").withStyle(ChatFormatting.GRAY));
                tip.add(Component.literal("Sold by Black Ledger fences.").withStyle(ChatFormatting.GRAY));
            }
        }, new Item.Properties().stacksTo(16), Tab.DEFENSE);
        TASER = Reg.item("police_taser", Item::new, new Item.Properties().stacksTo(1), Tab.DEFENSE);
        BATON = Reg.item("police_baton", Item::new, new Item.Properties().stacksTo(1), Tab.DEFENSE);
        Reg.item("wanted_board", p -> new BlockItem(LawBlocks.BOARD.get(), p), Tab.ECONOMY);
        Reg.item("police_barrier", p -> new BlockItem(LawBlocks.BARRIER.get(), p), Tab.DEFENSE);
        Reg.item("cell_door", p -> new BlockItem(LawBlocks.CELL_DOOR.get(), p), Tab.DEFENSE);
        Reg.item("cell_intercom", p -> new BlockItem(LawBlocks.INTERCOM.get(), p), Tab.DEFENSE);
    }
}
