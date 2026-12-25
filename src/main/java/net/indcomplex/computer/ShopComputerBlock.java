/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.computer;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

public class ShopComputerBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<ShopComputerBlock> CODEC = simpleCodec(ShopComputerBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    static {
        // boxes as in the model, which faces north: desk top, legs, tower, monitor, keyboard
        double[][] north = {{0.5, 8, 2, 15.5, 9.5, 15}, {1, 0, 3, 2.5, 8, 14.5}, {13.5, 0, 3, 15, 8, 14.5}, {9.5, 0, 6, 12.5, 7, 13},
                {2, 9.5, 10, 14, 17, 13}, {3, 9.5, 3.5, 10.5, 10.25, 7.25}};
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = Shapes.empty();
            int turns = ((int) d.toYRot() + 180) % 360 / 90;   // quarter turns clockwise from north
            for (double[] b : north) {
                double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
                for (int i = 0; i < turns; i++) {
                    double a0 = 16 - z1, a1 = 16 - z0, c0 = x0, c1 = x1;
                    x0 = a0; x1 = a1; z0 = c0; z1 = c1;
                }
                s = Shapes.or(s, Block.box(x0, b[1], z0, x1, b[4], z1));
            }
            SHAPES.put(d, s.optimize());
        }
    }

    public ShopComputerBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPES.get(s.getValue(FACING)); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShopComputerBE(pos, state); }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel sl && placer instanceof Player p && level.getBlockEntity(pos) instanceof ShopComputerBE be) {
            be.owner = p.getUUID();
            be.setChanged();
            Computers.add(sl, pos);
        }
    }

    @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level instanceof ServerLevel sl) Computers.remove(sl, pos);
        super.onRemove(s, level, pos, now, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (!level.isClientSide && pl instanceof ServerPlayer sp) ComputerServer.open(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
