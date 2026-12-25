/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Helpers shared by arms, robots and the tablet. */
public final class Links {
    private Links() {}
    private static final Direction[] SIDES = {Direction.UP, null, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};

    /** Any item handler at pos (chests, bins, machine cells, conveyors...). */
    public static IItemHandler handler(Level level, BlockPos pos) {
        if (level == null || !net.indcomplex.core.ChunkGate.has(level, pos)) return null;
        for (Direction d : SIDES) {
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, d);
            if (h != null) return h;
        }
        return null;
    }

    /** Is this cell part of a production machine (lathe, mill, laser...)? */
    public static boolean isMachine(Level level, BlockPos pos) {
        if (level == null || !net.indcomplex.core.ChunkGate.has(level, pos)) return false;
        if (net.indcomplex.npclaunch.Company.at(level, pos)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ProductionMachineBlockEntity) return true;
        if (be instanceof MachinePartBlockEntity part) {
            BlockPos c = part.controller();
            return c != null && level.getBlockEntity(c) instanceof ProductionMachineBlockEntity;
        }
        return false;
    }

    public static String fmt(BlockPos p) { return p == null ? "-" : p.getX() + " " + p.getY() + " " + p.getZ(); }
}
