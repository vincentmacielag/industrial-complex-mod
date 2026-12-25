/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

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

import java.util.*;

/** Stolen goods taken from faction stash houses. They have no market price, so the Tablet market and legal shops will not touch them: only crime fences buy. */
public final class Hot {
    private Hot() {}
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> FROM =
            Reg.COMPONENTS.registerComponentType("hot_from", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    public static final Map<String, Long> VALUE = new LinkedHashMap<>();
    public static final Map<String, String> LABEL = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Goods>> ITEMS = new LinkedHashMap<>();

    public static void init() {
        reg("art", "hot_art", "Stolen art", 14000);
        reg("jewelry", "hot_jewelry", "Stolen jewelry", 6500);
        reg("electronics", "hot_electronics", "Stolen electronics", 3200);
        reg("contraband", "hot_contraband", "Contraband crate", 4500);
        reg("carparts", "hot_car_parts", "Stolen car parts", 2200);
        reg("cash", "hot_cash", "Hot cash bundle", 5000);
    }
    private static void reg(String key, String id, String label, long value) {
        VALUE.put(key, value); LABEL.put(key, label);
        ITEMS.put(key, Reg.item(id, p -> new Goods(p, key, value), new Item.Properties().stacksTo(16), Tab.ECONOMY));
    }

    public static class Goods extends Item {
        public final String type; public final long value;
        public Goods(Properties p, String type, long value) { super(p); this.type = type; this.value = value; }
        @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal("Worth about $" + String.format("%,d", value)).withStyle(ChatFormatting.GREEN));
            Fac fac = Fac.get(from(s));
            tip.add(Component.literal("HOT" + (fac == null ? "" : ": stolen from " + fac.name())).withStyle(ChatFormatting.RED));
            tip.add(Component.literal("Only a crime fence buys it. Shops and the market refuse.").withStyle(ChatFormatting.GRAY));
            if (fac != null) tip.add(Component.literal(fac.name() + " will not buy it back. Their rivals pay extra.").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
    public static boolean is(ItemStack s) { return !s.isEmpty() && s.getItem() instanceof Goods; }
    public static String type(ItemStack s) { return s.getItem() instanceof Goods g ? g.type : ""; }
    public static long unit(ItemStack s) { return s.getItem() instanceof Goods g ? g.value : 0; }
    public static String from(ItemStack s) { String f = s.get(FROM.get()); return f == null ? "" : f; }
    public static ItemStack make(String type, int n, String from) {
        ItemStack s = new ItemStack(ITEMS.get(type).get(), n);
        if (from != null && !from.isEmpty()) s.set(FROM.get(), from);
        return s;
    }

    /** Rolls a goods mix worth about {@code value}, in the faction's usual goods. */
    public static List<ItemStack> roll(Fac f, long value, Random r) {
        List<ItemStack> out = new ArrayList<>();
        long left = value; int guard = 0;
        while (left > 1500 && out.size() < 27 && guard++ < 80) {
            String t = f.goods()[r.nextInt(f.goods().length)];
            if (r.nextInt(5) == 0) t = new ArrayList<>(VALUE.keySet()).get(r.nextInt(VALUE.size()));
            long v = VALUE.get(t);
            int n = (int) Math.max(1, Math.min(8, Math.min(left / v, 1 + r.nextInt(4))));
            if (v * n > left * 1.3 && n > 1) n = 1;
            out.add(make(t, n, f.id())); left -= v * n;
        }
        return out;
    }
}
