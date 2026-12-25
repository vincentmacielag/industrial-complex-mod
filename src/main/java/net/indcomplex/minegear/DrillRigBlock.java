/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import com.mojang.serialization.MapCodec;
import net.indcomplex.armor.Armor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Drill rig: set it down, give it a carbide bit and power (a Power Cell, or town grid power), put a chest next to it. It bores a 3x3 shaft straight down. */
public class DrillRigBlock extends BaseEntityBlock {
    public static final MapCodec<DrillRigBlock> CODEC = simpleCodec(DrillRigBlock::new);
    public static final BooleanProperty WORKING = BooleanProperty.create("working");
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), Block.box(3, 3, 3, 13, 16, 13));

    public DrillRigBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(WORKING, false)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(WORKING); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Nullable @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DrillRigBlockEntity(pos, state); }

    @Nullable @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, MineGear.DRILL_RIG_BE.get(), DrillRigBlockEntity::tick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack st, BlockState state, Level level, BlockPos pos, Player pl, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof DrillRigBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (st.is(MineGear.TUNGSTEN_BIT.get()) && be.bit().isEmpty()) {
            if (!level.isClientSide) { be.setBit(st.split(1)); level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.7f); pl.displayClientMessage(Component.literal("Carbide bit fitted"), true); }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (st.is(Armor.POWER_CELL.get()) && be.cell().isEmpty()) {
            if (!level.isClientSide) { be.setCell(st.split(1)); level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 1.4f); pl.displayClientMessage(Component.literal("Power Cell fitted"), true); }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof DrillRigBlockEntity be) {
            if (pl.isShiftKeyDown()) {   // sneak + empty hand: take the bit and the cell back
                for (ItemStack out : new ItemStack[]{be.takeBit(), be.takeCell()}) if (!out.isEmpty() && !pl.getInventory().add(out)) pl.drop(out, false);
                pl.displayClientMessage(Component.literal("Bit and cell removed"), true);
            } else pl.displayClientMessage(Component.literal(be.status()), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState n, boolean moving) {
        if (!s.is(n.getBlock()) && level.getBlockEntity(pos) instanceof DrillRigBlockEntity be) be.dropAll();
        super.onRemove(s, level, pos, n, moving);
    }
}
