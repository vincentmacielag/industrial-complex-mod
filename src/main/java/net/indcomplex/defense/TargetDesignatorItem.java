/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Right-click a block (even far away) to store its position; then use the item on a Missile Launcher to send it the target. */
public class TargetDesignatorItem extends Item {
    public TargetDesignatorItem(Properties p) { super(p.stacksTo(1)); }

    private static void store(Player player, ItemStack st, BlockPos pos) {
        st.set(Defense.TARGET.get(), pos.immutable());
        player.displayClientMessage(Component.literal("Target marked: X " + pos.getX() + "  Z " + pos.getZ() + "  (Y " + pos.getY() + ")"), true);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        if (!ctx.getLevel().isClientSide) store(ctx.getPlayer(), ctx.getItemInHand(), ctx.getClickedPos());
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(320));
        if (!level.isClientSide) {
            BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (bh.getType() == HitResult.Type.BLOCK) store(player, st, bh.getBlockPos());
            else player.displayClientMessage(Component.literal("No block in range (320 blocks)"), true);
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        BlockPos t = stack.get(Defense.TARGET.get());
        tip.add(Component.literal(t == null ? "No target marked" : "Target: " + t.getX() + ", " + t.getY() + ", " + t.getZ()).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click a far block to mark it, then right-click a Missile Launcher").withStyle(ChatFormatting.DARK_GRAY));
    }
}
