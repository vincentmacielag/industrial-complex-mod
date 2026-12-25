/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.civil;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Turns the block names of SpacePlans into block states. */
public final class SpaceStates {
    private SpaceStates() {}
    public static BlockState of(String spec) {
        try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), spec, false).blockState(); }
        catch (CommandSyntaxException e) {
            net.indcomplex.IndComplex.LOG.error("space site block {} cannot be read", spec, e);
            return Blocks.AIR.defaultBlockState();
        }
    }
}
