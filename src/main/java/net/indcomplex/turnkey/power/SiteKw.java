/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.turnkey.power;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.space.site.PieceBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class SiteKw {
    private SiteKw() {}

    /** By generator tier: portable, diesel, solar, wind, steam, gas. */
    private static final int[] SUPPLY = {0, 10, 8, 12, 60, 150};

    public static int supply(int tier) { if (tier == 6) return 600; if (tier == 7) return 2000; return tier >= 0 && tier < SUPPLY.length ? SUPPLY[tier] : 0; }

    public static int supply(int tier, net.minecraft.server.level.ServerLevel lv, net.minecraft.core.BlockPos pos) {
        int kw = supply(tier);
        return tier == 7 && net.indcomplex.progress.Effects.at(lv, pos, "e4b") ? kw * 3 / 2 : kw;
    }

    /** A machine draws by the blocks it fills: up to 12: 5 kW, up to 36: 10, under 100: 20, bigger: 40. Generators draw nothing. */
    public static int of(MachineType t) {
        if (t.id.startsWith("gen_")) return 0;
        int v = t.w * t.d * t.h;
        return v <= 12 ? 5 : v <= 36 ? 10 : v < 100 ? 20 : 40;
    }

    /** Launch site pieces by block name. Data center racks and coolers are counted by Hosting, not here. */
    public static int piece(String name) {
        return switch (name) {
            case "launch_mount" -> 20;
            case "tracking_dish", "catch_arm" -> 10;
            case "flight_console", "propellant_tank" -> 5;
            case "landing_pad", "flame_deflector" -> 2;
            case "tower_section" -> 1;
            default -> 0;
        };
    }

    /** What the block draws; 0 for anything that is not equipment, and for the filler cells of a big machine. */
    public static int of(BlockState s) {
        if (s.getBlock() instanceof MultiblockControllerBlock m) return of(m.type);
        if (s.getBlock() instanceof PieceBlock p) return piece(p.piece);
        return 0;
    }
}
