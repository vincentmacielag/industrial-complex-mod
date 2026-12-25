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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/** Ironclad contract: use on a block to post a hired guard there. Guards protect your property, never raid anyone else's. */
public class GuardContractItem extends Item {
    public static final long PRICE = 2500;
    public GuardContractItem(Properties p) { super(p); }

    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click a block to post one Ironclad guard there.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Costs $" + String.format("%,d", PRICE) + " on signing. Use a guard radio for orders.").withStyle(ChatFormatting.GOLD));
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (!(c.getLevel() instanceof ServerLevel sl) || !(c.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        BlockPos at = c.getClickedPos().relative(c.getClickedFace());
        if (!net.indcomplex.core.Hooks.canBuild.can(sp, at)) {
            sp.displayClientMessage(Component.literal("You can't post a guard here."), true);
            return InteractionResult.FAIL;
        }
        if (!sp.isCreative() && !net.indcomplex.core.Hooks.charge.charge(sp, PRICE, "Ironclad guard contract")) {
            sp.displayClientMessage(Component.literal("Contract fee: $" + String.format("%,d", PRICE) + " - you can't cover it."), true);
            return InteractionResult.FAIL;
        }
        SecurityGuard g = SecurityGuard.create(sl, at, sp.getUUID(), "property");
        if (g == null) return InteractionResult.FAIL;
        if (!sp.isCreative()) c.getItemInHand().shrink(1);
        sp.displayClientMessage(Component.literal("Ironclad guard posted. Right-click it with a guard radio for orders."), true);
        return InteractionResult.CONSUME;
    }
}
