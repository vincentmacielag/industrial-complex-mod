/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A satellite on its transport stand, two cells high. The lower cell holds the item it was, so nothing about it is lost. */
public class SatelliteBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    private static final VoxelShape LOWER = Block.box(1, 0, 1, 15, 16, 15), UPPER = Block.box(1, 0, 1, 15, 12, 15);

    public SatelliteBlock(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(SatelliteBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, HALF); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }   // drawn by SatelliteRenderer
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return s.getValue(HALF) == DoubleBlockHalf.LOWER ? new SatelliteBlockEntity(p, s) : null; }

    /** The lower cell of the satellite at pos (pos itself if there is none). */
    public static BlockPos base(BlockGetter l, BlockPos pos) {
        BlockState s = l.getBlockState(pos);
        return s.getBlock() instanceof SatelliteBlock && s.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }
    /** Room for both halves? */
    public static boolean room(LevelReader l, BlockPos pos) {
        return pos.getY() < l.getMaxBuildHeight() - 1 && l.getBlockState(pos).canBeReplaced() && l.getBlockState(pos.above()).canBeReplaced();
    }
    /** Sets a carried one down with what it held. False: no room, nothing was changed. */
    public static boolean setDown(Level l, BlockPos pos, BlockState st, CompoundTag tag) {
        if (!room(l, pos)) return false;
        BlockState low = st.setValue(HALF, DoubleBlockHalf.LOWER);
        l.setBlock(pos, low, 3);
        if (tag != null && l.getBlockEntity(pos) instanceof SatelliteBlockEntity be) be.loadWithComponents(tag, l.registryAccess());
        l.setBlock(pos.above(), low.setValue(HALF, DoubleBlockHalf.UPPER), 3);
        return true;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockPos p = c.getClickedPos();
        if (p.getY() >= c.getLevel().getMaxBuildHeight() - 1 || !c.getLevel().getBlockState(p.above()).canBeReplaced(c)
                || c.getPlayer() != null && !Hooks.canBuild.can(c.getPlayer(), p.above())) return null;
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, LivingEntity who, ItemStack stack) {
        if (l.getBlockEntity(p) instanceof SatelliteBlockEntity be) be.set(stack.copyWithCount(1));
        l.setBlock(p.above(), s.setValue(HALF, DoubleBlockHalf.UPPER), 3);
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        DoubleBlockHalf h = s.getValue(HALF);
        if (d == (h == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN) && !(n.is(this) && n.getValue(HALF) != h)) return Blocks.AIR.defaultBlockState();
        return s;
    }
    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player who) {
        if (!l.isClientSide && who.isCreative() && l.getBlockEntity(base(l, p)) instanceof SatelliteBlockEntity be) be.clearContent();   // creative: nothing drops
        return super.playerWillDestroy(l, p, s, who);
    }
    /** Broken, blown up or built over: the satellite drops as the item it was. */
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState to, boolean moved) {
        if (!s.is(to.getBlock()) && !l.isClientSide && l.getBlockEntity(p) instanceof SatelliteBlockEntity be) {
            ItemStack it = be.take();
            if (!it.isEmpty()) popResource(l, p, it);
        }
        super.onRemove(s, l, p, to, moved);
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        BlockPos low = base(l, pos);
        if (!p.isSecondaryUseActive()) {
            p.displayClientMessage(getName().append(". Sneak and right-click with an empty hand to pick it up."), true);
            return InteractionResult.CONSUME;
        }
        if (!(p instanceof ServerPlayer sp) || !(l.getBlockEntity(low) instanceof SatelliteBlockEntity be)) return InteractionResult.PASS;
        if (!p.mayBuild() || !Hooks.canBuild.can(p, low)) { p.displayClientMessage(Component.literal("You cannot take things on this land."), true); return InteractionResult.CONSUME; }
        ItemStack it = be.take();
        l.removeBlock(low, false);
        if (!it.isEmpty()) Bank.give(sp, it);
        l.playSound(null, low, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.8f, 0.6f);
        return InteractionResult.CONSUME;
    }
    @Override public ItemStack getCloneItemStack(BlockState s, HitResult t, LevelReader l, BlockPos p, Player who) {
        return l.getBlockEntity(base(l, p)) instanceof SatelliteBlockEntity be ? be.shown() : new ItemStack(this);
    }
}
