/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** indcomplex:storage_tank - holds up to 64 barrels of crude / fuel / jet fuel. A fuel pump next to it dispenses its fuel. */
public class StorageTankBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Shapes.box(1 / 16.0, 0, 1 / 16.0, 15 / 16.0, 1, 15 / 16.0);
    public StorageTankBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(StorageTankBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new StorageTankBlockEntity(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        Barrels.Kind k = Barrels.Kind.of(stack);
        if (k == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof StorageTankBlockEntity t) {
            int put = t.insert(k, player.isShiftKeyDown() ? 1 : stack.getCount());
            if (put > 0) { if (!player.getAbilities().instabuild) stack.shrink(put); }
            player.displayClientMessage(Component.literal(put > 0 ? "Stored " + put + " barrel" + (put > 1 ? "s" : "") + ": " + t.amount + "/" + Barrels.TANK_CAP + " " + k.label
                    : "The tank is full or holds a different product"), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof StorageTankBlockEntity t) {
            if (player.isShiftKeyDown() || t.kind == null) {
                player.displayClientMessage(Component.literal(t.kind == null ? "Storage tank: empty (holds " + Barrels.TANK_CAP + " barrels)"
                        : "Storage tank: " + t.amount + "/" + Barrels.TANK_CAP + " barrels of " + t.kind.label), true);
            } else {
                Barrels.Kind k = t.kind;
                int n = t.extract(k, 16);
                if (n > 0) Barrels.give(player, k, n);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof StorageTankBlockEntity t && t.kind != null) {
            int n = t.amount;
            while (n > 0) { int c = Math.min(n, 16); Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, new ItemStack(t.kind.item(), c)); n -= c; }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
