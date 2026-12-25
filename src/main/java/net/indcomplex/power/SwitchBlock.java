/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Wall switch: flips every light within 12 blocks (no wires). */
public class SwitchBlock extends Block {
    public static final BooleanProperty ON = BooleanProperty.create("on");
    public static final int RADIUS = 12;
    private static final VoxelShape[] S = new VoxelShape[4];
    static {
        for (int i = 0; i < 4; i++) S[i] = Orient.shape(new double[]{5, 14, 3, 11, 16, 13}, Direction.from2DDataValue(i), false);
    }
    public SwitchBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(ON, true));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING, ON); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction f = c.getClickedFace();
        if (f.getAxis() == Direction.Axis.Y) return null;
        BlockState s = defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f);
        return s.canSurvive(c.getLevel(), c.getClickedPos()) ? s : null;
    }
    @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) {
        Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
        BlockPos n = p.relative(f.getOpposite());
        return l.getBlockState(n).isFaceSturdy(l, n, f);
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        if (d == s.getValue(HorizontalDirectionalBlock.FACING).getOpposite() && !s.canSurvive(l, p)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(s, d, n, l, p, np);
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return S[s.getValue(HorizontalDirectionalBlock.FACING).get2DDataValue()]; }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return Shapes.empty(); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l instanceof ServerLevel sl) {
            boolean on = !s.getValue(ON);
            sl.setBlock(p, s.setValue(ON, on), 3);
            sl.playSound(null, p, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6f, on ? 1.2f : 0.9f);
            int n = 0;
            for (long k : LightData.get(sl).snapshot()) {
                BlockPos q = BlockPos.of(k);
                if (q.distSqr(p) > RADIUS * RADIUS) continue;
                BlockState ls = sl.getBlockState(q);
                if (ls.getBlock() instanceof LightBlock) { sl.setBlock(q, ls.setValue(LightBlock.OFF, !on), 3); PowerGrid.evalLight(sl, q); n++; }
            }
            pl.displayClientMessage(Component.literal(n == 0 ? "No lights within " + RADIUS + " blocks of this switch." : "Switch " + (on ? "ON" : "OFF") + ": " + n + " light" + (n > 1 ? "s" : "")), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
