/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Pane variant of the lit window (a glass pane that glows warm at night). */
public class LitWindowPaneBlock extends IronBarsBlock {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public LitWindowPaneBlock(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(LIT, false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { super.createBlockStateDefinition(b); b.add(LIT); }
    @Override protected boolean isRandomlyTicking(BlockState s) { return true; }
    @Override protected void randomTick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        boolean want = Glow.windowOn(Hours.tod(l), p);
        if (want != s.getValue(LIT)) l.setBlock(p, s.setValue(LIT, want), 2);
    }
}
