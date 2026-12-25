/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/** Every casino game block, with its footprint (w x d blocks, h tall). Local +z is the player side, the controller is local (0,0,0). */
public enum GameKind {
    SLOT(1, 1, 2), ROULETTE(4, 2, 1), BLACKJACK(3, 2, 1), CRAPS(3, 2, 1), POKER(2, 2, 1), CASHIER(1, 1, 2);
    public final int w, d, h;
    GameKind(int w, int d, int h) { this.w = w; this.d = d; this.h = h; }

    /** World cell of local (lx, ly, lz) for a controller at o facing f (facing = direction towards the players). */
    public static BlockPos cell(BlockPos o, Direction f, int lx, int ly, int lz) {
        int dx, dz;
        switch (f) {
            case WEST -> { dx = -lz; dz = lx; }
            case NORTH -> { dx = -lx; dz = -lz; }
            case EAST -> { dx = lz; dz = -lx; }
            default -> { dx = lx; dz = lz; }
        }
        return o.offset(dx, ly, dz);
    }

    /** All cells except the controller. */
    public List<BlockPos> cells(BlockPos o, Direction f) {
        List<BlockPos> out = new ArrayList<>();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int z = 0; z < d; z++)
            if (x != 0 || y != 0 || z != 0) out.add(cell(o, f, x, y, z));
        return out;
    }
    public List<BlockPos> allCells(BlockPos o, Direction f) {
        List<BlockPos> out = cells(o, f);
        out.add(0, o);
        return out;
    }
    public static GameKind byName(String n) { for (GameKind k : values()) if (k.name().equalsIgnoreCase(n)) return k; return SLOT; }
}
