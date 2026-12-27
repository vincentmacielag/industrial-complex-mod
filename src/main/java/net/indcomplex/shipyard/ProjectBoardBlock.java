/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import com.mojang.serialization.MapCodec;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The drydock's ship project board: pick a ship, hand in parts, hire welders, launch. Owner (and partners) only. */
public class ProjectBoardBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ProjectBoardBlock> CODEC = simpleCodec(ProjectBoardBlock::new);
    private static final VoxelShape SHAPE = Shapes.box(0, 0, 0, 1, 1.0, 1);
    public ProjectBoardBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    static DockDef dockAt(BlockPos pos) {
        for (DockDef d : DockDef.list()) { int[] b = d.bounds(); if (pos.getX() >= b[0] && pos.getX() <= b[2] && pos.getZ() >= b[1] && pos.getZ() <= b[3]) return d; }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        DockDef d = dockAt(pos);
        if (d == null) { sp.sendSystemMessage(Component.literal("This board is not inside a shipyard.")); return InteractionResult.CONSUME; }
        Claim c = DockBuilder.claimOf(sl, d);
        boolean ok = sp.hasPermissions(2) || (c != null && c.isMember(sp.getUUID()));
        if (!ok && !YardDeals.sold(d.nation).isEmpty() && DockOps.waiting(c, DockData.get(sl).st(d.id), sp) == 0) { NavyShopMenu.open(sp, sl, d); return InteractionResult.CONSUME; }   // 043 yard
        if (!ok) {
            // someone who sold the yard still gets the parts that wait in their name
            var st = DockData.get(sl).st(d.id);
            int got = DockOps.collect(sl, d, st, sp), left = DockOps.waiting(c, st, sp);
            if (got + left > 0) sp.sendSystemMessage(Component.literal("Your ship parts from this yard: " + got + " returned" + (left > 0 ? ", " + left + " more waiting (make room and click again)" : "") + "."));
            sp.sendSystemMessage(Component.literal(c == null || c.owner == null ? "Buy this shipyard first (For Sale board at the gate)." : "This shipyard belongs to " + c.ownerLabel() + "."));
            return InteractionResult.CONSUME;
        }
        sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new ProjectMenu(id, inv, sl, d), Component.literal(d.name + " - Ship Project")));
        return InteractionResult.CONSUME;
    }
}
