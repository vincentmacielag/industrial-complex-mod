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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The Command Console: a steel desk two blocks wide with three angled monitors. The left half (as you face it) holds the console's data. */
public class CommandConsoleBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<CommandConsoleBlock> CODEC = simpleCodec(CommandConsoleBlock::new);

    public enum Half implements StringRepresentable {
        MAIN, SIDE;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Half> HALF = EnumProperty.create("half", Half.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    public CommandConsoleBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, Half.MAIN));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, HALF); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    /** The way from a half to the other one. FACING points at the person sitting there, whose right is the SIDE half. */
    public static Direction toOther(BlockState s) {
        Direction right = s.getValue(FACING).getOpposite().getClockWise();
        return s.getValue(HALF) == Half.MAIN ? right : right.getOpposite();
    }
    public static BlockPos mainPos(BlockState s, BlockPos p) { return s.getValue(HALF) == Half.MAIN ? p : p.relative(toOther(s)); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockState s = defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
        BlockPos other = c.getClickedPos().relative(toOther(s));
        if (!c.getLevel().getBlockState(other).canBeReplaced(c) || !c.getLevel().getWorldBorder().isWithinBounds(other)) return null;
        // the second half must not land on somebody else's claim
        if (c.getLevel() instanceof net.minecraft.server.level.ServerLevel lv && c.getPlayer() != null) {
            var there = Site.claimAt(lv, other.getX(), other.getZ());
            if (there != null && there != Site.claimAt(lv, c.getClickedPos().getX(), c.getClickedPos().getZ()) && !there.isMember(c.getPlayer().getUUID())) return null;
        }
        return s;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.relative(toOther(state)), state.setValue(HALF, Half.SIDE), 3);
        if (placer instanceof Player p && level.getBlockEntity(pos) instanceof CommandConsoleBE be) { be.owner = p.getUUID(); be.setChanged(); }
    }

    @Override protected BlockState updateShape(BlockState s, Direction from, BlockState n, LevelAccessor level, BlockPos pos, BlockPos npos) {
        if (from == toOther(s) && (!n.is(this) || n.getValue(HALF) == s.getValue(HALF) || n.getValue(FACING) != s.getValue(FACING))) return Blocks.AIR.defaultBlockState();
        return super.updateShape(s, from, n, level, pos, npos);
    }

    /** Creative: breaking the side half must not leave the console lying there as an item. */
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(HALF) == Half.SIDE) {
            BlockPos main = pos.relative(toOther(state));
            if (level.getBlockState(main).is(this)) { level.setBlock(main, Blocks.AIR.defaultBlockState(), 35); level.levelEvent(player, 2001, main, Block.getId(state)); }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == Half.MAIN ? new CommandConsoleBE(pos, state) : null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (pl instanceof ServerPlayer sp) CommandServer.open(sp, mainPos(s, pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
