/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class RailBlocks {
    private RailBlocks() {}

    /** Track bed: a gravel layer block (1-8 eighths) so a smooth sloping rail sits on a bed with 1/8-block resolution. */
    public static class BallastBlock extends Block {
        public static final IntegerProperty LAYERS = IntegerProperty.create("layers", 1, 8);
        private static final VoxelShape[] SHAPES = new VoxelShape[9];
        static { for (int i = 1; i <= 8; i++) SHAPES[i] = Block.box(0, 0, 0, 16, i * 2, 16); }
        public BallastBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(LAYERS, 8)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LAYERS); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPES[s.getValue(LAYERS)]; }
        @Override protected boolean useShapeForLightOcclusion(BlockState s) { return true; }
    }

    /** Level-crossing signal: flashing red lamps and a bell while a train is near. */
    public static class SignalBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<SignalBlock> CODEC = simpleCodec(SignalBlock::new);
        public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
        public static final BooleanProperty PHASE = BooleanProperty.create("phase");
        private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);
        public SignalBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false).setValue(PHASE, false)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, ACTIVE, PHASE); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    }

    /** Ticket desk and freight desk share the same block class; right-click is handled by Desks. */
    public static class DeskBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<DeskBlock> CODEC = simpleCodec(DeskBlock::new);
        private static final VoxelShape SHAPE = Block.box(0, 0, 1, 16, 15, 15);
        public final boolean freight;
        public DeskBlock(Properties p) { this(p, false); }
        public DeskBlock(Properties p, boolean freight) { super(p); this.freight = freight; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
            if (!l.isClientSide && pl instanceof ServerPlayer sp) { if (freight) Desks.freight(sp, p); else Desks.ticket(sp, p); }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final DeferredBlock<BallastBlock> BALLAST = Reg.BLOCKS.register("ballast",
            () -> new BallastBlock(Properties.of().strength(1.5f, 6f).sound(SoundType.GRAVEL).noOcclusion()));
    public static final DeferredBlock<SignalBlock> SIGNAL = Reg.BLOCKS.register("crossing_signal",
            () -> new SignalBlock(Properties.of().strength(2f, 6f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> s.getValue(SignalBlock.ACTIVE) && s.getValue(SignalBlock.PHASE) ? 9 : 0)));
    public static final DeferredBlock<DeskBlock> TICKET_DESK = Reg.BLOCKS.register("ticket_desk",
            () -> new DeskBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable(), false));
    public static final DeferredBlock<DeskBlock> FREIGHT_DESK = Reg.BLOCKS.register("freight_desk",
            () -> new DeskBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable(), true));

    static void items() {
        Reg.item("ballast", p -> new BlockItem(BALLAST.get(), p), Tab.ECONOMY);
        Reg.item("crossing_signal", p -> new BlockItem(SIGNAL.get(), p), Tab.ECONOMY);
        Reg.item("ticket_desk", p -> new BlockItem(TICKET_DESK.get(), p), Tab.ECONOMY);
        Reg.item("freight_desk", p -> new BlockItem(FREIGHT_DESK.get(), p), Tab.ECONOMY);
    }
}
