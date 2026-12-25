/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;

/** A single panel, for doors of other sizes. Next to a door of the same style it joins it (same facing and lift). */
public class DoorPanelItem extends BlockItem {
    public DoorPanelItem(Block b, Properties p) { super(b, p); }

    @Override protected BlockState getPlacementState(BlockPlaceContext ctx) {
        BlockState def = getBlock().defaultBlockState().setValue(DoorPanelBlock.FACING, ctx.getHorizontalDirection().getOpposite());
        BlockPos pos = ctx.getClickedPos();
        for (Direction d : Direction.values()) {
            BlockState n = ctx.getLevel().getBlockState(pos.relative(d));
            if (n.getBlock() != getBlock()) continue;
            Direction f = n.getValue(DoorPanelBlock.FACING);
            if (d.getAxis() == f.getAxis()) continue;   // in front of or behind: not the same plane
            def = def.setValue(DoorPanelBlock.FACING, f).setValue(DoorPanelBlock.LIFT, n.getValue(DoorPanelBlock.LIFT));
            break;
        }
        return def;
    }

    @Override protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, net.minecraft.world.entity.player.Player player, ItemStack stack, BlockState state) {
        if (player != null && level instanceof ServerLevel sl) DoorData.get(sl).setOwner(pos, player.getUUID());
        return false;
    }
}
