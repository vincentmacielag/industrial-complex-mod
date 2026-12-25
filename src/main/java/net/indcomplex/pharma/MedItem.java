/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

/** A medication: use it (hold right click) to take it. Has a cooldown. Street versions hit harder, then crash you later. */
public class MedItem extends Item {
    public final String id;
    final UseAnim anim; final int useTicks, cooldown; final boolean street;
    final Consumer<ServerPlayer> effect; final String[] lines;
    public MedItem(Properties p, String id, UseAnim anim, int useTicks, int cooldown, boolean street, Consumer<ServerPlayer> effect, String... lines) {
        super(p); this.id = id; this.anim = anim; this.useTicks = useTicks; this.cooldown = cooldown; this.street = street; this.effect = effect; this.lines = lines;
    }
    @Override public UseAnim getUseAnimation(ItemStack s) { return anim; }
    @Override public int getUseDuration(ItemStack s, LivingEntity e) { return useTicks; }
    @Override public InteractionResultHolder<ItemStack> use(Level lv, Player pl, InteractionHand h) {
        if (pl.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(pl.getItemInHand(h));
        return ItemUtils.startUsingInstantly(lv, pl, h);
    }
    @Override public ItemStack finishUsingItem(ItemStack s, Level lv, LivingEntity e) {
        if (!lv.isClientSide && e instanceof ServerPlayer sp) {
            effect.accept(sp);
            lv.playSound(null, sp.blockPosition(), anim == UseAnim.BOW ? SoundEvents.BOTTLE_FILL : SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.8f, anim == UseAnim.BOW ? 1.4f : 1.0f);
            sp.getCooldowns().addCooldown(this, cooldown);
            if (street) sp.displayClientMessage(Component.literal("It hits hard. You will pay for it later.").withStyle(ChatFormatting.DARK_RED), true);
        }
        if (e instanceof Player p && p.getAbilities().instabuild) return s;
        s.shrink(1);
        return s;
    }
    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag f) {
        for (String l : lines) tip.add(Component.literal(l).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Cooldown " + (cooldown / 20) + " s").withStyle(ChatFormatting.DARK_GRAY));
        if (street) {
            tip.add(Component.literal("STREET GRADE: illegal. Side effects, then a crash.").withStyle(ChatFormatting.RED));
            tip.add(Component.literal("Sold only by syndicate dealers at drug labs.").withStyle(ChatFormatting.DARK_GRAY));
        } else if (s.get(net.indcomplex.machine.Machines.GRADE.get()) != null) {
            tip.add(Component.literal("Made in a clean room: counts for medicine orders.").withStyle(ChatFormatting.AQUA));
        } else tip.add(Component.literal("Sold at pharmacies.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
