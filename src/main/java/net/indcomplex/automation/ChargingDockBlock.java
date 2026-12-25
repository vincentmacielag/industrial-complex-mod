/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/** Floor charging pad with a back post. Robots drive onto it to recharge. */
public class ChargingDockBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty CHARGING = BooleanProperty.create("charging");
    private static final VoxelShape PLATE = Block.box(0, 0, 0, 16, 2, 16);

    public ChargingDockBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CHARGING, false));
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ChargingDockBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, CHARGING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        // low plate plus the back post (post is on the side opposite to FACING)
        Direction back = s.getValue(FACING).getOpposite();
        double x0 = 4, x1 = 12, z0 = 4, z1 = 12;
        if (back.getAxis() == Direction.Axis.X) { x0 = back.getStepX() > 0 ? 12 : 0; x1 = x0 + 4; } else { z0 = back.getStepZ() > 0 ? 12 : 0; z1 = z0 + 4; }
        return Shapes.or(PLATE, Block.box(x0, 2, z0, x1, 16, z1));
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return PLATE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DockBE(pos, state); }
    @Override public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(net.minecraft.world.level.Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> t) {
        return level.isClientSide ? null : createTickerHelper(t, Automation.DOCK_BE.get(), DockBE::serverTick);
    }
}
