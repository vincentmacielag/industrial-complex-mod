/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.security.SecItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class LawBlocks {
    private LawBlocks() {}

    public static final DeferredBlock<CellDoorBlock> CELL_DOOR = Reg.BLOCKS.register("cell_door",
            () -> new CellDoorBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable()));
    public static final DeferredBlock<IntercomBlock> INTERCOM = Reg.BLOCKS.register("cell_intercom",
            () -> new IntercomBlock(Properties.of().strength(3f, 12f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<BarrierBlock> BARRIER = Reg.BLOCKS.register("police_barrier",
            () -> new BarrierBlock(Properties.of().strength(1.5f, 6f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<WantedBoardBlock> BOARD = Reg.BLOCKS.register("wanted_board",
            () -> new WantedBoardBlock(Properties.of().strength(1.5f, 6f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WantedBoardBE>> BOARD_BE = Reg.BLOCK_ENTITIES.register("wanted_board",
            () -> BlockEntityType.Builder.of(WantedBoardBE::new, BOARD.get()).build(null));

    static void init() {}

    private static VoxelShape rot(Direction f, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (f) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    // ------------------------------------------------------------------ cell door (2 tall, bars; slides open)
    public static final class CellDoorBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<CellDoorBlock> CODEC = simpleCodec(CellDoorBlock::new);
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
        public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
        public CellDoorBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(HALF, DoubleBlockHalf.LOWER)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected BlockState rotate(BlockState s, net.minecraft.world.level.block.Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, net.minecraft.world.level.block.Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN, HALF); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            BlockPos p = c.getClickedPos();
            return p.getY() < c.getLevel().getMaxBuildHeight() - 1 && c.getLevel().getBlockState(p.above()).canBeReplaced(c) ? defaultBlockState().setValue(FACING, c.getHorizontalDirection()) : null;
        }
        @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, net.minecraft.world.entity.LivingEntity by, ItemStack st) {
            l.setBlock(p.above(), s.setValue(HALF, DoubleBlockHalf.UPPER), 3);
        }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            Direction f = s.getValue(FACING);
            return s.getValue(OPEN) ? rot(f, 0, 0, 6, 3, 16, 10) : rot(f, 0, 0, 6, 16, 16, 10);
        }
        @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return s.getValue(OPEN) ? Shapes.empty() : getShape(s, l, p, c);
        }
        public static BlockPos lower(BlockState s, BlockPos p) { return s.getValue(HALF) == DoubleBlockHalf.LOWER ? p : p.below(); }

        @Override protected ItemInteractionResult useItemOn(ItemStack st, BlockState s, Level lv, BlockPos pos, Player pl, InteractionHand h, BlockHitResult hit) {
            if (s.getValue(OPEN)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (lv.isClientSide) return st.is(LawItems.LOCKPICK.get()) || st.getItem() == SecItems.THERMAL_DRILL.get() ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            ServerPlayer sp = (ServerPlayer) pl; BlockPos low = lower(s, pos);
            if (st.is(LawItems.LOCKPICK.get())) { Arrest.startPick(sp, low); return ItemInteractionResult.SUCCESS; }
            if (st.getItem() == SecItems.THERMAL_DRILL.get()) { Arrest.startDrill(sp, low, st); return ItemInteractionResult.SUCCESS; }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level lv, BlockPos pos, Player pl, BlockHitResult hit) {
            if (!lv.isClientSide) {
                if (s.getValue(OPEN)) return InteractionResult.PASS;
                pl.displayClientMessage(Component.literal("Locked. A lockpick, a thermal drill, explosives or a bribed desk officer will do it."), true);
                lv.playSound(null, pos, net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 0.6f);
            }
            return InteractionResult.SUCCESS;
        }
        /** Opens/closes both halves (pos = either half). */
        public static void setOpen(Level lv, BlockPos pos, boolean open) {
            BlockState s0 = lv.getBlockState(pos);
            if (!(s0.getBlock() instanceof CellDoorBlock)) return;
            BlockPos low = lower(s0, pos);
            for (BlockPos q : new BlockPos[]{low, low.above()}) {
                BlockState st = lv.getBlockState(q);
                if (st.getBlock() instanceof CellDoorBlock && st.getValue(OPEN) != open) lv.setBlock(q, st.setValue(OPEN, open), 3);
            }
            lv.playSound(null, low, LawSounds.CELL_DOOR.get(), SoundSource.BLOCKS, 1.0f, open ? 1.0f : 0.8f);
            if (open && !lv.isClientSide) lv.scheduleTick(low, lv.getBlockState(low).getBlock(), 400);
        }
        @Override protected void tick(BlockState s, ServerLevel lv, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (!s.getValue(OPEN) || s.getValue(HALF) != DoubleBlockHalf.LOWER) return;
            if (!lv.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(0.4, 0.2, 0.4).expandTowards(0, 1.5, 0)).isEmpty()) { lv.scheduleTick(pos, this, 40); return; }
            setOpen(lv, pos, false);
        }
    }

    // ------------------------------------------------------------------ cell intercom (bail)
    public static final class IntercomBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<IntercomBlock> CODEC = simpleCodec(IntercomBlock::new);
        public IntercomBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected BlockState rotate(BlockState s, net.minecraft.world.level.block.Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, net.minecraft.world.level.block.Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return rot(s.getValue(FACING), 3, 3, 13, 13, 13, 16); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level lv, BlockPos pos, Player pl, BlockHitResult hit) {
            if (lv.isClientSide) return InteractionResult.SUCCESS;
            LawNet.openIntercom((ServerPlayer) pl);
            return InteractionResult.SUCCESS;
        }
    }

    // ------------------------------------------------------------------ road barrier (roadblocks, parking lot)
    public static final class BarrierBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<BarrierBlock> CODEC = simpleCodec(BarrierBlock::new);
        public BarrierBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected BlockState rotate(BlockState s, net.minecraft.world.level.block.Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, net.minecraft.world.level.block.Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection()); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return rot(s.getValue(FACING), 0, 0, 6, 16, 20, 10); }
        @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return rot(s.getValue(FACING), 0, 0, 6, 16, 24, 10); }
    }

    public static final class WantedBoardBlock extends BaseEntityBlock {
        public static final MapCodec<WantedBoardBlock> CODEC = simpleCodec(WantedBoardBlock::new);
        public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
        public WantedBoardBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BlockState rotate(BlockState s, net.minecraft.world.level.block.Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState s, net.minecraft.world.level.block.Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
        @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState s) { return net.minecraft.world.level.block.RenderShape.MODEL; }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return rot(s.getValue(FACING), 0, 0, 6, 16, 16, 9); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState st) { return new WantedBoardBE(pos, st); }
    }
    public static final class WantedBoardBE extends BlockEntity {
        public WantedBoardBE(BlockPos pos, BlockState st) { super(BOARD_BE.get(), pos, st); }
    }
}
