/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Controller (front-left-bottom cell) of a multi-block machine. The whole machine is drawn by its block entity renderer. */
public abstract class MultiblockControllerBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public final MachineType type;

    protected MultiblockControllerBlock(MachineType type, Properties props) {
        super(props);
        this.type = type;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(net.indcomplex.npclaunch.Company.OWNED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> b) { b.add(FACING, net.indcomplex.npclaunch.Company.OWNED); }

    /** An NPC company's machine yields nothing and cannot be dug. */
    @Override protected java.util.List<ItemStack> getDrops(BlockState s, net.minecraft.world.level.storage.loot.LootParams.Builder p) {
        return net.indcomplex.npclaunch.Company.owned(s) ? java.util.List.of() : super.getDrops(s, p);
    }
    @Override protected float getDestroyProgress(BlockState s, Player player, BlockGetter level, BlockPos pos) {
        return net.indcomplex.npclaunch.Company.owned(s) && !player.isCreative() ? 0 : super.getDestroyProgress(s, player, level, pos);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        Direction f = state.getValue(FACING);
        for (BlockPos p : Multiblock.cells(pos, f, type)) {
            if (p.equals(pos)) continue;
            level.setBlock(p, Machines.PART_BLOCK.get().defaultBlockState(), 3);
            if (level.getBlockEntity(p) instanceof MachinePartBlockEntity part) part.setController(pos);
        }
    }

    /** Hook for subclasses to drop inventories. */
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {}

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && !level.isClientSide) dropContents(level, pos, be);
            net.indcomplex.shop.ShopRegistry.removed(level, pos);
            Direction f = state.getValue(FACING);
            for (BlockPos p : Multiblock.cells(pos, f, type)) {
                if (p.equals(pos)) continue;
                if (level.getBlockEntity(p) instanceof MachinePartBlockEntity part && pos.equals(part.controller()))
                    level.removeBlock(p, false);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** True if the footprint for this machine is clear at origin facing f. */
    public boolean canFit(Level level, BlockPos origin, Direction f, BlockPlaceContext ctx) {
        for (BlockPos p : Multiblock.cells(origin, f, type)) {
            if (level.isOutsideBuildHeight(p)) return false;
            if (p.equals(origin)) continue;
            if (!level.getBlockState(p).canBeReplaced()) return false;
        }
        return true;
    }

    public Component sizeMessage() {
        return Component.literal("Needs a clear " + type.w + " wide x " + type.d + " deep x " + type.h + " tall space (extends to your right and away from you)");
    }
}
