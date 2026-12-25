/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Power armor chest piece: the Power Cell slots in here (use with the cell in the off-hand). */
public class ExoChestItem extends BallisticArmorItem {
    public ExoChestItem(Holder<ArmorMaterial> mat, Properties props) { super(mat, Type.CHESTPLATE, props, ArmorTier.EXO); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack self = player.getItemInHand(hand);
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (other.getItem() instanceof PowerCellItem && !player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                int cell = Armor.energy(other);
                int have = Armor.energy(self);
                int add = Math.min(cell, Armor.MAX_ENERGY - have);
                if (add > 0) {
                    Armor.setEnergy(self, have + add);
                    Armor.setEnergy(other, cell - add);
                    level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8f, 1.6f);
                    player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.cell_loaded", "Power cell connected: %s%%",
                            Math.round(100f * (have + add) / Armor.MAX_ENERGY)), true);
                } else player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.cell_empty", "Cell is empty / suit is full"), true);
            }
            return InteractionResultHolder.sidedSuccess(self, level.isClientSide);
        }
        if (player.isShiftKeyDown() && other.isEmpty() && Armor.energy(self) > 0) { // eject charge into a fresh cell
            if (!level.isClientSide) {
                ItemStack cell = new ItemStack(Armor.POWER_CELL.get());
                Armor.setEnergy(cell, Armor.energy(self));
                Armor.setEnergy(self, 0);
                if (!player.getInventory().add(cell)) player.drop(cell, false);
                level.playSound(null, player.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8f, 1.4f);
            }
            return InteractionResultHolder.sidedSuccess(self, level.isClientSide);
        }
        return super.use(level, player, hand);
    }
}
