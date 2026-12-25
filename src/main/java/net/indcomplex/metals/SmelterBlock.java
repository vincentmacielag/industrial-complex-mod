/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metals;

import com.mojang.serialization.MapCodec;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;

/** Controller of a smelter. Right-click opens the furnace screen. */
public class SmelterBlock extends MultiblockControllerBlock {
    public final Smelters.Kind kind;
    public SmelterBlock(Smelters.Kind kind, Properties p) { super(kind.type, p); this.kind = kind; }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new SmelterBlock(kind, p)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SmelterBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        if (!level.isClientSide && net.indcomplex.npclaunch.Company.owned(state)) return null;   // company machines only look busy
        return level.isClientSide ? createTickerHelper(t, Metals.SMELTER_BE.get(), SmelterBlockEntity::clientTick)
                : createTickerHelper(t, Metals.SMELTER_BE.get(), SmelterBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof SmelterBlockEntity be)
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (be instanceof SmelterBlockEntity s) {
            for (ItemStack st : s.takeContents()) Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, st);
        }
    }
}
