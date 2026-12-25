/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Things that stand at the places on the Moon, and the two a player sets down (survey station, sample rocket). The right-click goes to Explore. */
public final class RelicBlock extends Block {
    public enum Kind { LANDER, PROBE, FLAG, CRATE, BEACON, TERMINAL, DRILL, MAST, DEBRIS, POD, STATION, ROCKET, LOG }
    final Kind kind;
    private final VoxelShape shape, solid;

    RelicBlock(Properties p, Kind kind, VoxelShape shape, VoxelShape solid) { super(p); this.kind = kind; this.shape = shape; this.solid = solid; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shape; }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return solid; }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) Explore.touch(p, pos, kind);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        // the camera and the scanner work through whatever they are pointed at
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof FieldTools.Camera || stack.getItem() instanceof FieldTools.Scanner)
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer p) Explore.touch(p, pos, kind);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState s, LivingEntity by, ItemStack stack) {
        if (kind == Kind.STATION && by instanceof ServerPlayer p) Explore.stationSet(p, pos);
    }
    @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!next.is(this) && kind == Kind.STATION && level instanceof ServerLevel lv) Explore.stationGone(lv, pos);
        super.onRemove(s, level, pos, next, moved);
    }
}
