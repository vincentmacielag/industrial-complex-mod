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
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Big round bank vault door (3x3 cells, controller = bottom centre, front faces FACING).
 * A thermal drill cracks it in 90 s. Placing the controller fills the other 8 cells automatically.
 */
public class VaultDoorBlock extends BaseEntityBlock {
    public static final MapCodec<VaultDoorBlock> CODEC = simpleCodec(VaultDoorBlock::new);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    public VaultDoorBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(OPEN, false)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING, OPEN); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new VaultDoorBlockEntity(p, s); }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return false; }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return createTickerHelper(t, SecBlocks.VAULT_DOOR_BE.get(), VaultDoorBlockEntity::tick);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(OPEN) ? VaultShapes.open(s.getValue(HorizontalDirectionalBlock.FACING), 1, 0) : Shapes.block();
    }

    public static boolean cellsFree(Level l, BlockPos pos, Direction facing) {
        Direction side = facing.getCounterClockWise();
        for (int i = 0; i < 3; i++) for (int r = 0; r < 3; r++) {
            if (i == 1 && r == 0) continue;
            BlockPos c = pos.relative(side, i - 1).above(r);
            if (!l.getBlockState(c).canBeReplaced()) return false;
        }
        return true;
    }

    @Override protected void onPlace(BlockState s, Level l, BlockPos pos, BlockState old, boolean moved) {
        if (l.isClientSide || old.is(this)) return;
        Direction f = s.getValue(HorizontalDirectionalBlock.FACING), side = f.getCounterClockWise();
        for (int i = 0; i < 3; i++) for (int r = 0; r < 3; r++) {
            if (i == 1 && r == 0) continue;
            BlockPos c = pos.relative(side, i - 1).above(r);
            l.setBlock(c, SecBlocks.VAULT_FRAME.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f)
                    .setValue(VaultFrameBlock.COL, i).setValue(VaultFrameBlock.ROW, r), 3);
        }
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState n, boolean moved) {
        if (!s.is(n.getBlock()) && !l.isClientSide) {
            Direction side = s.getValue(HorizontalDirectionalBlock.FACING).getCounterClockWise();
            for (int i = 0; i < 3; i++) for (int r = 0; r < 3; r++) {
                if (i == 1 && r == 0) continue;
                BlockPos c = pos.relative(side, i - 1).above(r);
                if (l.getBlockState(c).getBlock() instanceof VaultFrameBlock) l.removeBlock(c, false);
            }
        }
        super.onRemove(s, l, pos, n, moved);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        if (!(stack.getItem() instanceof ThermalDrillItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        if (l.getBlockEntity(p) instanceof VaultDoorBlockEntity be && pl instanceof ServerPlayer sp) be.attachDrill(sp, stack);
        return ItemInteractionResult.CONSUME;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (l.getBlockEntity(p) instanceof VaultDoorBlockEntity be && pl instanceof ServerPlayer sp) be.interact(sp);
        return InteractionResult.CONSUME;
    }
}
