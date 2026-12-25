/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.storage;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * One storage unit of W x H cells. {@code facing} = the side the player stands on; {@code part = col + row * W}, col counted from the viewer's left.
 * Only part 0 (bottom left) has the block entity; every part opens it, offers its item handler and breaks the whole unit.
 */
public abstract class StorageBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 3);
    private static final IntegerProperty PART2 = IntegerProperty.create("part", 0, 1);
    private static final IntegerProperty PART4 = IntegerProperty.create("part", 0, 3);
    private static final IntegerProperty PART6 = IntegerProperty.create("part", 0, 5);
    private static final IntegerProperty PART12 = IntegerProperty.create("part", 0, 11);

    public final int slots;
    /** How far back from the front the model starts, in pixels. */
    private final int inset;

    protected StorageBlock(Properties p, int slots, int inset) {
        super(p);
        this.slots = slots;
        this.inset = inset;
        BlockState s = defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FILL, 0);
        if (part() != null) s = s.setValue(part(), 0);
        registerDefaultState(s);
    }

    public int width() { return 1; }
    public int height() { return 1; }
    public final int cells() { return width() * height(); }
    /** null on one-cell blocks. */
    protected IntegerProperty part() { return null; }

    public static final class One extends StorageBlock { public One(Properties p, int slots, int inset) { super(p, slots, inset); } }
    public static final class Cabinet extends StorageBlock {
        public Cabinet(Properties p, int slots, int inset) { super(p, slots, inset); }
        @Override public int height() { return 2; }
        @Override protected IntegerProperty part() { return PART2; }
    }
    public static final class Shelving extends StorageBlock {
        public Shelving(Properties p, int slots, int inset) { super(p, slots, inset); }
        @Override public int width() { return 2; }
        @Override public int height() { return 2; }
        @Override protected IntegerProperty part() { return PART4; }
    }
    public static final class BarRack extends StorageBlock {
        public BarRack(Properties p, int slots, int inset) { super(p, slots, inset); }
        @Override public int width() { return 3; }
        @Override public int height() { return 2; }
        @Override protected IntegerProperty part() { return PART6; }
    }
    public static final class Workbench extends StorageBlock {
        public Workbench(Properties p, int slots, int inset) { super(p, slots, inset); }
        @Override public int width() { return 2; }
        @Override protected IntegerProperty part() { return PART2; }
    }
    public static final class PalletRack extends StorageBlock {
        public PalletRack(Properties p, int slots, int inset) { super(p, slots, inset); }
        @Override public int width() { return 3; }
        @Override public int height() { return 4; }
        @Override protected IntegerProperty part() { return PART12; }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, FILL);
        if (part() != null) b.add(part());
    }

    // ------------------------------------------------------------------ cells
    public int partOf(BlockState s) { return part() == null ? 0 : s.getValue(part()); }

    /** The state of one cell of a unit (for builders and tests). */
    public BlockState cellState(Direction facing, int part) {
        BlockState s = defaultBlockState().setValue(FACING, facing);
        return part() == null ? s : s.setValue(part(), part);
    }

    /** World position of cell {@code part} of the unit whose part 0 is at {@code origin}. */
    public BlockPos cell(BlockPos origin, Direction facing, int part) {
        return origin.relative(facing.getCounterClockWise(), part % width()).above(part / width());
    }

    public BlockPos origin(BlockPos pos, BlockState s) {
        int part = partOf(s);
        return pos.relative(s.getValue(FACING).getCounterClockWise(), -(part % width())).below(part / width());
    }

    private boolean isCell(BlockState s, Direction facing, int part) {
        return s.is(this) && s.getValue(FACING) == facing && partOf(s) == part;
    }

    /** The unit's block entity, seen from any of its cells; null if this cell is orphaned or part 0 is not loaded. */
    public static StorageBE unitAt(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof StorageBlock b)) return null;
        BlockPos o = b.origin(pos, state);
        if (!level.isLoaded(o) || !b.isCell(level.getBlockState(o), state.getValue(FACING), 0)) return null;
        return level.getBlockEntity(o) instanceof StorageBE be ? be : null;
    }

    static IItemHandler handlerAt(Level level, BlockPos pos, BlockState state) {
        StorageBE be = unitAt(level, pos, state);
        return be == null ? null : be.handler();
    }

    /** For robot links: the bottom cell of the clicked column, so a worker on the floor can reach a tall rack. Other blocks: unchanged. */
    public static BlockPos floorCell(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof StorageBlock b)) return pos;
        return pos.below(b.partOf(s) / b.width()).immutable();
    }

    // ------------------------------------------------------------------ place and break
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        if (cells() == 1 && ctx.getClickedFace().getAxis().isHorizontal()) facing = ctx.getClickedFace();
        BlockState s = cellState(facing, 0);
        Level level = ctx.getLevel();
        Player p = ctx.getPlayer();
        for (int k = 1; k < cells(); k++) {
            BlockPos c = cell(ctx.getClickedPos(), facing, k);
            if (!level.isInWorldBounds(c) || !level.getWorldBorder().isWithinBounds(c) || !level.getBlockState(c).canBeReplaced(ctx)
                    || !level.isUnobstructed(cellState(facing, k), c, CollisionContext.empty()) || (p != null && !Hooks.canBuild.can(p, c))) {
                if (p != null && !level.isClientSide) p.displayClientMessage(Component.translatable("message.indcomplex.storage.no_room", width(), height()), true);
                return null;
            }
        }
        return s;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        for (int k = 1; k < cells(); k++) level.setBlock(cell(pos, state.getValue(FACING), k), cellState(state.getValue(FACING), k), 3);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) level.invalidateCapabilities(pos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // creative: take part 0 out first without a block drop (the contents still drop)
        if (!level.isClientSide && player.isCreative() && partOf(state) != 0) {
            BlockPos o = origin(pos, state);
            if (isCell(level.getBlockState(o), state.getValue(FACING), 0)) level.destroyBlock(o, false, player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Every way a cell can disappear ends here (player, explosion, command, a builder): the unit goes as one piece and drops everything once. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (now.is(this)) return;   // only fill changed
        Direction facing = state.getValue(FACING);
        int part = partOf(state);
        level.invalidateCapabilities(pos);
        if (part == 0) {
            if (level.getBlockEntity(pos) instanceof StorageBE be) {
                Containers.dropContents(level, pos, be);
                be.clearContent();
            }
            super.onRemove(state, level, pos, now, moved);
            level.updateNeighbourForOutputSignal(pos, this);
            for (int k = 1; k < cells(); k++) {
                BlockPos c = cell(pos, facing, k);
                if (level.isLoaded(c) && isCell(level.getBlockState(c), facing, k)) level.setBlock(c, Blocks.AIR.defaultBlockState(), 3 | Block.UPDATE_SUPPRESS_DROPS);
            }
        } else {
            super.onRemove(state, level, pos, now, moved);
            BlockPos o = origin(pos, state);
            if (!level.isClientSide && level.isLoaded(o) && isCell(level.getBlockState(o), facing, 0)) level.destroyBlock(o, true);
        }
    }

    // ------------------------------------------------------------------ use
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer p) {
            StorageBE be = unitAt(level, pos, state);
            if (be != null) be.open(p);
        }
        return InteractionResult.CONSUME;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return partOf(state) == 0 ? new StorageBE(pos, state) : null; }

    @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState s, Level level, BlockPos pos) {
        StorageBE be = unitAt(level, pos, s);
        return be == null ? 0 : AbstractContainerMenu.getRedstoneSignalFromContainer(be);
    }

    // ------------------------------------------------------------------ shape
    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        double d = inset;
        return switch (s.getValue(FACING)) {
            case SOUTH -> box(0, 0, 0, 16, 16, 16 - d);
            case EAST -> box(0, 0, 0, 16 - d, 16, 16);
            case WEST -> box(d, 0, 0, 16, 16, 16);
            default -> box(0, 0, d, 16, 16, 16);
        };
    }

    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @SuppressWarnings("deprecation")
    @Override protected BlockState mirror(BlockState s, Mirror m) {
        BlockState out = s.rotate(m.getRotation(s.getValue(FACING)));
        if (m != Mirror.NONE && part() != null) {   // the viewer's left and right swap
            int w = width(), k = s.getValue(part());
            out = out.setValue(part(), (k / w) * w + (w - 1 - k % w));
        }
        return out;
    }
}
