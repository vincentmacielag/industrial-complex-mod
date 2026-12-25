/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** The record board. It is also the handle of its track: the timing wrench starts here. */
public class TimingBoardBlock extends BaseEntityBlock {
    public static final MapCodec<TimingBoardBlock> CODEC = simpleCodec(TimingBoardBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);

    public TimingBoardBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Nullable @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TimingBoardBlockEntity(pos, state); }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (!(level instanceof ServerLevel sl) || !(by instanceof Player p)) return;
        TrackData data = TrackData.get(sl.getServer());
        TrackData.Track t = data.make(sl, pos);
        if (t.owner != null && !t.owner.equals(p.getUUID())) {   // someone else's old track stood here: start a new one
            data.forget(TrackData.key(sl, pos));
            t = data.make(sl, pos);
        }
        t.owner = p.getUUID();
        t.active = true;
        data.changedLayout();
        TimingBoardBlockEntity.refresh(sl.getServer(), t);
    }

    @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState n, boolean moving) {
        if (!s.is(n.getBlock()) && level instanceof ServerLevel sl) {
            TrackData data = TrackData.get(sl.getServer());
            TrackData.Track t = data.track(TrackData.key(sl, pos));
            if (t != null) { t.active = false; data.changedLayout(); }
        }
        super.onRemove(s, level, pos, n, moving);
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (level instanceof ServerLevel sl && pl instanceof ServerPlayer p) {
            if (!Karts.on()) { p.displayClientMessage(Component.literal(Karts.OFF), true); return InteractionResult.CONSUME; }
            TrackData.Track t = TrackData.get(sl.getServer()).track(TrackData.key(sl, pos));
            for (String line : TimingBoardBlockEntity.lines(t, TrackData.TOP)) p.sendSystemMessage(Component.literal(line));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
