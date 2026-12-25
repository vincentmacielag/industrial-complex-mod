/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** Stores a G-code program. Right-click in the air to open the program editor. */
public class ProgramCardItem extends Item {
    public ProgramCardItem(Properties p) { super(p); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack s = player.getItemInHand(hand);
        if (level.isClientSide) Cnc.OPEN_CARD_EDITOR.accept(hand, s);
        return InteractionResultHolder.sidedSuccess(s, level.isClientSide);
    }

    @Override
    public Component getName(ItemStack s) {
        ProgramData d = s.get(Cnc.PROGRAM.get());
        if (d == null || d.name().isBlank()) return super.getName(s);
        return Component.literal("Program: " + d.name());
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        ProgramData d = s.get(Cnc.PROGRAM.get());
        if (d == null || d.text().isBlank()) t.add(Component.literal("Blank. Right-click to write a G-code program.").withStyle(ChatFormatting.GRAY));
        else {
            int lines = d.text().split("\r?\n").length;
            t.add(Component.literal((d.kind().isEmpty() ? "G-code" : d.kind().substring(0, 1) + d.kind().substring(1).toLowerCase()) + " program, " + lines + " lines").withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Right-click to edit. Put it in a desktop CNC machine to run it.").withStyle(ChatFormatting.DARK_GRAY));
        }
        t.add(Component.literal(Cnc.BANNER).withStyle(ChatFormatting.DARK_AQUA));
    }
}
