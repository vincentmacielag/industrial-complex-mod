/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A light that works only with power (generator in range or town power on the property). Clicking a surface sticks it there, pointing away from it. */
public class LightBlock extends Block {
    public enum Kind {
        CEILING_PANEL("light_panel", 15, new double[]{1, 14.5, 1, 15, 16, 15}, false),
        TUBE("light_tube", 15, new double[]{0.5, 14, 6, 15.5, 16, 10}, true),
        HIGHBAY("light_highbay", 15, new double[]{3, 6, 3, 13, 16, 13}, false),
        WALL_LAMP("light_wall", 15, new double[]{4, 8, 4, 12, 16, 12}, false),
        FLOOD("light_flood", 15, new double[]{2, 5, 2, 14, 16, 14}, false),
        NEON("light_neon", 12, new double[]{0.5, 13, 6.5, 15.5, 16, 9.5}, true);
        public final String id; public final int level; public final double[] box; public final boolean alt;
        Kind(String id, int level, double[] box, boolean alt) { this.id = id; this.level = level; this.box = box; this.alt = alt; }
    }
    public static final DirectionProperty FACING = DirectionProperty.create("facing", Direction.values());
    public static final BooleanProperty LIT = BooleanProperty.create("lit"), OFF = BooleanProperty.create("off"), ALT = BooleanProperty.create("alt");
    public final Kind kind;
    private final VoxelShape[] shapes = new VoxelShape[12];

    public LightBlock(Properties p, Kind kind) {
        super(p.lightLevel(s -> s.getValue(LIT) ? kind.level : 0));
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(LIT, false).setValue(OFF, false).setValue(ALT, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, LIT, OFF, ALT); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction f = c.getClickedFace();
        boolean alt = kind.alt && (c.getHorizontalDirection().getAxis() == Direction.Axis.X);
        BlockState s = defaultBlockState().setValue(FACING, f).setValue(ALT, alt);
        return s.canSurvive(c.getLevel(), c.getClickedPos()) ? s : null;
    }
    @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) {
        Direction f = s.getValue(FACING);
        BlockPos n = p.relative(f.getOpposite());
        return l.getBlockState(n).isFaceSturdy(l, n, f)
                || f == Direction.DOWN && l.getBlockState(n).getBlock() instanceof net.minecraft.world.level.block.ChainBlock;   // high bays hang on chains
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        if (d == s.getValue(FACING).getOpposite() && !s.canSurvive(l, p)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(s, d, n, l, p, np);
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        int i = s.getValue(FACING).get3DDataValue() * 2 + (kind.alt && s.getValue(ALT) ? 1 : 0);
        if (shapes[i] == null) shapes[i] = Orient.shape(kind.box, s.getValue(FACING), kind.alt && s.getValue(ALT));
        return shapes[i];
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return Shapes.empty(); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState old, boolean moved) {
        if (l instanceof ServerLevel sl && !old.is(this)) { LightData d = LightData.get(sl); d.add(p); if (s.getValue(LIT)) d.addCivic(p); sl.scheduleTick(p, this, 2); }   // a builder places lamps already lit; players' lamps start dark
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean moved) {
        if (l instanceof ServerLevel sl && !n.is(this)) LightData.get(sl).remove(p);
        super.onRemove(s, l, p, n, moved);
    }
    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { PowerGrid.evalLight(l, p); }
}
