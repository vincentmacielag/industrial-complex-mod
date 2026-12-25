/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Scenery of the places on the Moon: tents, tracks, old instruments, wreckage. Only the builder places it; it has no item. The kind is saved by name: add, never rename. */
public final class SceneBlock extends Block {
    public enum Kind implements StringRepresentable {
        PRINTS, WHEELS, SEISMO, REFLECTOR, LEG, BELL, WING, HULLPART, TENT, COT, CORES, ROVER, LIGHT, BOXES, FOIL, FOIL_DARK, BIG_CRYSTAL, PLUME, SPIKE;
        final VoxelShape shape = switch (name()) {
            case "PRINTS", "WHEELS" -> Block.box(0, 0, 0, 16, 1, 16);
            case "FOIL", "FOIL_DARK" -> Shapes.block();
            case "SEISMO", "REFLECTOR", "WING", "COT", "BOXES" -> Block.box(1, 0, 1, 15, 8, 15);
            case "LEG", "LIGHT", "SPIKE" -> Block.box(5, 0, 5, 11, 16, 11);
            default -> Block.box(1, 0, 1, 15, 16, 15);
        };
        boolean soft() { return this == PRINTS || this == WHEELS; }
        /** nothing to bump into: tracks, and the tent you walk through */
        boolean open() { return soft() || this == TENT || this == PLUME; }
        int light() { return this == LIGHT ? 15 : this == PLUME ? 15 : this == BIG_CRYSTAL ? 11 : this == TENT ? 8 : 0; }
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    SceneBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(KIND, Kind.PRINTS).setValue(FACING, Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(KIND, FACING); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(KIND).shape; }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(KIND).open() ? Shapes.empty() : s.getValue(KIND).shape; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    /** tracks give way to whatever is built there; the rest stays, like the other old equipment */
    @Override protected boolean canBeReplaced(BlockState s, BlockPlaceContext c) { return s.getValue(KIND).soft(); }
    @Override protected float getDestroyProgress(BlockState s, Player p, BlockGetter l, BlockPos pos) { return s.getValue(KIND).soft() ? 1f : super.getDestroyProgress(s, p, l, pos); }
}
