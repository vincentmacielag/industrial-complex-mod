/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.office;

import com.mojang.serialization.MapCodec;
import net.indcomplex.tech.Tech;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A set-down computer: screen, keyboard and mouse. The screen is lit when it has power. */
public class OfficeBlock extends BaseEntityBlock {
    public enum Kind implements StringRepresentable {
        DESKTOP("desktop", "desktop_computer", "Desktop computer"), LAPTOP("laptop", "laptop", "Laptop"),
        GAMING("gaming", "gaming_desktop", "Gaming desktop"), WORKSTATION("workstation", "workstation", "Workstation");
        public final String id, item, label;
        Kind(String id, String item, String label) { this.id = id; this.item = item; this.label = label; }
        @Override public String getSerializedName() { return id; }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** How often a set-down computer looks whether it still has power. */
    private static final int LOOK_TICKS = 40;
    private static final VoxelShape TALL = Block.box(1, 0, 1, 15, 12, 15), LOW = Block.box(2, 0, 2, 14, 8, 14);

    public OfficeBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(KIND, Kind.DESKTOP).setValue(LIT, false));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(OfficeBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, KIND, LIT); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos pos, CollisionContext ctx) { return s.getValue(KIND) == Kind.LAPTOP ? LOW : TALL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new OfficeBE(pos, state); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide && !level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, LOOK_TICKS);
    }

    @Override protected void tick(BlockState s, ServerLevel lv, BlockPos pos, RandomSource rnd) {
        refresh(lv, pos, s);
        lv.scheduleTick(pos, this, LOOK_TICKS);
    }

    static void refresh(ServerLevel lv, BlockPos pos, BlockState s) {
        boolean on = Tech.on() && TechOffice.runs(s.getValue(KIND), TechOffice.powered(lv, pos));
        if (s.getValue(LIT) != on) lv.setBlock(pos, s.setValue(LIT, on), 3);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) OfficeNet.open(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Broken by hand, by a blast or by a command: the very stack that was set down comes back, once. */
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof OfficeBE be) {
            ItemStack s = be.take();
            if (!s.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), s);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return level.getBlockEntity(pos) instanceof OfficeBE be && !be.stack().isEmpty() ? new ItemStack(be.stack().getItem()) : ItemStack.EMPTY;
    }
}
