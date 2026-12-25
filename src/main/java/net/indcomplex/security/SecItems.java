/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

public final class SecItems {
    private SecItems() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> LOOT_VALUE =
            Reg.COMPONENTS.registerComponentType("loot_value", b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    public static DeferredItem<LootItem> CASH_BUNDLE, GOLD_BAR, BEARER_BOND;
    public static DeferredItem<ThermalDrillItem> THERMAL_DRILL;
    public static DeferredItem<BoltCuttersItem> BOLT_CUTTERS;
    public static DeferredItem<BreachingChargeItem> BREACHING_CHARGE;
    public static DeferredItem<GuardContractItem> GUARD_CONTRACT;
    public static DeferredItem<GuardRadioItem> GUARD_RADIO;
    public static DeferredItem<Item> GUARD_RIFLE;
    public static DeferredItem<DeferredSpawnEggItem> GUARD_SPAWN_EGG;

    static void init() {
        CASH_BUNDLE = Reg.item("cash_bundle", p -> new LootItem(p, 1000, "Marked cash bundle"), new Item.Properties().stacksTo(16), Tab.ECONOMY);
        GOLD_BAR = Reg.item("gold_bar", p -> new LootItem(p, 8000, "Vault gold bar"), new Item.Properties().stacksTo(8), Tab.ECONOMY);
        BEARER_BOND = Reg.item("bearer_bond", p -> new LootItem(p, 15000, "Bearer bond"), new Item.Properties().stacksTo(8), Tab.ECONOMY);
        THERMAL_DRILL = Reg.item("thermal_drill", ThermalDrillItem::new, new Item.Properties().stacksTo(1), Tab.DEFENSE);
        BOLT_CUTTERS = Reg.item("bolt_cutters", BoltCuttersItem::new, new Item.Properties().durability(24), Tab.DEFENSE);
        BREACHING_CHARGE = Reg.item("breaching_charge", BreachingChargeItem::new, new Item.Properties().stacksTo(8), Tab.DEFENSE);
        net.indcomplex.core.Shops.price(net.indcomplex.core.Reg.MODID + ":breaching_charge", 650, net.indcomplex.core.Shops.GEAR);
        Breach.init();
        GUARD_CONTRACT = Reg.item("ironclad_guard_contract", GuardContractItem::new, new Item.Properties().stacksTo(8), Tab.ECONOMY);
        GUARD_RADIO = Reg.item("guard_radio", GuardRadioItem::new, new Item.Properties().stacksTo(1), Tab.ECONOMY);
        // held by guards; not meant for players but registered so the model resolves
        GUARD_RIFLE = Reg.item("guard_rifle", Item::new, new Item.Properties().stacksTo(1), Tab.DEFENSE);
    }

    public static void initEgg() {
        GUARD_SPAWN_EGG = Reg.item("security_guard_spawn_egg",
                p -> new DeferredSpawnEggItem(SecEntities.GUARD, 0x1D2B45, 0xC9A227, p), new Item.Properties(), Tab.DEFENSE);
    }

    public static boolean isLoot(ItemStack s) { return s.getItem() instanceof LootItem || net.indcomplex.crime.Jewelry.isStolen(s); }
    public static long value(ItemStack s) {
        if (net.indcomplex.crime.Jewelry.isStolen(s)) return net.indcomplex.crime.Jewelry.stolenValue(s);
        if (!(s.getItem() instanceof LootItem li)) return 0;
        Long v = s.get(LOOT_VALUE.get());
        return (v != null ? v : li.defaultValue) * s.getCount();
    }
    public static ItemStack cash(long value) {
        ItemStack s = new ItemStack(CASH_BUNDLE.get());
        s.set(LOOT_VALUE.get(), value);
        return s;
    }

    public static class LootItem extends Item {
        public final long defaultValue; final String blurb;
        public LootItem(Properties p, long def, String blurb) { super(p); this.defaultValue = def; this.blurb = blurb; }
        @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
            Long v = s.get(LOOT_VALUE.get());
            long val = v != null ? v : defaultValue;
            tip.add(Component.literal("Value: $" + String.format("%,d", val)).withStyle(ChatFormatting.GREEN));
            tip.add(Component.literal("Hot loot. Only a fence will take it (70%).").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Lost if you die.").withStyle(ChatFormatting.RED));
        }
    }
}
