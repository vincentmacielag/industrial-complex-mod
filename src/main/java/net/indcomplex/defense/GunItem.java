/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.arsenal.Attach;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** A firearm. LEFT-click fires (handled by the arsenal client + Fire packet), hold RIGHT-click to aim, R reloads. */
public class GunItem extends Item {
    public final GunType gun;
    public GunItem(GunType gun, Properties p) { super(p.stacksTo(1)); this.gun = gun; }

    public static int mag(ItemStack s) { Integer m = s.get(Defense.MAG.get()); return m == null ? 0 : m; }
    /** Magazine capacity of this stack (extended magazine = +50%). */
    public static int capacity(ItemStack s) {
        if (!(s.getItem() instanceof GunItem gi)) return 0;
        return Attach.of(s).extMag() ? Math.round(gi.gun.mag * 1.5f) : gi.gun.mag;
    }

    /** Right-click is the aim key; nothing happens server side. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.fail(player.getItemInHand(hand));
    }

    /** Guns never break blocks / hit with left click. */
    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    /** Changing the magazine count or attachments must not replay the equip animation. */
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override public boolean isBarVisible(ItemStack s) { return true; }
    @Override public int getBarWidth(ItemStack s) { return Math.min(13, Math.round(13f * mag(s) / Math.max(1, capacity(s)))); }
    @Override public int getBarColor(ItemStack s) { return mag(s) == 0 ? 0xFF4040 : 0xE8C040; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Magazine " + mag(stack) + " / " + capacity(stack) + "   ammo: " + gun.ammo().getDescription().getString()).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal(String.format("Damage %.0f%s, %s", gun.damage, gun.pellets > 1 ? " x" + gun.pellets : "", gun.auto ? "full auto (hold)" : gun.boltAction() ? "bolt action" : gun.pump() ? "pump action" : "semi-auto"))
                .withStyle(ChatFormatting.DARK_GRAY));
        Attach a = Attach.of(stack);
        StringBuilder sb = new StringBuilder();
        for (String s : new String[]{a.optic(), a.muzzle(), a.under()}) if (!s.isEmpty()) sb.append(sb.length() > 0 ? ", " : "").append(nice(s));
        if (a.extMag()) sb.append(sb.length() > 0 ? ", " : "").append("Extended mag");
        if (sb.length() > 0) tip.add(Component.literal("Fitted: " + sb).withStyle(ChatFormatting.AQUA));
        if (!a.camo().equals("none")) tip.add(Component.literal("Camo: " + nice(a.camo())).withStyle(ChatFormatting.GREEN));
        tip.add(Component.literal("Left-click fire, hold right-click aim, R reload. Fit attachments at a Gunsmith Bench.").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static String nice(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }
}
