/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class DynamiteItem extends Item {
    public DynamiteItem(Properties p) { super(p.stacksTo(16)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.8f, 1.0f);
        if (!level.isClientSide) {
            DynamiteEntity d = new DynamiteEntity(level, player);
            d.setItem(st.copyWithCount(1));
            d.shootFromRotation(player, player.getXRot(), player.getYRot(), -4f, 0.9f, 1f);
            level.addFreshEntity(d);
        }
        if (!player.getAbilities().instabuild) st.shrink(1);
        player.getCooldowns().addCooldown(this, 15);
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click to light and throw. 2.5 second fuse.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Clears rock, dirt and gravel. Ore is never destroyed.").withStyle(ChatFormatting.GOLD));
        tip.add(Component.literal("Does nothing in protected towns (except inside mines).").withStyle(ChatFormatting.DARK_GRAY));
    }
}
