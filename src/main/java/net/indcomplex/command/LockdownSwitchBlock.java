/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A red button on the wall. Click: lockdown. Click again: lift it. Set to a console with the Network Key. */
public class LockdownSwitchBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<LockdownSwitchBlock> CODEC = simpleCodec(LockdownSwitchBlock::new);

    public LockdownSwitchBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new LockdownSwitchBE(pos, state); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return switch (s.getValue(FACING)) {
            case SOUTH -> Block.box(4, 4, 0, 12, 12, 4);
            case EAST -> Block.box(0, 4, 4, 4, 12, 12);
            case WEST -> Block.box(12, 4, 4, 16, 12, 12);
            default -> Block.box(4, 4, 12, 12, 12, 16);
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel lv)) return InteractionResult.sidedSuccess(level.isClientSide);
        sp.displayClientMessage(Component.literal(press(sp, lv, pos)), true);
        return InteractionResult.CONSUME;
    }

    private static String press(ServerPlayer sp, ServerLevel lv, BlockPos pos) {
        if (!Command.on()) return Command.OFF_TEXT;
        if (sp.isSpectator() || !(lv.getBlockEntity(pos) instanceof LockdownSwitchBE sw)) return "";
        if (sw.console == null) return "Set this switch with a Network Key first.";
        if (!ChunkGate.has(lv, sw.console) || !(lv.getBlockEntity(sw.console) instanceof CommandConsoleBE be)) return "The console is gone or too far away.";
        Site site = Site.of(lv, sw.console, be.owner);
        if (site.claim == null) return "The console has to stand on your own land.";
        if (!(sp.hasPermissions(2) || site.member(sp.getUUID()))) return "This switch belongs to someone else.";
        site = site.forViewer(sp.getUUID(), sp.hasPermissions(2));
        String who = sp.getGameProfile().getName();
        CommandData.Post post = CommandData.get(sp.server).find(lv, sw.console);
        if (post != null && post.locked) {
            Lockdown.lift(site, who);
            return "Lockdown lifted. Doors stay shut.";
        }
        if (!CommandServer.powered(site)) return "The console has no power.";
        Lockdown.start(site, who);
        return "Lockdown started.";
    }
}
