/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fortify;

import net.indcomplex.defense.Defense;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** A packed mounted weapon. Right-click the ground to set it up. */
public class EmplacementItem extends Item {
    private final Gun gun;
    public EmplacementItem(Gun gun, Properties p) { super(p.stacksTo(1)); this.gun = gun; }

    @Override public InteractionResult useOn(UseOnContext c) {
        if (!(c.getLevel() instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (c.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
        Emplaced e = Fortify.create(gun, sl);
        e.moveTo(Vec3.atBottomCenterOf(c.getClickedPos().above()), c.getRotation(), 0);
        if (!sl.noCollision(e.getBoundingBox()) || !sl.getEntitiesOfClass(Emplaced.class, e.getBoundingBox()).isEmpty()) return InteractionResult.FAIL;
        Integer n = c.getItemInHand().get(Defense.MAG.get());
        e.place(c.getPlayer() == null ? null : c.getPlayer().getUUID(), n == null ? 0 : n);
        sl.addFreshEntity(e);
        if (c.getPlayer() == null || !c.getPlayer().isCreative()) c.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        Integer n = s.get(Defense.MAG.get());
        tip.add(Component.literal(gun.title + ". Rounds loaded: " + (n == null ? 0 : n) + " / " + gun.max).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click the ground to set up. Right-click it to man it.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Sneak + right-click: ammo screen. Guards can crew it.").withStyle(ChatFormatting.DARK_GRAY));
        if (gun == Gun.TOW) tip.add(Component.literal("The missile follows where you look.").withStyle(ChatFormatting.DARK_GRAY));
        if (gun == Gun.SPIKE) tip.add(Component.literal("Fires on its own at enemy ground vehicles (auto).").withStyle(ChatFormatting.DARK_GRAY));
    }
}
