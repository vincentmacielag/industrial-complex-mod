/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.sentry.GunRoom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * 043 milbases: invisible solid filler cell of the full-size 5x5x4 Shore Battery.
 * Stores offset from core in block state (no block entity needed) and forwards clicks/breaks/clones to the core block.
 */
public final class ShoreBatteryPart extends Block {
    public static final IntegerProperty X = IntegerProperty.create("x", 0, 4);
    public static final IntegerProperty Y = IntegerProperty.create("y", 0, 3);
    public static final IntegerProperty Z = IntegerProperty.create("z", 0, 4);

    public ShoreBatteryPart(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(X, 2).setValue(Y, 0).setValue(Z, 2));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(X, Y, Z); }

    public static BlockState stateAt(BlockPos off) {
        return Factions.BATTERY_PART.get().defaultBlockState()
                .setValue(X, off.getX() + 2).setValue(Y, off.getY()).setValue(Z, off.getZ() + 2);
    }

    public static BlockPos core(BlockGetter l, BlockPos p, BlockState s) {
        BlockPos c = p.offset(2 - s.getValue(X), -s.getValue(Y), 2 - s.getValue(Z));
        BlockState m = l.getBlockState(c);
        return m.getBlock() instanceof ShoreBattery && m.getValue(ShoreBattery.BIG) ? c : null;
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return GunRoom.Form.FIVE.cell(s.getValue(X) - 2, s.getValue(Y), s.getValue(Z) - 2);
    }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder b) { return List.of(); }

    @Override protected float getDestroyProgress(BlockState s, Player p, BlockGetter l, BlockPos at) {
        BlockPos c = core(l, at, s);
        return c == null ? super.getDestroyProgress(s, p, l, at) : l.getBlockState(c).getDestroyProgress(p, l, c);
    }

    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos at, BlockState s) {
        BlockPos c = core(l, at, s);
        return c == null ? ItemStack.EMPTY : new ItemStack(Factions.BATTERY.get());
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos at, Player by, InteractionHand hand, BlockHitResult hit) {
        BlockPos c = core(l, at, s);
        return c == null ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                : l.getBlockState(c).useItemOn(stack, l, by, hand, hit.withPosition(c));
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos at, Player by, BlockHitResult hit) {
        BlockPos c = core(l, at, s);
        return c == null ? InteractionResult.PASS : l.getBlockState(c).useWithoutItem(l, by, hit.withPosition(c));
    }

    @Override public BlockState playerWillDestroy(Level l, BlockPos at, BlockState s, Player by) {
        BlockPos c = core(l, at, s);
        if (!l.isClientSide && c != null && by.isCreative() && l.getBlockEntity(c) instanceof ShoreBatteryBE be) be.noDrop = true;
        return super.playerWillDestroy(l, at, s, by);
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos at, BlockState now, boolean moved) {
        super.onRemove(s, l, at, now, moved);
        if (l.isClientSide || s.is(now.getBlock())) return;
        BlockPos c = core(l, at, s);
        if (c != null) l.removeBlock(c, false);
    }
}
