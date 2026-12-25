/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The counter of a site's warehouse: right-click opens your own section there; sneak and right-click turns to the next page. */
public class OreCounterBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);
    private static final Map<UUID, Integer> PAGE = new HashMap<>();

    public OreCounterBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return simpleCodec(OreCounterBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }

    static MineSites.Site siteAt(BlockPos pos) {
        for (MineSites.Site s : MineSites.all()) {
            int[] w = OreApi.warehouse(s);
            if (Math.abs(pos.getX() - w[0]) <= 2 && Math.abs(pos.getZ() - w[1]) <= 2) return s;
        }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.CONSUME;
        MineSites.Site s = siteAt(pos);
        if (s == null) { OreWork.say(sp, "This counter belongs to no mine or quarry warehouse."); return InteractionResult.CONSUME; }
        String own = sp.getUUID().toString(), company = OreWork.companyAccount(sp.server, sp.getUUID());
        boolean mine = OreApi.hasAccess(sp.server, own, s.id), theirs = company != null && OreApi.hasAccess(sp.server, company, s.id);
        if (theirs && !OreWork.mayTake(sp.server, company, sp.getUUID())) {
            theirs = false;
            if (!mine) { OreWork.say(sp, "Only the company's owners and partners can take from its warehouse."); return InteractionResult.CONSUME; }
        }
        if (!mine && !theirs) {
            if (OreApi.on()) OreWork.offer(sp, s); else OreWork.say(sp, "Mines and quarries are switched off on this server.");
            return InteractionResult.CONSUME;
        }
        int page = player.isShiftKeyDown() ? PAGE.getOrDefault(sp.getUUID(), 0) + 1 : PAGE.getOrDefault(sp.getUUID(), 0);
        PAGE.put(sp.getUUID(), SectionView.open(sp, mine ? own : company, s, page));
        if (mine && theirs) sp.sendSystemMessage(OreWork.link("[Your company's section]", "/indmine store " + s.id + " company"));
        return InteractionResult.CONSUME;
    }
}
