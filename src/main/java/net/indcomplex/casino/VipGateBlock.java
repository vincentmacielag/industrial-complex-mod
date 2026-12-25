/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Golden lattice gate to the VIP room: opens (for 6 seconds) for players who have wagered enough. */
public class VipGateBlock extends Block {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public VipGateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(OPEN); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(OPEN) ? Shapes.empty() : Shapes.block(); }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(OPEN) ? Shapes.empty() : Shapes.block(); }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (level.isClientSide || !(pl instanceof ServerPlayer sp)) return InteractionResult.sidedSuccess(level.isClientSide);
        long w = CasinoData.get(sp.server).wagered(sp.getUUID()), need = CasinoConfig.vipWager();
        if (w < need) {
            sp.displayClientMessage(Component.literal("VIP members only. Wager $" + Chips.fmt(need) + " in chips to enter (you: $" + Chips.fmt(w) + ").").withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        setOpen(level, pos, true);
        sp.displayClientMessage(Component.literal("Welcome to the VIP room, " + sp.getGameProfile().getName() + ".").withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.CONSUME;
    }
    private void setOpen(Level level, BlockPos pos, boolean open) {
        for (BlockPos p : new BlockPos[]{pos, pos.above(), pos.below()}) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() == this && st.getValue(OPEN) != open) {
                level.setBlock(p, st.setValue(OPEN, open), 3);
                if (open) level.scheduleTick(p, this, 120);
            }
        }
    }
    @Override protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
        if (s.getValue(OPEN)) {
            if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(pos)).isEmpty()) level.scheduleTick(pos, this, 20);
            else level.setBlock(pos, s.setValue(OPEN, false), 3);
        }
    }
}
