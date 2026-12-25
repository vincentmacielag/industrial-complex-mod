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

public class FragGrenadeItem extends Item {
    public FragGrenadeItem(Properties p) { super(p.stacksTo(16)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.8f, 1.2f);
        if (!level.isClientSide) {
            FragGrenadeEntity g = new FragGrenadeEntity(level, player);
            g.setItem(st.copyWithCount(1));
            g.shootFromRotation(player, player.getXRot(), player.getYRot(), -6f, 1.1f, 1f);
            level.addFreshEntity(g);
        }
        if (!player.getAbilities().instabuild) st.shrink(1);
        player.getCooldowns().addCooldown(this, 12);
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Right-click to throw. 3 second fuse, bounces.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Does not break blocks by default.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
