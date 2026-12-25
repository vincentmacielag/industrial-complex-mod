/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The Shipping Crate: a 27-slot crate. Deliveries arrive in one; load one with contract goods and give it a shipping method (sneak + empty hand) and it ships by itself. */
public class ShipCrateBlock extends BaseEntityBlock {
    public ShipCrateBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ShipCrateBlock::new); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShipCrateBE(pos, state); }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        if (!level.isClientSide && by instanceof Player p && level.getBlockEntity(pos) instanceof ShipCrateBE be) { be.owner = p.getUUID(); be.ownerName = p.getGameProfile().getName(); be.setChanged(); }
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof ShipCrateBE be) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!be.mayUse(sp)) { sp.displayClientMessage(Component.literal("This crate belongs to " + be.ownerName + ".").withStyle(ChatFormatting.RED), true); return InteractionResult.CONSUME; }
        if (sp.isShiftKeyDown()) {
            be.cycleMethod();
            sp.displayClientMessage(Component.literal("Auto-ship: " + ShipCrateBE.choices(be.method) + ". Sneak + click again for the next.").withStyle(ChatFormatting.AQUA), false);
            if (!be.method.isEmpty()) sp.displayClientMessage(Component.literal("Put a whole won contract's goods in: it ships and charges by itself.").withStyle(ChatFormatting.YELLOW), false);
            return InteractionResult.CONSUME;
        }
        sp.openMenu(be);
        return InteractionResult.CONSUME;
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ShipCrateBE be) Containers.dropContents(level, pos, be);
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != Ship.CRATE_BE.get()) return null;
        return (lv, p, st, be) -> ((ShipCrateBE) be).serverTick();
    }
}
