/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Single-shot RPG. LEFT-click fires one rpg_rocket from the inventory; 3 s reload; hold right-click to aim. */
public class RpgLauncherItem extends Item {
    public static final int RELOAD = 60;
    public RpgLauncherItem(Properties p) { super(p.stacksTo(1)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.fail(player.getItemInHand(hand));
    }
    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }
    @Override public boolean shouldCauseReequipAnimation(ItemStack o, ItemStack n, boolean slotChanged) { return slotChanged || o.getItem() != n.getItem(); }

    /** Called by the arsenal Fire packet. */
    public boolean fire(ServerPlayer sp, ItemStack st) {
        Level level = sp.level();
        if (sp.getCooldowns().isOnCooldown(this)) return false;
        ItemStack ammo = ItemStack.EMPTY;
        for (ItemStack s : sp.getInventory().items) if (s.is(DefItems.RPG_ROCKET.get())) { ammo = s; break; }
        if (ammo.isEmpty() && !sp.isCreative()) { sp.displayClientMessage(Component.literal("No RPG rockets."), true); return false; }
        if (!sp.isCreative()) ammo.shrink(1);
        Vec3 look = sp.getLookAngle();
        Vec3 from = sp.getEyePosition().add(look.scale(1.1)).add(look.cross(new Vec3(0, 1, 0)).normalize().scale(0.25)).add(0, -0.25, 0);
        RpgRocketEntity r = new RpgRocketEntity(Defense.RPG_ROCKET.get(), level);
        r.launch(from, look, sp.getUUID());
        level.addFreshEntity(r);
        level.playSound(null, sp.blockPosition(), ModSounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS, 2.5f, 1.4f);
        sp.getCooldowns().addCooldown(this, RELOAD);
        PacketDistributor.sendToPlayer(sp, new ArsNet.Shot(-1, 9f, 0f, false));
        PacketDistributor.sendToPlayer(sp, new ArsNet.ReloadFx(RELOAD));
        return true;
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Left-click fire, hold right-click aim. Uses rpg_rocket from your inventory. 3 s reload.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Blast damages blocks unless protected or disabled in config.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
