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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Sweeping camera. Raises the alarm when it sees a drawn gun or a heist tool within 10 blocks of a guarded zone. */
public class SecurityCameraBlock extends BaseEntityBlock {
    public static final MapCodec<SecurityCameraBlock> CODEC = simpleCodec(SecurityCameraBlock::new);
    public static final BooleanProperty CEILING = BooleanProperty.create("ceiling");

    public SecurityCameraBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(CEILING, false)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING, CEILING); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction face = c.getClickedFace();
        BlockState s = defaultBlockState();
        if (face == Direction.DOWN) return s.setValue(CEILING, true).setValue(HorizontalDirectionalBlock.FACING, c.getHorizontalDirection().getOpposite());
        if (face.getAxis().isHorizontal()) return s.setValue(HorizontalDirectionalBlock.FACING, face);
        return s.setValue(HorizontalDirectionalBlock.FACING, c.getHorizontalDirection().getOpposite());
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        if (s.getValue(CEILING)) return Block.box(4, 8, 4, 12, 16, 12);
        return switch (s.getValue(HorizontalDirectionalBlock.FACING)) {
            case NORTH -> Block.box(5, 5, 4, 11, 12, 16);
            case SOUTH -> Block.box(5, 5, 0, 11, 12, 12);
            case WEST -> Block.box(4, 5, 5, 16, 12, 11);
            default -> Block.box(0, 5, 5, 12, 12, 11);
        };
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.empty(); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new SecurityCameraBlockEntity(p, s); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return createTickerHelper(t, SecBlocks.CAMERA_BE.get(), SecurityCameraBlockEntity::tick);
    }
}
