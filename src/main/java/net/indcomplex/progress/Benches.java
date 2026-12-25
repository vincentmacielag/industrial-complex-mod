/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.ArrayList;
import java.util.List;

/** The research desk and the five test blocks, and the six new alloys. */
public final class Benches {
    private Benches() {}

    static final DeferredBlock<BenchBlock> DESK = bench("research_desk"), TESTER = bench("materials_tester"), RIG = bench("cutting_rig");
    static final DeferredBlock<BenchBlock> CELL = bench("propulsion_cell"), PLASMA = bench("plasma_cell"), VACUUM = bench("vacuum_chamber");
    static final List<String> ALLOYS = new ArrayList<>();
    static {
        for (var n : Research.ALL) if (!n.alloy().isEmpty()) { Reg.item(n.alloy(), Reg.Tab.PARTS); ALLOYS.add(n.alloy()); }
    }

    private static DeferredBlock<BenchBlock> bench(String id) {
        DeferredBlock<BenchBlock> b = Reg.BLOCKS.register(id, () -> new BenchBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).strength(2.0f).sound(SoundType.METAL).noOcclusion()));
        Reg.item(id, p -> new BlockItem(b.get(), p), new Item.Properties(), Reg.Tab.PARTS);
        return b;
    }

    static void init() {}

    /** The branch whose test block this is; -1 for the desk. */
    static int block(BlockState s) {
        var all = List.of(TESTER, RIG, CELL, PLASMA, VACUUM);
        for (int i = 0; i < all.size(); i++) if (s.is(all.get(i).get())) return i;
        return -1;
    }
    private static final String[] USE = {"Materials tester: use a metal plate or bar blanks on it to run a test.",
            "Cutting rig: use a graded shaft or gear on it to run a test.",
            "Propulsion cell: use a nozzle or an Inconel injector on it to run a test.",
            "Plasma cell: use a power cell on it to run a test.",
            "Vacuum chamber: use a sensor suite or a solar panel frame on it to run a test."};
    private static boolean live(int block) { return Progress.on() && (block < 2 || net.indcomplex.core.Lanes.on("labs")); }

    public static class BenchBlock extends HorizontalDirectionalBlock {
        BenchBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override protected com.mojang.serialization.MapCodec<BenchBlock> codec() { return simpleCodec(BenchBlock::new); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

        @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos pos, Player pl, InteractionHand hand, BlockHitResult hit) {
            int b = block(s);
            if (b < 0 || !Research.coupon(b, held)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (pl instanceof ServerPlayer p)
                p.displayClientMessage(Component.literal(live(b) ? Research.test(p, pos, b, held) : "Research is switched off."), true);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(pl instanceof ServerPlayer p)) return InteractionResult.PASS;
            if (!live(block(s))) { p.displayClientMessage(Component.literal("Research is switched off."), true); return InteractionResult.CONSUME; }
            if (s.is(DESK.get())) {
                ProgressData d = ProgressData.get(p.server);
                d.player(p.getUUID()).putLong("desk", pos.asLong());
                d.player(p.getUUID()).putString("deskDim", level.dimension().location().toString());
                d.setDirty();
            } else p.displayClientMessage(Component.literal(USE[block(s)]), true);
            ProgressNet.open(p, "research");
            return InteractionResult.CONSUME;
        }
    }
}
