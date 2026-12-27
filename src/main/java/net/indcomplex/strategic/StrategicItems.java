/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.defense.DefItems;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/**
 * Strategic Submarine-Launched Ballistic Missile (SLBM) & MIRV Warhead items, base prices, and munitions jobs.
 */
public final class StrategicItems {
    private StrategicItems() {}

    public static final DeferredItem<StrategicItem> TRIDENT_SLBM = Reg.item(
            "trident_slbm",
            p -> new StrategicItem(p.stacksTo(4), List.of(
                    Component.literal("Western SSBN Ballistic Missile (Columbia-class)").withStyle(ChatFormatting.AQUA),
                    Component.literal("Payload: Up to 4 independent MIRV warheads").withStyle(ChatFormatting.GRAY),
                    Component.literal("Precision CEP: 4 m  |  Max Range: 12,000 blocks").withStyle(ChatFormatting.GREEN),
                    Component.literal("Store in SSBN cargo hold or inventory to launch.").withStyle(ChatFormatting.DARK_GRAY)
            )),
            Reg.Tab.DEFENSE);

    public static final DeferredItem<StrategicItem> BULAVA_SLBM = Reg.item(
            "bulava_slbm",
            p -> new StrategicItem(p.stacksTo(4), List.of(
                    Component.literal("Eastern SSBN Ballistic Missile (Borei-class)").withStyle(ChatFormatting.RED),
                    Component.literal("Payload: Up to 3 independent MIRV warheads").withStyle(ChatFormatting.GRAY),
                    Component.literal("Precision CEP: 14 m  |  Max Range: 8,000 blocks").withStyle(ChatFormatting.YELLOW),
                    Component.literal("Store in SSBN cargo hold or inventory to launch.").withStyle(ChatFormatting.DARK_GRAY)
            )),
            Reg.Tab.DEFENSE);

    public static final DeferredItem<StrategicItem> CONVENTIONAL_RV = Reg.item(
            "conventional_rv",
            p -> new StrategicItem(p.stacksTo(16), List.of(
                    Component.literal("Precision Tungsten/HE Bunker-Buster MIRV").withStyle(ChatFormatting.GOLD),
                    Component.literal("14 m crater  |  380 kinetic/blast damage").withStyle(ChatFormatting.GRAY),
                    Component.literal("Clean conventional strike — no nuclear fallout.").withStyle(ChatFormatting.GREEN)
            )),
            Reg.Tab.DEFENSE);

    public static final DeferredItem<StrategicItem> NUCLEAR_WARHEAD = Reg.item(
            "nuclear_warhead",
            p -> new StrategicItem(p.stacksTo(4), List.of(
                    Component.literal("STRATEGIC THERMONUCLEAR WARHEAD").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
                    Component.literal("38 m vaporized crater  |  54 m scorched zone  |  65 m lethal blast").withStyle(ChatFormatting.RED),
                    Component.literal("WARNING: Catastrophic global standing loss & nuclear war risk!").withStyle(ChatFormatting.YELLOW),
                    Component.literal("Blast zone auto-rebuilds after 1 real-time hour.").withStyle(ChatFormatting.DARK_GRAY)
            )),
            Reg.Tab.DEFENSE);

    private static boolean initialized;

    public static void init() {
        if (initialized) return;
        initialized = true;

        // Realistic strategic-tier list prices
        Shops.price("indcomplex:trident_slbm", 2_200_000L, Shops.ARMS);
        Shops.price("indcomplex:bulava_slbm", 1_650_000L, Shops.ARMS);
        Shops.price("indcomplex:conventional_rv", 420_000L, Shops.ARMS);
        Shops.price("indcomplex:nuclear_warhead", 6_500_000L, Shops.ARMS);

        registerRecipes();
    }

    /** Registers late-game Munitions Cell assembly jobs (in addition to standard JSON crafting recipes). */
    public static void registerRecipes() {
        Jobs.register(new Job("trident_slbm", TRIDENT_SLBM, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                Job.in(DefItems.SOLID_ROCKET_MOTOR, 6),
                Job.in(DefItems.GUIDANCE_UNIT, 4),
                Job.in(DefItems.AVIONICS_BAY, 2),
                Job.in(DefItems.PAYLOAD_FAIRING, 2),
                lazy("indcomplex:rad_processor_chip", 2),
                lazy("indcomplex:titanium_plate", 8)),
                90 * 20, null, false));

        Jobs.register(new Job("bulava_slbm", BULAVA_SLBM, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                Job.in(DefItems.SOLID_ROCKET_MOTOR, 5),
                Job.in(DefItems.GUIDANCE_UNIT, 3),
                Job.in(DefItems.AVIONICS_BAY, 2),
                Job.in(DefItems.PAYLOAD_FAIRING, 2),
                Job.in(() -> Parts.CIRCUIT_BOARD.get(), 8),
                lazy("indcomplex:steel_plate", 10)),
                80 * 20, null, false));

        Jobs.register(new Job("conventional_rv", CONVENTIONAL_RV, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                Job.in(DefItems.WARHEAD, 4),
                lazy("indcomplex:heat_shield_panel", 4),
                lazy("indcomplex:inconel_plate", 4),
                Job.in(DefItems.GUIDANCE_UNIT, 1),
                Job.in(() -> Parts.EXPLOSIVE_CHARGE.get(), 6)),
                45 * 20, null, false));

        Jobs.register(new Job("nuclear_warhead", NUCLEAR_WARHEAD, 1, MachineType.Kind.MUNITIONS, 3, List.of(
                lazy("indcomplex:core_barrel_s", 2),
                lazy("indcomplex:rad_processor_chip", 4),
                lazy("indcomplex:heat_shield_panel", 6),
                lazy("indcomplex:inconel_plate", 8),
                Job.in(() -> Parts.EXPLOSIVE_CHARGE.get(), 8),
                lazy("indcomplex:reactor_fuel_assembly", 4)),
                120 * 20, null, false));
    }

    private static Job.Input lazy(String id, int count) {
        return new Job.Input(() -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .map(Ingredient::of).orElse(Ingredient.of(Items.IRON_INGOT)), count);
    }

    public static final class StrategicItem extends Item {
        private final List<Component> tooltip;

        public StrategicItem(Properties props, List<Component> tooltip) {
            super(props);
            this.tooltip = tooltip;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.addAll(tooltip);
        }
    }
}
