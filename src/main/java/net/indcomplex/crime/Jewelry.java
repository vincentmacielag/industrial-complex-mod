/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** Jewelry and gadgets: bought clean in shops, or stolen (marked) from cases. Stolen goods count as hot loot for the fence. */
public final class Jewelry {
    private Jewelry() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> STOLEN =
            Reg.COMPONENTS.registerComponentType("stolen", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    public static DeferredItem<Goods> RING, NECKLACE, WATCH, GEM, PHONE, LAPTOP;

    public static void init() {
        RING = Reg.item("jewel_ring", p -> new Goods(p, 1800), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        NECKLACE = Reg.item("jewel_necklace", p -> new Goods(p, 3200), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        WATCH = Reg.item("jewel_watch", p -> new Goods(p, 2400), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        GEM = Reg.item("jewel_gem", p -> new Goods(p, 5000), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        PHONE = Reg.item("gadget_phone", p -> new Goods(p, 600), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        LAPTOP = Reg.item("gadget_laptop", p -> new Goods(p, 1400), new Item.Properties().stacksTo(8), Tab.ECONOMY);
    }

    public static class Goods extends Item {
        public final long value;
        public Goods(Properties p, long value) { super(p); this.value = value; }
        @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal("Worth $" + String.format("%,d", value)).withStyle(ChatFormatting.GREEN));
            if (isStolen(s)) {
                tip.add(Component.literal("STOLEN. Only a fence takes it (70%).").withStyle(ChatFormatting.RED));
                tip.add(Component.literal("Lost if you die.").withStyle(ChatFormatting.RED));
            } else tip.add(Component.literal("Sell it to a buyer's counter in a jewelry or pawn shop.").withStyle(ChatFormatting.GRAY));
        }
    }

    public static boolean isGoods(ItemStack s) { return s.getItem() instanceof Goods; }
    public static boolean isStolen(ItemStack s) { return s.getItem() instanceof Goods && Boolean.TRUE.equals(s.get(STOLEN.get())); }
    /** Total value of the stack (count included) when it is stolen; 0 otherwise. */
    public static long stolenValue(ItemStack s) { return isStolen(s) ? ((Goods) s.getItem()).value * s.getCount() : 0; }
    public static long value(ItemStack s) { return s.getItem() instanceof Goods g ? g.value * s.getCount() : 0; }

    public static ItemStack stolen(Item it, int n) {
        ItemStack s = new ItemStack(it, n);
        s.set(STOLEN.get(), true);
        return s;
    }
}
