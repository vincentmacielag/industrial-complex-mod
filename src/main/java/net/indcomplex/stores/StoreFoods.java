/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.stores;

import net.indcomplex.core.Reg;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

import java.util.LinkedHashMap;
import java.util.Map;

public final class StoreFoods {
    private StoreFoods() {}

    /** Drinks use the drinking animation. */
    public static final class Drink extends Item {
        public Drink(Properties p) { super(p); }
        @Override public UseAnim getUseAnimation(ItemStack s) { return UseAnim.DRINK; }
        @Override public SoundEvent getDrinkingSound() { return SoundEvents.GENERIC_DRINK; }
        @Override public SoundEvent getEatingSound() { return SoundEvents.GENERIC_DRINK; }
    }

    /** id -> {nutrition, saturation x10, base price}. Order = creative tab order. */
    public static final Map<String, int[]> FOODS = new LinkedHashMap<>();
    static {
        FOODS.put("baguette", new int[]{5, 7, 6});
        FOODS.put("bagel", new int[]{5, 6, 5});
        FOODS.put("croissant", new int[]{6, 6, 7});
        FOODS.put("donut", new int[]{4, 5, 4});
        FOODS.put("pizza_slice", new int[]{8, 8, 11});
        FOODS.put("sandwich", new int[]{8, 9, 12});
        FOODS.put("coffee", new int[]{1, 1, 6});
        FOODS.put("soda_can", new int[]{2, 2, 4});
        FOODS.put("canned_beans", new int[]{6, 6, 7});
        FOODS.put("potato_chips", new int[]{3, 3, 4});
        FOODS.put("apple_pie", new int[]{8, 8, 14});
        FOODS.put("cinnamon_roll", new int[]{6, 7, 8});
        FOODS.put("muffin", new int[]{5, 5, 6});
        FOODS.put("pretzel", new int[]{4, 4, 4});
    }

    public static void init() {
        for (var e : FOODS.entrySet()) {
            String id = e.getKey(); int[] v = e.getValue();
            FoodProperties.Builder b = new FoodProperties.Builder().nutrition(v[0]).saturationModifier(v[1] / 10f);
            boolean drink = id.equals("coffee") || id.equals("soda_can");
            if (drink) b.alwaysEdible();
            if (id.equals("coffee")) b.effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 45, 0), 1.0f);   // 45 s of speed
            if (id.equals("soda_can")) b.effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 10, 0), 1.0f);
            FoodProperties fp = b.build();
            Item.Properties p = new Item.Properties().food(fp);
            if (drink) Reg.item(id, Drink::new, p, Reg.Tab.ECONOMY); else Reg.item(id, Item::new, p, Reg.Tab.ECONOMY);
        }
    }
}
