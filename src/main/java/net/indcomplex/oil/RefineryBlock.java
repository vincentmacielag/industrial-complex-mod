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
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class RefineryBlock extends MultiblockControllerBlock {
    public RefineryBlock(Properties p) { super(MachineType.REFINERY, p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(RefineryBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RefineryBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return level.isClientSide ? createTickerHelper(t, Oil.REF_BE.get(), RefineryBlockEntity::clientTick)
                : createTickerHelper(t, Oil.REF_BE.get(), RefineryBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Oil.CRUDE_ITEM.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RefineryBlockEntity be) {
            int put = Math.min(stack.getCount(), RefineryBlockEntity.IN_CAP - be.crude);
            if (put > 0) { be.crude += put; if (!player.getAbilities().instabuild) stack.shrink(put); be.sync(); }
            player.displayClientMessage(Component.literal(put > 0 ? "Loaded " + put + " crude: " + be.crude + "/" + RefineryBlockEntity.IN_CAP : "Crude tank full"), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RefineryBlockEntity be) {
            if (player.isShiftKeyDown()) {
                be.jet = !be.jet; be.progress = 0; be.sync();
                player.displayClientMessage(Component.literal("Refinery product: " + (be.jet ? "JET FUEL (slower, sells for more)" : "FUEL")), true);
            } else if (be.fuel + be.jetOut > 0) {
                int f = be.fuel, j = be.jetOut; be.fuel = 0; be.jetOut = 0; be.sync();
                if (f > 0) Barrels.give(player, Barrels.Kind.FUEL, f);
                if (j > 0) Barrels.give(player, Barrels.Kind.JET, j);
                player.displayClientMessage(Component.literal("Took " + (f > 0 ? f + " fuel " : "") + (j > 0 ? j + " jet fuel " : "") + "barrels"), true);
            } else {
                player.displayClientMessage(Component.literal("Refinery (" + (be.jet ? "jet fuel" : "fuel") + "): crude " + be.crude + "/" + RefineryBlockEntity.IN_CAP
                        + ", " + (be.running ? "running " + (be.progress * 100 / be.cycle()) + "%" : "idle") + ". Put crude barrels in by hand or from a touching tank. Sneak-use = switch product"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (!(be instanceof RefineryBlockEntity r)) return;
        for (var s : r.takeContents()) net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, s);
    }
}
