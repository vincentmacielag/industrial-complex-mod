/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class AirFillerBlock extends BaseEntityBlock {
    public AirFillerBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return MapCodec.unit(() -> this); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new BE(p, s); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        BlockPos o = origin(l, p);
        return o == null ? Shapes.block() : AirBigBlock.cellShape(l.getBlockState(o), p.subtract(o));
    }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }

    static BlockPos origin(BlockGetter l, BlockPos p) {
        BlockPos c = l.getBlockEntity(p) instanceof BE f ? f.controller() : null;
        return c != null && l.getBlockState(c).getBlock() instanceof AirBigBlock ? c : null;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player by, BlockHitResult hit) {
        BlockPos c = origin(l, p);
        return c == null ? InteractionResult.PASS : l.getBlockState(c).useWithoutItem(l, by, hit.withPosition(c));
    }
    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player by) {
        BlockPos c = origin(l, p);
        if (!l.isClientSide && c != null && by.isCreative()) l.removeBlock(c, false);   // no item in creative
        return super.playerWillDestroy(l, p, s, by);
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState now, boolean moved) {
        BlockPos c = s.is(now.getBlock()) || l.isClientSide ? null : origin(l, p);
        super.onRemove(s, l, p, now, moved);
        if (c != null) l.destroyBlock(c, true);
    }
    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos p, BlockState s) {
        BlockPos c = origin(l, p);
        return c == null ? ItemStack.EMPTY : new ItemStack(l.getBlockState(c).getBlock());
    }

    public static final class BE extends BlockEntity {
        private BlockPos offset = BlockPos.ZERO;
        public BE(BlockPos p, BlockState s) { super(AirDefBlocks.FILLER_BE.get(), p, s); }
        public void setController(BlockPos c) { offset = c.subtract(worldPosition); setChanged(); }
        public BlockPos controller() { return offset.equals(BlockPos.ZERO) ? null : worldPosition.offset(offset); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putLong("o", offset.asLong()); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); offset = BlockPos.of(t.getLong("o")); }
        // the client needs the origin too: use and pick-block go through it
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
        @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
            return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
