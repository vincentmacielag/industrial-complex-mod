/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.console;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * mission_screen: a thin wall panel showing launch status and the ground track. Panels side by side join into one
 * picture up to 4 wide and 3 high. FACING points out of the wall, toward the viewer.
 */
public class WallBlock extends Block implements EntityBlock, net.indcomplex.construct.SoldPiece {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final long PRICE = 1_500;
    public static final String ID = "mission_screen";

    public static final DeferredBlock<WallBlock> BLOCK = Reg.BLOCKS.register(ID, () -> new WallBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Entity>> BE = Reg.BLOCK_ENTITIES.register("space_wall",
            () -> BlockEntityType.Builder.of(Entity::new, BLOCK.get()).build(null));

    /** Loads the class so everything registers. */
    static void register() {
        Reg.item(ID, p -> new BlockItem(BLOCK.get(), p), Reg.Tab.MACHINES);
        Shops.price("indcomplex:" + ID, PRICE, "MACHINE");
    }

    public static final class Entity extends BlockEntity {
        public Entity(BlockPos pos, BlockState state) { super(BE.get(), pos, state); }
    }

    public WallBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Entity(pos, state); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (s.getValue(FACING)) {
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 3);
            case WEST -> Block.box(13, 0, 0, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 3, 16, 16);
            default -> Block.box(0, 0, 13, 16, 16, 16);
        };
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level instanceof ServerLevel lv && lv == lv.getServer().overworld())
            SpaceData.get(lv.getServer()).addPiece(pos, ID, state.getValue(FACING), OwnerKey.of(lv, pos));
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (!now.is(this) && level instanceof ServerLevel lv && lv == lv.getServer().overworld()) SpaceData.get(lv.getServer()).removePiece(pos);
        super.onRemove(state, level, pos, now, moving);
    }
}
