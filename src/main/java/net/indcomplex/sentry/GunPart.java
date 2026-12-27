/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** 043: one unseen cell of a gun turret: solid, clickable, breakable, and all of it is the turret. Its place is in the block state, so it needs no block entity. */
public final class GunPart extends Block {
    static final EnumProperty<GunRoom.Form> FORM = EnumProperty.create("form", GunRoom.Form.class);
    static final IntegerProperty X = IntegerProperty.create("x", 0, 4), Y = IntegerProperty.create("y", 0, 3), Z = IntegerProperty.create("z", 0, 4);
    GunPart(Properties p) { super(p); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FORM, X, Y, Z); }

    static BlockState state(GunRoom.Form f, BlockPos off) {
        return Sentry.PART.get().defaultBlockState().setValue(FORM, f).setValue(X, off.getX() + 2).setValue(Y, off.getY()).setValue(Z, off.getZ() + 2);
    }
    /** The turret this cell belongs to, null = none (left over). */
    static BlockPos core(BlockGetter l, BlockPos p, BlockState s) {
        BlockPos c = p.offset(2 - s.getValue(X), -s.getValue(Y), 2 - s.getValue(Z));
        BlockState m = l.getBlockState(c);
        return m.getBlock() instanceof SentryBlock b && GunRoom.form(b.kind, m.getValue(SentryBlock.FIT)) == s.getValue(FORM) ? c : null;
    }

    /** The place that counts for rights and repairs: a cell stands for its turret, everything else for itself. */
    public static BlockPos home(BlockGetter l, BlockPos p) {
        BlockState s = l.getBlockState(p);
        BlockPos c = s.getBlock() instanceof GunPart ? core(l, p, s) : null;
        return c == null ? p : c;
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(FORM).cell(s.getValue(X) - 2, s.getValue(Y), s.getValue(Z) - 2); }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder b) { return List.of(); }
    @Override protected float getDestroyProgress(BlockState s, Player p, BlockGetter l, BlockPos at) {
        BlockPos c = core(l, at, s);
        return c == null ? super.getDestroyProgress(s, p, l, at) : l.getBlockState(c).getDestroyProgress(p, l, c);
    }
    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos at, BlockState s) {
        BlockPos c = core(l, at, s);
        return c == null ? ItemStack.EMPTY : new ItemStack(l.getBlockState(c).getBlock());
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos at, Player by, BlockHitResult hit) {
        BlockPos c = core(l, at, s);
        return c == null ? InteractionResult.PASS : l.getBlockState(c).useWithoutItem(l, by, hit.withPosition(c));
    }
    @Override public BlockState playerWillDestroy(Level l, BlockPos at, BlockState s, Player by) {
        BlockPos c = core(l, at, s);
        if (!l.isClientSide && c != null && by.isCreative() && l.getBlockEntity(c) instanceof SentryBE be) be.noDrop = true;
        return super.playerWillDestroy(l, at, s, by);
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos at, BlockState now, boolean moved) {
        super.onRemove(s, l, at, now, moved);
        if (l.isClientSide || s.is(now.getBlock())) return;
        BlockPos c = core(l, at, s);
        if (c != null) l.removeBlock(c, false);   // the whole turret goes; its item and ammo spill out there
    }
}
