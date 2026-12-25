/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.Direction;

import java.util.List;

/** Right-click the ground: builds the kit's site in front of you, facing away. */
public class KitItem extends Item {
    public final Kits.Kind kind;
    public KitItem(Properties p, Kits.Kind kind) { super(p); this.kind = kind; }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(c.getLevel() instanceof ServerLevel lv) || !(c.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (c.getClickedFace() != Direction.UP) { sp.displayClientMessage(Component.literal("Click the top of the ground where the yard should start."), true); return InteractionResult.FAIL; }
        Direction f = sp.getDirection();
        String err = Kits.start(lv, sp, c.getClickedPos(), f, kind, false);
        if (err != null) { sp.displayClientMessage(Component.literal("Can't build the " + kind.title + ": " + err + ". The kit is kept."), false); return InteractionResult.FAIL; }
        if (!sp.getAbilities().instabuild) c.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        for (String l : kind.tooltip) tip.add(Component.literal(l).withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
