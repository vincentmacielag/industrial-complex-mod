/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.garrison;

import net.indcomplex.compound.Compounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Where hired staff report in and come back after being killed. Right-click: the force screen. */
public class BarracksBlock extends Block {
    public BarracksBlock(Properties p) { super(p); }

    @Override public void setPlacedBy(Level l, BlockPos p, BlockState st, LivingEntity by, ItemStack stack) {
        if (l instanceof ServerLevel sl && by instanceof ServerPlayer pl) claim(sl, p, pl);
    }
    /** Register this barracks to the player if it stands on their deed (also covers barracks put up by builders). */
    static boolean claim(ServerLevel sl, BlockPos p, ServerPlayer pl) {
        if (!(GuardSites.on() ? GuardSites.owns(sl, p, pl.getUUID()) : Compounds.ownTerritory(sl, p, pl.getUUID()))) {
            pl.sendSystemMessage(Component.literal("[Garrison] A Barracks only works on land you own or share."));
            return false;
        }
        GarrisonData.get(sl).addBarracks(pl.getUUID(), p);
        return true;
    }
    @Override protected InteractionResult useWithoutItem(BlockState st, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l instanceof ServerLevel sl && pl instanceof ServerPlayer sp) {
            GarrisonData d = GarrisonData.get(sl);
            boolean mine = d.barracks.getOrDefault(sp.getUUID(), java.util.Set.of()).contains(p.asLong());
            if (mine || claim(sl, p, sp)) GarrisonNet.sendForce(sp, true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override protected void onRemove(BlockState st, Level l, BlockPos p, BlockState now, boolean moved) {
        if (l instanceof ServerLevel sl && !st.is(now.getBlock())) GarrisonData.get(sl).removeBarracks(p);
        super.onRemove(st, l, p, now, moved);
    }
}
