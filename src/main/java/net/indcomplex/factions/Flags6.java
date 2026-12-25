/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class Flags6 {
    private Flags6() {}
    private record Design(Block field, Block band, Block bars, Block emblem, boolean gear) {}
    private static final Block[] FIELDS = {Blocks.GREEN_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.PURPLE_CONCRETE, Blocks.BROWN_CONCRETE, Blocks.LIME_CONCRETE, Blocks.MAGENTA_CONCRETE};
    private static final Block[] BANDS = {Blocks.BLACK_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.RED_CONCRETE};
    private static Design of(String n) {
        return switch (n == null ? "" : n) {
            case "ostrand" -> new Design(Blocks.GREEN_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.YELLOW_CONCRETE, true);   // dark green, yellow gear, two black bars
            case "valemont" -> new Design(Blocks.LIGHT_BLUE_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.WHITE_CONCRETE, false);
            case "ironhaven" -> new Design(Blocks.GRAY_CONCRETE, Blocks.RED_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.WHITE_CONCRETE, true);
            case "brinehold" -> new Design(Blocks.CYAN_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.WHITE_CONCRETE, false);
            case "saltmarsh" -> new Design(Blocks.BROWN_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.YELLOW_CONCRETE, false);
            case "red_mesa" -> new Design(Blocks.PURPLE_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_CONCRETE, true);
            case "dust_reckoning" -> new Design(Blocks.BROWN_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.RED_CONCRETE, false);
            default -> { int h = Math.floorMod(n.hashCode(), 997); yield new Design(FIELDS[h % FIELDS.length], BANDS[(h / 7) % BANDS.length], BANDS[(h / 13) % BANDS.length], Blocks.WHITE_CONCRETE, h % 2 == 0); }
        };
    }
    static void draw(Canvas c, int x, int y, int z, int w, int h, boolean alongX, String nation) {
        Design d = of(nation);
        BlockState field = d.field.defaultBlockState(), band = d.band.defaultBlockState(), bars = d.bars.defaultBlockState(), em = d.emblem.defaultBlockState();
        int bandW = Math.max(1, w / 4), cx = bandW + (w - bandW) / 2, cy = h / 2;
        for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) {
            BlockState s = field;
            if (i < bandW) s = band;
            else if (h >= 3 && (j == 0 || j == h - 1)) s = bars;
            int dx = i - cx, dy = j - cy;
            if (i >= bandW) {
                if (d.gear ? (Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && !(dx == 0 && dy == 0) || (Math.abs(dx) + Math.abs(dy) == 2 && h >= 5 && (dx == 0 || dy == 0))) : (dx * dx + dy * dy <= (h >= 5 ? 2 : 0))) s = em;
            }
            if (alongX) c.set(x + i, y - j, z, s); else c.set(x, y - j, z + i, s);
        }
    }
}
