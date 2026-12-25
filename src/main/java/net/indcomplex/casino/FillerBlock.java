/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Invisible collision/click cell of a multi-block casino game. Forwards use and removal to its controller. */
public class FillerBlock extends Block {
    public static final BooleanProperty TALL = BooleanProperty.create("tall");
    public FillerBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(TALL, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(TALL); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(TALL) ? Block.box(0, 0, 0, 16, 16, 16) : Block.box(0, 0, 0, 16, 14, 16);
    }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    /** Controller cell whose footprint contains `pos` (or null). */
    public static BlockPos controller(Level level, BlockPos pos) {
        for (int dy = 0; dy >= -1; dy--) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos p = pos.offset(dx, dy, dz);
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof GameBlock gb && gb.kind.cells(p, st.getValue(GameBlock.FACING)).contains(pos)) return p;
        }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        BlockPos c = controller(level, pos);
        if (c == null) return InteractionResult.PASS;
        if (!level.isClientSide && pl instanceof ServerPlayer sp && level.getBlockEntity(c) instanceof GameBE be) be.interact(sp);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState st, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!st.is(newState.getBlock()) && !level.isClientSide) {
            BlockPos c = controller(level, pos);
            if (c != null) level.destroyBlock(c, true);
        }
        super.onRemove(st, level, pos, newState, moving);
    }
}
