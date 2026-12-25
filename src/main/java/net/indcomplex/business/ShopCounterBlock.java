/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Shop counter with a name board and OPEN/CLOSED sign. Right-click: customers buy, the owner/business members manage the shelves. */
public class ShopCounterBlock extends BaseEntityBlock {
    public static final MapCodec<ShopCounterBlock> CODEC = simpleCodec(ShopCounterBlock::new);
    private static final VoxelShape NS = Shapes.box(0, 0, 0.0625, 1, 0.94, 0.9375), EW = Shapes.box(0.0625, 0, 0, 0.9375, 0.94, 1);

    public ShopCounterBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState st) { return new ShopCounterBE(pos, st); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(HorizontalDirectionalBlock.FACING).getAxis() == Direction.Axis.X ? EW : NS;
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level lvl, BlockState st, BlockEntityType<T> t) {
        return lvl.isClientSide ? null : createTickerHelper(t, Business.COUNTER_BE.get(), ShopCounterBE::serverTick);
    }

    /** The placer becomes the owner; if they are paying as their business, the business owns the counter. */
    @Override public void setPlacedBy(Level lvl, BlockPos pos, BlockState st, LivingEntity by, ItemStack stack) {
        if (lvl.isClientSide || !(by instanceof ServerPlayer p) || !(lvl.getBlockEntity(pos) instanceof ShopCounterBE be)) return;
        be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName();
        var b = Business.active(p);
        be.bizId = b == null ? "" : b.id;
        be.refreshSign();
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(b == null ? "Shop counter placed. Right-click it to stock items and set prices." : "Shop counter placed for " + b.name + ". Right-click it to stock items and set prices."), false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof ShopCounterBE be) BizNet.openShop(sp, be);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack s, BlockState st, Level lvl, BlockPos pos, Player p, net.minecraft.world.InteractionHand h, BlockHitResult hit) {
        if (!lvl.isClientSide && p instanceof ServerPlayer sp && lvl.getBlockEntity(pos) instanceof ShopCounterBE be) BizNet.openShop(sp, be);
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(lvl.isClientSide);
    }

    @Override protected void onRemove(BlockState st, Level lvl, BlockPos pos, BlockState now, boolean moved) {
        if (!st.is(now.getBlock()) && lvl instanceof net.minecraft.server.level.ServerLevel sl && sl.dimension() == Level.OVERWORLD)
            net.indcomplex.hq.my.PlaceBook.get(sl.getServer()).gone(pos.asLong());
        super.onRemove(st, lvl, pos, now, moved);
    }
}
