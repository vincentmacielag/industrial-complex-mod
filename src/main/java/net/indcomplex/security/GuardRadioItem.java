/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/** Orders for hired guards. Right-click a guard: cycle Hold / Follow. Click two blocks, then a guard: Patrol between them. */
public class GuardRadioItem extends Item {
    public GuardRadioItem(Properties p) { super(p); }

    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Click your guard: Hold post / Follow you.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Click two blocks (A, B) then the guard: Patrol A-B.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Garrison guards: click up to 8 points for a patrol route; sneak-click a guard: crew the nearest gun or console.").withStyle(ChatFormatting.GRAY));
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (t.contains("a")) tip.add(Component.literal("A set" + (t.contains("b") ? ", B set" : "")).withStyle(ChatFormatting.AQUA));
    }

    public static BlockPos point(ItemStack s, String k) {
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return t.contains(k) ? BlockPos.of(t.getLong(k)) : null;
    }
    public static void clear(ItemStack s) { CustomData.update(DataComponents.CUSTOM_DATA, s, t -> { t.remove("a"); t.remove("b"); t.remove("route"); }); }
    public static List<BlockPos> route(ItemStack s) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (long l : s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getLongArray("route")) out.add(BlockPos.of(l));
        return out;
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel().isClientSide || c.getPlayer() == null) return InteractionResult.SUCCESS;
        ItemStack s = c.getItemInHand();
        BlockPos p = c.getClickedPos().above();
        boolean setB = point(s, "a") != null && point(s, "b") == null;
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> {
            if (setB) t.putLong("b", p.asLong());
            else { t.putLong("a", p.asLong()); t.remove("b"); t.remove("route"); }
            long[] r = t.getLongArray("route");
            if (r.length < 8) { r = java.util.Arrays.copyOf(r, r.length + 1); r[r.length - 1] = p.asLong(); t.putLongArray("route", r); }
        });
        c.getPlayer().displayClientMessage(Component.literal(setB ? "Point B set. Now click the guard to patrol A-B." : "Point A set."), true);
        return InteractionResult.CONSUME;
    }
}
