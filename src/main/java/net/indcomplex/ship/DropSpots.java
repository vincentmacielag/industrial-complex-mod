/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Puts a delivery into Shipping Crates on the ground around a spot (never loses an item: leftovers drop beside the crate). */
public final class DropSpots {
    private DropSpots() {}

    static boolean free(ServerLevel lv, BlockPos p) {
        return lv.getBlockState(p).canBeReplaced() && lv.getBlockState(p.below()).isSolid() && lv.getBlockState(p.above()).isAir();
    }

    public static BlockPos groundNear(ServerLevel lv, BlockPos want, int maxR) {
        for (int r = 0; r <= maxR; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = want.getX() + dx, z = want.getZ() + dz;
                for (int y : new int[]{want.getY(), want.getY() + 1, want.getY() - 1, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)}) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (free(lv, p)) return p;
                }
            }
        }
        return want;
    }

    static BlockPos place(ServerLevel lv, BlockPos dest, List<ItemStack> items, UUID owner, String ownerName) {
        List<ItemStack> rest = new ArrayList<>(); for (ItemStack s : items) rest.add(s.copy());
        BlockPos first = null;
        for (int crate = 0; crate < 8 && !rest.isEmpty(); crate++) {
            BlockPos at = groundNear(lv, dest.offset(crate * 2 % 5, 0, crate / 3 * 2), 8);
            lv.setBlock(at, Ship.CRATE.get().defaultBlockState(), 3);
            if (first == null) first = at;
            if (lv.getBlockEntity(at) instanceof ShipCrateBE be) {
                be.owner = owner; be.ownerName = ownerName;
                for (int i = 0; i < be.getContainerSize() && !rest.isEmpty(); i++) be.setItem(i, rest.remove(0));
                be.setChanged();
            }
        }
        for (ItemStack s : rest) {
            ItemEntity e = new ItemEntity(lv, first.getX() + .5, first.getY() + 1, first.getZ() + .5, s);
            lv.addFreshEntity(e);
        }
        return first == null ? dest : first;
    }
}
