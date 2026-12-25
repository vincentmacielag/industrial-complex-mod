/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.indcomplex.armor.Armor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Fast on stone and soil while charged; charges itself from a Power Cell in the inventory. No attack bonus, never wears. */
public class DrillItem extends PickaxeItem {
    public static final int BUFFER = 1500, COST = 5;

    public DrillItem(Properties p) { super(Tiers.IRON, p); }

    static int charge(ItemStack s) { return s.getOrDefault(Armor.ENERGY.get(), 0); }

    @Override public boolean isBarVisible(ItemStack s) { return true; }
    @Override public int getBarWidth(ItemStack s) { return Math.round(13f * charge(s) / BUFFER); }
    @Override public int getBarColor(ItemStack s) { return Mth.hsvToRgb(0.1f + 0.35f * charge(s) / BUFFER, 0.9f, 1f); }

    @Override
    public float getDestroySpeed(ItemStack s, BlockState state) {
        boolean bites = state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
        return bites && charge(s) >= COST ? 11f : 1f;
    }

    @Override
    public void inventoryTick(ItemStack s, Level level, Entity e, int slot, boolean sel) {
        if (level.isClientSide || !(e instanceof Player p) || e.tickCount % 10 != 0 || charge(s) >= BUFFER / 2) return;
        for (ItemStack c : p.getInventory().items) {
            if (!c.is(Armor.POWER_CELL.get()) || Armor.energy(c) <= 0) continue;
            int take = Math.min(Armor.energy(c), BUFFER - charge(s));
            Armor.setEnergy(c, Armor.energy(c) - take);
            s.set(Armor.ENERGY.get(), charge(s) + take);
            return;
        }
    }

    @Override
    public boolean mineBlock(ItemStack s, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (level.isClientSide || state.getDestroySpeed(level, pos) == 0f || charge(s) < COST) return true;
        s.set(Armor.ENERGY.get(), charge(s) - COST);
        level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.35f, 1.8f);
        return true;
    }

    @Override public void postHurtEnemy(ItemStack s, LivingEntity target, LivingEntity attacker) {}

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Charge " + charge(s) + " / " + BUFFER + ". Fills from a Power Cell you carry."));
    }
}
