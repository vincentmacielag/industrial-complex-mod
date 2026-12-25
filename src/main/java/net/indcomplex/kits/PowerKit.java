/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.indcomplex.machine.MachineType;
import net.indcomplex.oil.Barrels;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilBuild;
import net.indcomplex.oil.StorageTankBlockEntity;
import net.indcomplex.power.Gen;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.LightBlock;
import net.indcomplex.power.Power;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/** Player power plant: 27 x 22 fenced yard, gas turbine (96 block range) with a full tank, fuel store, battery banks, control shed, floodlights. */
final class PowerKit {
    private PowerKit() {}
    static final int W = 27, D = 22, MAXH = 9;

    static void plan(Site s) {
        s.terrain(Common.GRAVEL, Common.COARSE);
        Common.fence(s, W / 2);
        // turbine pad + gas turbine (5 wide, 2 deep, 3 tall) facing the gate; starts with a full tank
        s.fill(9, 4, 0, 17, 10, 0, Common.PAD);
        BlockPos gen = s.pos(11, 6, 1);
        s.then(lv -> {
            OilBuild.placeMachine(lv, Power.GENS.get(Gen.GAS).get(), gen, s.f.getOpposite(), MachineType.GEN_GAS, false);
            if (lv.getBlockEntity(gen) instanceof GeneratorBE be) { be.fuel = Gen.GAS.cap; be.sync(); }
        });
        // exhaust stack
        s.fill(13, 9, 1, 13, 9, 8, Common.GRAY);
        s.set(13, 9, 9, Blocks.LIGHTNING_ROD.defaultBlockState());
        // fuel store: two tanks (32 gasoline barrels each, hand-feed the turbine) and a drum rack
        s.fill(2, 4, 0, 7, 10, 0, Common.PAD);
        for (int v = 6; v <= 7; v++) {
            BlockPos t = s.pos(6, v, 1);
            s.then(lv -> { lv.setBlock(t, Oil.TANK.get().defaultBlockState(), 3); if (lv.getBlockEntity(t) instanceof StorageTankBlockEntity tb) tb.insert(Barrels.Kind.FUEL, 32); });
        }
        for (int h = 1; h <= 2; h++) for (int v = 5; v <= 8; v++) for (int u = 3; u <= 4; u++) s.set(u, v, h, Oil.FUEL_BLOCK.get().defaultBlockState());
        // battery banks (8)
        s.fill(19, 4, 0, 22, 9, 0, Common.PAD);
        s.fill(19, 6, 1, 20, 7, 2, Power.BATTERY_BANK.get().defaultBlockState());
        s.fill(19, 8, 1, 22, 8, 1, Blocks.IRON_BARS.defaultBlockState());
        // control shed
        Common.shed(s, 9, 13, 17, 19, 13, Common.WHITE);
        s.fill(10, 18, 1, 16, 18, 1, Blocks.BOOKSHELF.defaultBlockState());
        s.set(11, 14, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
        s.set(15, 14, 1, Blocks.BARREL.defaultBlockState());
        s.set(13, 16, 3, Power.LIGHTS.get(LightBlock.Kind.HIGHBAY).get().defaultBlockState().setValue(LightBlock.FACING, Direction.DOWN));
        // floodlights on arms (powered by the turbine), lantern poles at the back
        for (int[] p : new int[][]{{2, 2}, {W - 3, 2}, {2, D - 3}, {W - 3, D - 3}, {W / 2 - 4, 2}, {W / 2 + 4, 2}}) {
            s.fill(p[0], p[1], 1, p[0], p[1], 5, Common.GRAY);
            s.set(p[0], p[1] + 1, 5, Common.GRAY);
            s.set(p[0], p[1] + 1, 4, Power.LIGHTS.get(LightBlock.Kind.FLOOD).get().defaultBlockState().setValue(LightBlock.FACING, Direction.DOWN));
        }
        for (int[] p : new int[][]{{W / 2, 11}, {8, 12}, {18, 12}}) Common.pole(s, p[0], p[1], 4);
    }
}
