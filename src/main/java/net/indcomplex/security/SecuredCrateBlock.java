/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Locked crate at ports, ships and cash trucks. Bolt cutters open it (5 s), the alarm goes off, it re-locks and restocks later. */
public class SecuredCrateBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<SecuredCrateBlock> CODEC = simpleCodec(SecuredCrateBlock::new);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final EnumProperty<Loot.CrateKind> KIND = EnumProperty.create("kind", Loot.CrateKind.class);
    private static final VoxelShape SHAPE = Block.box(0.5, 0, 1.5, 15.5, 13, 14.5);

    public SecuredCrateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(OPEN, false).setValue(KIND, Loot.CrateKind.CARGO));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN, KIND); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return (s.getValue(FACING).getAxis() == net.minecraft.core.Direction.Axis.X)
                ? Block.box(1.5, 0, 0.5, 14.5, 13, 15.5) : SHAPE;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (!l.isClientSide) pl.displayClientMessage(Component.literal(s.getValue(OPEN)
                ? "Cut open and emptied. Restocks in about " + (l instanceof ServerLevel sl0 ? Restock.minutesLeft(sl0, p, true) : 30) + " min."
                : (SecConfig.heists() ? "Hardened lock. Hold bolt cutters on it for " + SecConfig.cutTicks() / 20 + " s - it will sound the alarm."
                : "Locked tight (heists are disabled).")), true);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    public static void cutOpen(ServerLevel l, BlockPos p, ServerPlayer pl) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof SecuredCrateBlock) || s.getValue(OPEN) || !SecConfig.heists()) return;
        l.setBlock(p, s.setValue(OPEN, true), 3);
        l.playSound(null, p, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.2f, 0.6f);
        l.sendParticles(ParticleTypes.CRIT, p.getX() + .5, p.getY() + .8, p.getZ() + .5, 14, .3, .2, .3, .3);
        var loot = s.getValue(KIND) == Loot.CrateKind.CASH ? Loot.cash(l.random) : Loot.cargo(l.random);
        for (ItemStack it : loot) Block.popResource(l, p.above(), it);
        boolean crooks = net.indcomplex.underworld.Gang.hideout(l, p);   // the crooks' own cash: no crime, no news
        if (!crooks) net.indcomplex.news.News.robbed(l, pl, s.getValue(KIND) == Loot.CrateKind.CASH ? "cashcrate" : "crate", loot, p);
        Restock.schedule(l, p, true);
        if (crooks) {
            Alarms.raise(l, p, pl, 44, true, 2);   // inside a hideout this wakes only the gang
            pl.displayClientMessage(Component.literal("You cut open the crooks' crate. That is no crime.").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        Wanted.because(pl, "you cut open a locked crate");
        Alarms.raise(l, p, pl, 44, true, 2);
        Wanted.raise(pl, 2, 1);
        pl.displayClientMessage(Component.literal("ALARM! Guards are coming.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
    }

    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        if (s.getValue(OPEN)) {
            l.setBlock(p, s.setValue(OPEN, false), 3);
            l.playSound(null, p, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.7f);
        }
    }
}
