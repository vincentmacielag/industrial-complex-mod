/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class ProductionMachineBlock extends MultiblockControllerBlock {
    public ProductionMachineBlock(MachineType type, Properties props) { super(type, props); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new ProductionMachineBlock(type, p)); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ProductionMachineBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        if (!level.isClientSide && net.indcomplex.npclaunch.Company.owned(state)) return null;   // company machines only look busy
        return level.isClientSide ? createTickerHelper(t, Machines.PRODUCTION_BE.get(), ProductionMachineBlockEntity::clientTick)
                : createTickerHelper(t, Machines.PRODUCTION_BE.get(), ProductionMachineBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof ProductionMachineBlockEntity be)
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (be instanceof ProductionMachineBlockEntity m) {
            for (net.minecraft.world.item.ItemStack s : m.waitingParts())   // broken with parts still inside: they come out and never time out
                if (!s.isEmpty()) {
                    var e = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, s.copy());
                    e.setUnlimitedLifetime(); e.setInvulnerable(true);
                    level.addFreshEntity(e);
                }
            m.waitingParts().clear();
            for (net.minecraft.world.item.ItemStack s : m.takeContents())
                net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, s);
        }
    }
}
