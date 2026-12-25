/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.garrison;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class AmmoDumpBlock extends BaseEntityBlock {
    public static final MapCodec<AmmoDumpBlock> CODEC = simpleCodec(AmmoDumpBlock::new);
    public AmmoDumpBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState st) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState st) { return new AmmoDumpBE(p, st); }

    @Override public void setPlacedBy(Level l, BlockPos p, BlockState st, LivingEntity by, ItemStack stack) {
        if (!l.isClientSide && by instanceof Player pl && l.getBlockEntity(p) instanceof AmmoDumpBE be) be.setOwner(pl.getUUID());
    }
    @Override protected InteractionResult useWithoutItem(BlockState st, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (pl instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof AmmoDumpBE be) {
            if (be.owner() == null && net.indcomplex.compound.Compounds.ownTerritory(sp.serverLevel(), p, sp.getUUID())) be.setOwner(sp.getUUID());
            if (be.mayUse(sp)) GarrisonNet.sendDump(sp, be, true);
            else sp.displayClientMessage(net.minecraft.network.chat.Component.literal("This ammo dump is not yours."), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    @Override protected void onRemove(BlockState st, Level l, BlockPos p, BlockState now, boolean moved) {
        if (!l.isClientSide && !st.is(now.getBlock()) && l.getBlockEntity(p) instanceof AmmoDumpBE be) {
            for (var e : be.stock.entrySet()) {
                int left = e.getValue(), stacks = 0;
                while (left > 0 && stacks++ < 64) { int n = Math.min(left, e.getKey().getDefaultMaxStackSize()); Containers.dropItemStack(l, p.getX(), p.getY(), p.getZ(), new ItemStack(e.getKey(), n)); left -= n; }
            }
            be.stock.clear();
        }
        super.onRemove(st, l, p, now, moved);
    }
}
