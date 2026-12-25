/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 040 moonsci: hull parts, frames and outfitting of a base module. Only the builders place them; none has an item. FACING points out of the module. */
public final class PartBlock {
    private PartBlock() {}
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** solid parts */
    public static class Shell extends Block {
        public enum Part implements StringRepresentable {
            WALL_LOW, WALL, WALL_HIGH, RIB_LOW, RIB, RIB_HIGH, FLOOR, CEILING, CEILING_LAMP, GROW_LAMP, MARK, PAD, PAD_EDGE, DOOR_L, DOOR_R, DOOR_TOP;
            @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        }
        public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
        public Shell(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(PART, Part.WALL).setValue(FACING, Direction.NORTH)); }
        static int light(BlockState s) { return switch (s.getValue(PART)) { case CEILING_LAMP, GROW_LAMP -> 15; case DOOR_TOP -> 11; default -> 0; }; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART, FACING); }
    }

    /** chamfers, corner castings, ports and panes: a full block to walk against, but light and sight pass */
    public static class Frame extends Block {
        public enum Part implements StringRepresentable {
            CORNER, EDGE, NODE, PORT, PANE, ROOF_PANE, POST;
            @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        }
        public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
        public Frame(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(PART, Part.CORNER).setValue(FACING, Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART, FACING); }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter g, BlockPos p) { return 1f; }
        @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter g, BlockPos p) { return s.getValue(PART) == Part.ROOF_PANE; }
    }

    /** what stands on the roof, around and in the rooms */
    public static class Outfit extends Block {
        public enum Kind implements StringRepresentable {
            BAGS(8), DISH(12), MAST(16), MAST_TOP(14), RADIATOR(12), TANK(13), VENT(8), SOLAR(14), SOLAR_POST(14), BATTERY(13), BOLLARD(14), TOOLS(16), REEL(13), BUNKS(16), SUIT(16),
            GALLEY(13), DESK(13), STOOL(9), HYDRO(16), SHELF(16), GLOVEBOX(16), BIKE(12), LOCKERS(16), TRUSS(16), MESS(13);
            final VoxelShape shape;
            Kind(int high) {
                shape = switch (name()) {
                    case "MAST", "MAST_TOP", "BOLLARD", "STOOL" -> Block.box(4, 0, 4, 12, high, 12);
                    case "SOLAR" -> Block.box(0, 9, 0, 16, high, 16);
                    case "TRUSS" -> Block.box(0, 8, 5, 16, high, 11);
                    default -> Block.box(0, 0, 0, 16, high, 16);
                };
            }
            @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        }
        public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
        public Outfit(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(KIND, Kind.BAGS).setValue(FACING, Direction.NORTH)); }
        static int light(BlockState s) { return switch (s.getValue(KIND)) { case BOLLARD, TRUSS -> 14; case HYDRO -> 12; case BUNKS, GALLEY, GLOVEBOX, MAST_TOP -> 6; default -> 0; }; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(KIND, FACING); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return s.getValue(KIND).shape; }
    }

    /** the doorway curtain; axis z in the south wall of a module, axis x at the ends of a tube */
    public static class Airlock extends Block {
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
        public Airlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS); }
    }
}
