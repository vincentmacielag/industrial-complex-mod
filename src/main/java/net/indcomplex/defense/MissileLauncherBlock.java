/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import com.mojang.serialization.MapCodec;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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

public class MissileLauncherBlock extends MultiblockControllerBlock {
    public MissileLauncherBlock(Properties p) { super(MachineType.MISSILE_LAUNCHER, p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(MissileLauncherBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MissileLauncherBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return level.isClientSide ? createTickerHelper(t, Defense.LAUNCHER_BE.get(), MissileLauncherBlockEntity::clientTick)
                : createTickerHelper(t, Defense.LAUNCHER_BE.get(), MissileLauncherBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof TargetDesignatorItem) {
            BlockPos t = stack.get(Defense.TARGET.get());
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof MissileLauncherBlockEntity be) {
                if (t == null) player.displayClientMessage(Component.literal("Designator has no target. Right-click a far block first."), true);
                else {
                    be.setTarget(t.getX(), t.getZ());
                    player.displayClientMessage(Component.literal("Launcher target set: X " + t.getX() + "  Z " + t.getZ()), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof MissileLauncherBlockEntity be)
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (be instanceof MissileLauncherBlockEntity m)
            net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, m.inv.getStackInSlot(0));
    }
}
