/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.core.Hooks;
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

/** Right-click the ground: pays the build fee and builds a 13 x 13 lit helipad there (flat open ground works best). */
public class HelipadKitItem extends Item {
    public HelipadKitItem(Properties p) { super(p); }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(c.getPlayer() instanceof ServerPlayer p) || !(c.getLevel() instanceof ServerLevel lv)) return InteractionResult.PASS;
        BlockPos base = c.getClickedPos();
        if (c.getClickedFace() != net.minecraft.core.Direction.UP) { p.displayClientMessage(Component.literal("Click the top of the ground where the pad should go.").withStyle(ChatFormatting.RED), true); return InteractionResult.FAIL; }
        for (int dx = -6; dx <= 6; dx += 6) for (int dz = -6; dz <= 6; dz += 6)
            if (!Hooks.canBuild.can(p, base.offset(dx, 0, dz))) { p.displayClientMessage(Component.literal("You can't build there: it is someone else's property.").withStyle(ChatFormatting.RED), true); return InteractionResult.FAIL; }
        if (!p.getAbilities().instabuild && !Hooks.charge.charge(p, Ship.HELIPAD_PRICE, "Helipad construction")) {
            p.displayClientMessage(Component.literal("The build fee is $" + String.format("%,d", Ship.HELIPAD_PRICE) + ": you don't have enough.").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        BlockPos landing = Helipads.build(lv, base, p.getUUID(), p.getGameProfile().getName());
        if (!p.getAbilities().instabuild) c.getItemInHand().shrink(1);
        p.sendSystemMessage(Component.literal("[Shipping] Helipad built at " + landing.getX() + ", " + landing.getY() + ", " + landing.getZ() + ". Helicopter shipping is now available to you.").withStyle(ChatFormatting.GREEN));
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        t.add(Component.literal("Right-click open ground: builds a 13x13 lit helipad (fee $" + String.format("%,d", Ship.HELIPAD_PRICE) + ").").withStyle(ChatFormatting.GRAY));
        t.add(Component.literal("Unlocks helicopter shipping: fastest, express bonus on contracts.").withStyle(ChatFormatting.GRAY));
    }
}
