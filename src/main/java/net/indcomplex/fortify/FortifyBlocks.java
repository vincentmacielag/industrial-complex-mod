/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fortify;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Low emplacement walls (chest high for a seated gunner). Sneak-use the item to lay the whole ring at once. */
public final class FortifyBlocks {
    private FortifyBlocks() {}

    public static class Wall extends Block {
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);
        public Wall(Properties p) { super(p); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return SHAPE; }
    }

    public static class WallItem extends BlockItem {
        public WallItem(Block b, Properties p) { super(b, p); }
        @Override public InteractionResult useOn(UseOnContext c) {
            if (c.getPlayer() == null || !c.getPlayer().isShiftKeyDown() || c.getClickedFace() != Direction.UP) return super.useOn(c);
            Level lv = c.getLevel();
            if (lv.isClientSide) return InteractionResult.SUCCESS;
            BlockPos mid = c.getClickedPos().above();
            Direction fwd = c.getHorizontalDirection(), side = fwd.getClockWise();
            // {forward, sideways}: front row, both sides, rear corners; the back centre stays open for the gunner
            for (int[] o : new int[][]{{1, -1}, {1, 0}, {1, 1}, {0, -1}, {0, 1}, {-1, -1}, {-1, 1}}) {
                if (c.getItemInHand().isEmpty()) break;
                BlockPos at = mid.relative(fwd, o[0]).relative(side, o[1]);
                if (!lv.getBlockState(at).canBeReplaced() || !lv.getBlockState(at.below()).isFaceSturdy(lv, at.below(), Direction.UP)
                        || !c.getPlayer().mayUseItemAt(at, Direction.UP, c.getItemInHand()) || !lv.mayInteract(c.getPlayer(), at)) continue;
                lv.setBlock(at, getBlock().defaultBlockState(), 3);
                if (!c.getPlayer().isCreative()) c.getItemInHand().shrink(1);
            }
            return InteractionResult.CONSUME;
        }
    }
}
