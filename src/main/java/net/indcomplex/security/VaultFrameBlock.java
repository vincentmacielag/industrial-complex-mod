/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One of the 8 invisible cells around the vault door's controller. Forwards clicks. */
public class VaultFrameBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<VaultFrameBlock> CODEC = simpleCodec(VaultFrameBlock::new);
    public static final IntegerProperty COL = IntegerProperty.create("col", 0, 2), ROW = IntegerProperty.create("row", 0, 2);

    public VaultFrameBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COL, 0).setValue(ROW, 0));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, COL, ROW); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return false; }

    public static BlockPos controller(BlockState s, BlockPos pos) {
        Direction side = s.getValue(FACING).getCounterClockWise();
        return pos.relative(side, -(s.getValue(COL) - 1)).below(s.getValue(ROW));
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        BlockState ctl = l.getBlockState(controller(s, p));
        if (ctl.getBlock() instanceof VaultDoorBlock && ctl.getValue(VaultDoorBlock.OPEN))
            return VaultShapes.open(s.getValue(FACING), s.getValue(COL), s.getValue(ROW));
        return Shapes.block();
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack st, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        BlockPos c = controller(s, p);
        BlockState cs = l.getBlockState(c);
        if (!(cs.getBlock() instanceof VaultDoorBlock)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        return cs.useItemOn(st, l, pl, h, hit.withPosition(c));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        BlockPos c = controller(s, p);
        BlockState cs = l.getBlockState(c);
        if (!(cs.getBlock() instanceof VaultDoorBlock)) return InteractionResult.PASS;
        return cs.useWithoutItem(l, pl, hit.withPosition(c));
    }

    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player pl) {
        BlockPos c = controller(s, p);
        if (!l.isClientSide && l.getBlockState(c).getBlock() instanceof VaultDoorBlock) l.destroyBlock(c, false);
        return super.playerWillDestroy(l, p, s, pl);
    }
    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos p, BlockState s) { return new ItemStack(SecBlocks.VAULT_DOOR.get()); }
}
