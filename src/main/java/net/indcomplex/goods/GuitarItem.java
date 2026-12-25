/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Right-click strums the next chord of a four chord round; everyone nearby hears it. Crouch for the minor round. */
public class GuitarItem extends Item {
    private static final int[][] MAJOR = {{1, 5, 8}, {8, 12, 15}, {10, 13, 17}, {6, 10, 13}};
    private static final int[][] MINOR = {{3, 6, 10}, {11, 15, 18}, {6, 10, 13}, {13, 17, 20}};

    public GuitarItem(Properties p) { super(p.stacksTo(1)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack s = p.getItemInHand(hand);
        if (level instanceof ServerLevel sl) {
            int beat = (int) (level.getGameTime() / 20 % 4);
            for (int n : (p.isShiftKeyDown() ? MINOR : MAJOR)[beat])
                sl.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_GUITAR.value(), SoundSource.RECORDS, 1.2f, (float) Math.pow(2, (n - 12) / 12.0));
            sl.sendParticles(ParticleTypes.NOTE, p.getX(), p.getY() + 2.1, p.getZ(), 3, 0.4, 0.1, 0.4, 1);
            p.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(s, level.isClientSide);
    }
}
