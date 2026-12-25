/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import net.indcomplex.core.Reg;
import net.indcomplex.machine.Machines;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** The two aerospace robots, sold on the Tablet market (skyline_metals, "bought" goods). */
public final class AeroRobots {
    private AeroRobots() {}
    public static final DeferredBlock<AeroRobotBlock> WELDING = Reg.BLOCKS.register("welding_robot", () -> new AeroRobotBlock(true, Machines.machineProps().strength(3f, 9f)));
    public static final DeferredBlock<AeroRobotBlock> ASSEMBLY = Reg.BLOCKS.register("aircraft_assembly_robot", () -> new AeroRobotBlock(false, Machines.machineProps().strength(3f, 9f)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AeroRobotBE>> BE = Reg.BLOCK_ENTITIES.register("aero_robot",
            () -> BlockEntityType.Builder.of(AeroRobotBE::new, WELDING.get(), ASSEMBLY.get()).build(null));
    public static final DeferredItem<Item> WELDING_ITEM = item("welding_robot", WELDING, "Welds airframes and engine structures. Stand it within 7 blocks of a weld cell, aerostructure hall, assembly stand or jig: that machine runs 30% faster and (sneak + click to switch) restarts its job by itself.");
    public static final DeferredItem<Item> ASSEMBLY_ITEM = item("aircraft_assembly_robot", ASSEMBLY, "Drills and rivets aircraft structure. Stand it within 7 blocks of an aerostructure hall, engine stand, test stand or jig: that machine runs 30% faster and (sneak + click to switch) restarts its job by itself.");

    private static DeferredItem<Item> item(String id, java.util.function.Supplier<? extends Block> b, String tip) {
        return Reg.item(id, p -> new BlockItem(b.get(), p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) { t.add(Component.literal(tip).withStyle(ChatFormatting.GRAY)); t.add(Component.literal("Tier 4 aerospace robot. Two robots of both kinds stack.").withStyle(ChatFormatting.DARK_AQUA)); }
        }, Reg.Tab.MACHINES);
    }
}
