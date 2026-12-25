/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A showpiece at real size (controller cell = the corner with the lowest x, y and z of its footprint). Drawn by a client renderer. */
public class ShowpieceBlock extends BaseEntityBlock {
    public final PartData.Display display;
    public ShowpieceBlock(PartData.Display d, Properties p) { super(p); this.display = d; }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return MapCodec.unit(() -> this); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShowpieceBE(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    /** Footprint size along x and z for the given orientation. */
    public static int fx(PartData.Display d, boolean alongZ) { return alongZ ? d.d() : d.w(); }
    public static int fz(PartData.Display d, boolean alongZ) { return alongZ ? d.w() : d.d(); }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.displayClientMessage(Component.literal(display.title() + ": " + display.w() + " x " + display.d() + " x " + display.h() + " blocks, real size.").withStyle(ChatFormatting.GRAY), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) dismantle(level, pos, !player.isCreative());
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) removeFillers(level, pos, display);
        super.onRemove(state, level, pos, newState, moved);
    }
    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) { return new ItemStack(this); }

    /** Takes the whole showpiece away (optionally dropping the item). */
    static void dismantle(Level level, BlockPos ctrl, boolean drop) {
        BlockState st = level.getBlockState(ctrl);
        if (!(st.getBlock() instanceof ShowpieceBlock b)) return;
        if (drop) Block.popResource(level, ctrl, new ItemStack(b));
        level.setBlock(ctrl, Blocks.AIR.defaultBlockState(), 3);   // its onRemove clears the fillers
    }
    static void removeFillers(Level level, BlockPos ctrl, PartData.Display d) {
        int m = Math.max(d.w(), d.d());
        for (int x = 0; x < m; x++) for (int z = 0; z < m; z++) for (int y = 0; y < d.h(); y++) {
            if (x == 0 && y == 0 && z == 0) continue;
            BlockPos c = ctrl.offset(x, y, z);
            if (level.getBlockState(c).getBlock() instanceof ShowpieceFillerBlock && ctrl.equals(ShowpieceFillerBlock.controllerOf(level, c)))
                level.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
        }
    }
}
