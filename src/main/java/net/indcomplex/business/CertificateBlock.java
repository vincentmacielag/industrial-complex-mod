/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The framed business certificate: a thin plate that hangs on a wall and shows the business name. Placed from the certificate item. */
public class CertificateBlock extends BaseEntityBlock {
    public static final MapCodec<CertificateBlock> CODEC = simpleCodec(CertificateBlock::new);
    private static final VoxelShape S = Shapes.box(0.0625, 0.0625, 0, 0.9375, 0.9375, 0.0625), N = Shapes.box(0.0625, 0.0625, 0.9375, 0.9375, 0.9375, 1),
            W = Shapes.box(0.9375, 0.0625, 0.0625, 1, 0.9375, 0.9375), E = Shapes.box(0, 0.0625, 0.0625, 0.0625, 0.9375, 0.9375);

    public CertificateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState st) { return new CertificateBE(pos, st); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return switch (s.getValue(HorizontalDirectionalBlock.FACING)) { case NORTH -> N; case WEST -> W; case EAST -> E; default -> S; };
    }
    /** Only on the side of a block: the plate faces the way you clicked. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction f = c.getClickedFace();
        if (f.getAxis() == Direction.Axis.Y) return null;
        BlockState s = defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f);
        return s.canSurvive(c.getLevel(), c.getClickedPos()) ? s : null;
    }
    @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) {
        Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
        BlockPos w = p.relative(f.getOpposite());
        return l.getBlockState(w).isFaceSturdy(l, w, f);
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, net.minecraft.world.level.LevelAccessor l, BlockPos p, BlockPos np) {
        return d == s.getValue(HorizontalDirectionalBlock.FACING).getOpposite() && !s.canSurvive(l, p) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : s;
    }
    @Override public void setPlacedBy(Level lvl, BlockPos pos, BlockState st, LivingEntity by, ItemStack stack) {
        if (lvl.isClientSide || !(lvl.getBlockEntity(pos) instanceof CertificateBE be)) return;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        String n = cd == null ? "" : cd.copyTag().getString("bizname");
        if (n.isEmpty()) { n = stack.getHoverName().getString(); if (n.startsWith("Certificate: ")) n = n.substring(13); else n = ""; }
        be.bizName = n;
        if (lvl.getServer() != null) net.indcomplex.company.CompanyOps.stamp(lvl.getServer(), be);
        be.setChanged(); lvl.sendBlockUpdated(pos, st, st, 3);
    }
    /** Taking it down gives the certificate back with its business name. */
    @Override public BlockState playerWillDestroy(Level lvl, BlockPos pos, BlockState st, Player pl) {
        if (!lvl.isClientSide && !pl.isCreative() && lvl.getBlockEntity(pos) instanceof CertificateBE be)
            Block.popResource(lvl, pos, Business.certificate(be.bizName));
        return super.playerWillDestroy(lvl, pos, st, pl);
    }
}
