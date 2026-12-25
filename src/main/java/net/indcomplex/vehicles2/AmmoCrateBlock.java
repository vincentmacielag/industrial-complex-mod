/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles2;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Munitions crate: right-click rearms every vehicle within 7 blocks (paid per round; free in creative). */
public class AmmoCrateBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<AmmoCrateBlock> CODEC = simpleCodec(AmmoCrateBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 2, 16, 10, 14);
    public AmmoCrateBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp)) return InteractionResult.PASS;
        List<VehicleBase> vs = l.getEntitiesOfClass(VehicleBase.class, new AABB(p).inflate(7, 4, 7), v -> !v.isRemoved() && !v.burning() && !v.isLocked() && V2.needsRearm(v));
        if (vs.isEmpty()) {
            boolean any = !l.getEntitiesOfClass(VehicleBase.class, new AABB(p).inflate(7, 4, 7), v -> !v.isRemoved()).isEmpty();
            sp.displayClientMessage(Component.literal(any ? "Everything nearby is already fully armed" : "Park a vehicle within 7 blocks of the crate"), true);
            return InteractionResult.CONSUME;
        }
        long cost = 0; for (VehicleBase v : vs) cost += V2.rearmCost(v);
        boolean free = sp.getAbilities().instabuild;
        if (!free && cost > 0 && !Hooks.charge.charge(sp, cost, "Ammunition")) {
            sp.displayClientMessage(Component.literal("Rearming costs $" + cost + " - not enough money").withStyle(net.minecraft.ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        for (VehicleBase v : vs) v.rearmAll();
        l.playSound(null, p, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.9f, 0.8f);
        l.playSound(null, p, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.9f, 1.0f);
        sp.displayClientMessage(Component.literal("Rearmed " + vs.size() + " vehicle(s)  " + (free ? "free" : "$" + cost)).withStyle(net.minecraft.ChatFormatting.GREEN), true);
        return InteractionResult.CONSUME;
    }
}
