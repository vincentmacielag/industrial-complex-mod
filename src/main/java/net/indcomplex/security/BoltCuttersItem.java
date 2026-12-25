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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/** Hold right-click on a secured crate for 5 s to cut the lock. Raises the alarm when it opens. */
public class BoltCuttersItem extends Item {
    public BoltCuttersItem(Properties p) { super(p); }

    @Override public int getUseDuration(ItemStack s, LivingEntity e) { return SecConfig.cutTicks(); }
    @Override public UseAnim getUseAnimation(ItemStack s) { return UseAnim.BOW; }

    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Hold right-click on a secured crate to cut the lock.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Opening it sounds the alarm.").withStyle(ChatFormatting.RED));
    }

    @Override public InteractionResult useOn(UseOnContext c) {
        Player p = c.getPlayer();
        if (p == null) return InteractionResult.PASS;
        var st = c.getLevel().getBlockState(c.getClickedPos());
        if (!(st.getBlock() instanceof SecuredCrateBlock)) return InteractionResult.PASS;
        if (st.getValue(SecuredCrateBlock.OPEN)) {
            if (!c.getLevel().isClientSide) p.displayClientMessage(Component.literal("Already cut open."), true);
            return InteractionResult.CONSUME;
        }
        if (!SecConfig.heists()) {
            if (!c.getLevel().isClientSide) p.displayClientMessage(Component.literal("Heists are disabled on this server."), true);
            return InteractionResult.CONSUME;
        }
        p.startUsingItem(c.getHand());
        return InteractionResult.CONSUME;
    }

    private static BlockPos target(LivingEntity e) {
        if (!(e instanceof Player p)) return null;
        HitResult hr = p.pick(4.5, 0, false);
        if (hr instanceof BlockHitResult bh && hr.getType() == HitResult.Type.BLOCK) {
            var st = p.level().getBlockState(bh.getBlockPos());
            if (st.getBlock() instanceof SecuredCrateBlock && !st.getValue(SecuredCrateBlock.OPEN)) return bh.getBlockPos();
        }
        return null;
    }

    @Override public void onUseTick(Level level, LivingEntity e, ItemStack s, int remaining) {
        BlockPos t = target(e);
        if (t == null) { if (!level.isClientSide) e.stopUsingItem(); return; }
        int used = getUseDuration(s, e) - remaining;
        if (used % 7 == 0) {
            level.playSound(null, t, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.9f, 0.7f + (used % 21) * 0.02f);
            if (level.isClientSide) for (int i = 0; i < 3; i++)
                level.addParticle(ParticleTypes.CRIT, t.getX() + 0.5, t.getY() + 0.75, t.getZ() + 0.5,
                        (level.random.nextDouble() - .5) * .4, .2, (level.random.nextDouble() - .5) * .4);
        }
    }

    @Override public ItemStack finishUsingItem(ItemStack s, Level level, LivingEntity e) {
        BlockPos t = target(e);
        if (t != null && !level.isClientSide && e instanceof net.minecraft.server.level.ServerPlayer sp) {
            SecuredCrateBlock.cutOpen((net.minecraft.server.level.ServerLevel) level, t, sp);
            s.hurtAndBreak(1, sp, EquipmentSlot.MAINHAND);
        }
        return s;
    }
}
