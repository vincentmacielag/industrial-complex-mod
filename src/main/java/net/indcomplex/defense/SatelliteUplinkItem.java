/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Opens the Satellite Console (needs a recon satellite in orbit). */
public class SatelliteUplinkItem extends Item {
    public SatelliteUplinkItem(Properties p) { super(p.stacksTo(1)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) openConsole(sp);
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    public static void openConsole(ServerPlayer sp) {
        if (!Hooks.hasPerk.has(sp, "recon")) {
            sp.displayClientMessage(Component.literal("No recon satellite in orbit. Build one and fly it on a Heron from a Launch Mount."), true);
            return;
        }
        List<String> found = Hooks.findStructures.nearby((ServerLevel) sp.level(), sp.blockPosition(), 3000);
        PacketDistributor.sendToPlayer(sp, new DefNet.ReconList(found.size() > 40 ? found.subList(0, 40) : found));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Needs a recon satellite in orbit").withStyle(ChatFormatting.GRAY));
    }
}
